import Capacitor
import XCTest
@testable import CapacitorWifiPlugin

final class CapacitorWifiPluginTests: XCTestCase {

    private func makeCall(
        options: JSObject = [:],
        callbackId: String = "test-\(UUID().uuidString)",
        success: @escaping (CAPPluginCallResult?, CAPPluginCall?) -> Void = { _, _ in },
        error: @escaping (CAPPluginCallError?) -> Void = { _ in }
    ) -> CAPPluginCall {
        CAPPluginCall(
            callbackId: callbackId,
            methodName: "requestPermissions",
            options: options,
            success: success,
            error: error
        )!
    }

    func testShouldRequestLocationPermission_localNetworkOnly_isFalse() {
        let plugin = CapacitorWifiPlugin()
        let call = makeCall(options: ["permissions": ["localNetwork"]])
        XCTAssertFalse(plugin.shouldRequestLocationPermission(for: call))
    }

    func testShouldRequestLocationPermission_locationOnly_isTrue() {
        let plugin = CapacitorWifiPlugin()
        let call = makeCall(options: ["permissions": ["location"]])
        XCTAssertTrue(plugin.shouldRequestLocationPermission(for: call))
    }

    func testShouldRequestLocationPermission_malformedPermissionsKey_isFalse() {
        let plugin = CapacitorWifiPlugin()
        let call = makeCall(options: ["permissions": "localNetwork"])
        XCTAssertFalse(plugin.shouldRequestLocationPermission(for: call))
    }

    func testShouldRequestLocationPermission_nonStringPermissionsArray_isFalse() {
        let plugin = CapacitorWifiPlugin()
        let nonStrings: [Int] = [42]
        let call = makeCall(options: ["permissions": nonStrings])
        XCTAssertNil(plugin.requestedPermissionNames(from: call))
        XCTAssertFalse(plugin.shouldRequestLocationPermission(for: call))
    }

    func testShouldRequestLocationPermission_emptyPermissionsArray_isTrue() {
        let plugin = CapacitorWifiPlugin()
        let empty: [String] = []
        let call = makeCall(options: ["permissions": empty])
        XCTAssertTrue(plugin.shouldRequestLocationPermission(for: call))
    }

    func testShouldRequestLocationPermission_mixedPermissionsArray_usesStringNames() {
        let plugin = CapacitorWifiPlugin()
        let withLocation: [Any] = [42, "location"]
        let withoutLocation: [Any] = [42, "localNetwork"]
        XCTAssertTrue(plugin.shouldRequestLocationPermission(for: makeCall(options: ["permissions": withLocation])))
        XCTAssertFalse(plugin.shouldRequestLocationPermission(for: makeCall(options: ["permissions": withoutLocation])))
    }

    func testShouldRequestLocationPermission_omittedPermissions_isTrue() {
        let plugin = CapacitorWifiPlugin()
        XCTAssertTrue(plugin.shouldRequestLocationPermission(for: makeCall()))
    }

    func testCancelConnect_withNoPendingAttempt_resolvesWithoutError() {
        let plugin = CapacitorWifiPlugin()
        let expectation = expectation(description: "cancelConnect resolves")
        let call = makeCall(
            callbackId: "test-cancel-idle",
            success: { _, _ in
                expectation.fulfill()
            },
            error: { err in
                XCTFail("expected resolve, got \(String(describing: err))")
            }
        )
        XCTAssertFalse(plugin.testing_isConnectInProgress)
        plugin.cancelConnect(call)
        wait(for: [expectation], timeout: 2.0)
        XCTAssertFalse(plugin.testing_isConnectInProgress)
    }

    func testCancelConnect_rejectsPendingConnectWithConnectionCancelled() {
        let plugin = CapacitorWifiPlugin()
        let connectExpectation = expectation(description: "connect rejected cancelled")
        let pendingConnect = makeCall(
            options: ["ssid": "TestSSID"],
            callbackId: "test-pending-connect",
            success: { _, _ in
                XCTFail("pending connect should reject")
            },
            error: { err in
                XCTAssertEqual(err?.code, "CONNECTION_CANCELLED")
                connectExpectation.fulfill()
            }
        )
        plugin.testing_setPendingConnect(pendingConnect)
        XCTAssertTrue(plugin.testing_isConnectInProgress)

        let cancelExpectation = expectation(description: "cancelConnect resolves")
        let cancelCall = makeCall(
            callbackId: "test-cancel-active",
            success: { _, _ in
                cancelExpectation.fulfill()
            },
            error: { err in
                XCTFail("expected resolve, got \(String(describing: err))")
            }
        )
        plugin.cancelConnect(cancelCall)
        wait(for: [connectExpectation, cancelExpectation], timeout: 2.0)
        XCTAssertFalse(plugin.testing_isConnectInProgress)
    }

    func testCancelConnect_incrementsGenerationAndAllowsImmediateRetry() {
        let plugin = CapacitorWifiPlugin()
        plugin.load()
        let generationBefore = plugin.testing_connectGeneration
        plugin.testing_setPendingConnect(makeCall(options: ["ssid": "A"], callbackId: "pending-a"))

        let cancelExpectation = expectation(description: "cancel")
        plugin.cancelConnect(
            makeCall(
                callbackId: "cancel-for-retry",
                success: { _, _ in cancelExpectation.fulfill() },
                error: { err in XCTFail("expected resolve, got \(String(describing: err))") }
            )
        )
        wait(for: [cancelExpectation], timeout: 2.0)
        XCTAssertGreaterThan(plugin.testing_connectGeneration, generationBefore)
        XCTAssertFalse(plugin.testing_isConnectInProgress)

        var rejectedAsInProgress = false
        let retry = makeCall(
            options: ["ssid": "B"],
            callbackId: "retry-connect",
            error: { err in
                if err?.code == "CONNECTION_IN_PROGRESS" {
                    rejectedAsInProgress = true
                }
            }
        )
        plugin.connect(retry)
        XCTAssertFalse(rejectedAsInProgress)

        if plugin.testing_isConnectInProgress {
            let cleanupExpectation = expectation(description: "cleanup second pending")
            plugin.cancelConnect(
                makeCall(
                    callbackId: "cleanup",
                    success: { _, _ in cleanupExpectation.fulfill() },
                    error: { err in XCTFail("expected resolve, got \(String(describing: err))") }
                )
            )
            wait(for: [cleanupExpectation], timeout: 2.0)
        }
    }

    func testRequestPermissions_localNetworkOnly_resolvesWithoutQueueingLocationPrompt() {
        let plugin = CapacitorWifiPlugin()
        let expectation = expectation(description: "resolve localNetwork only")
        let call = makeCall(
            options: ["permissions": ["localNetwork"]],
            callbackId: "test-ln-only",
            success: { result, _ in
                let data = result?.data
                let location = data?["location"] as? String
                let localNetwork = data?["localNetwork"] as? String
                XCTAssertNotNil(location)
                XCTAssertEqual(localNetwork, "granted")
                expectation.fulfill()
            },
            error: { err in
                XCTFail("expected resolve, got \(String(describing: err))")
            }
        )
        plugin.requestPermissions(call)
        wait(for: [expectation], timeout: 2.0)
    }
}