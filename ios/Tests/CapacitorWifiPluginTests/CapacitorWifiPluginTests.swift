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