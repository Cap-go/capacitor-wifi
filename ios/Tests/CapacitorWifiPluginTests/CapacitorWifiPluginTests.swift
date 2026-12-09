import Capacitor
import XCTest
@testable import CapacitorWifiPlugin

final class CapacitorWifiPluginTests: XCTestCase {

    private func makeCall(options: JSObject = [:]) -> CAPPluginCall {
        CAPPluginCall(
            callbackId: "test-\(UUID().uuidString)",
            methodName: "requestPermissions",
            options: options,
            success: { _, _ in },
            error: { _ in }
        )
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

    func testShouldRequestLocationPermission_omittedPermissions_isTrue() {
        let plugin = CapacitorWifiPlugin()
        XCTAssertTrue(plugin.shouldRequestLocationPermission(for: makeCall()))
    }

    func testRequestPermissions_localNetworkOnly_resolvesWithoutQueueingLocationPrompt() {
        let plugin = CapacitorWifiPlugin()
        let expectation = expectation(description: "resolve localNetwork only")
        let call = CAPPluginCall(
            callbackId: "test-ln-only",
            methodName: "requestPermissions",
            options: ["permissions": ["localNetwork"]],
            success: { result, _ in
                let payload = result?.data as? [String: Any]
                let location = payload?["location"] as? String
                let localNetwork = payload?["localNetwork"] as? String
                XCTAssertNotNil(location)
                XCTAssertEqual(localNetwork, "granted")
                expectation.fulfill()
            },
            error: { _ in
                XCTFail("expected resolve")
            }
        )
        plugin.requestPermissions(call)
        wait(for: [expectation], timeout: 2.0)
    }
}