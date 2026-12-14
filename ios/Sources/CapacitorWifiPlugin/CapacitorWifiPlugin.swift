import Foundation
import Capacitor
import NetworkExtension
import CoreLocation

@objc(CapacitorWifiPlugin)
public class CapacitorWifiPlugin: CAPPlugin, CAPBridgedPlugin, CLLocationManagerDelegate {
    private let pluginVersion: String = "9.1.0"
    public let identifier = "CapacitorWifiPlugin"
    public let jsName = "CapacitorWifi"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "addNetwork", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "connect", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "cancelConnect", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "disconnect", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getAvailableNetworks", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getIpAddress", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getRssi", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getSsid", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getWifiInfo", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "isEnabled", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "startScan", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "checkPermissions", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "requestPermissions", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "isNetworkSaved", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "shareNetwork", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getPluginVersion", returnType: CAPPluginReturnPromise)
    ]

    private var hotspotManager: NEHotspotConfigurationManager?
    private var locationManager: CLLocationManager?
    private var permissionCalls: [CAPPluginCall] = []
    private let connectLock = NSLock()
    private var connectInProgress = false
    private var connectGeneration = 0
    private var activeConnectCall: CAPPluginCall?
    private let defaultConnectTimeoutMs: Double = 30000
    private let ssidVerifyPollSeconds: TimeInterval = 0.5

    override public func load() {
        hotspotManager = NEHotspotConfigurationManager.shared
        locationManager = CLLocationManager()
        locationManager?.delegate = self
    }

    @objc func addNetwork(_ call: CAPPluginCall) {
        guard let ssid = call.getString("ssid") else {
            call.reject("SSID is required")
            return
        }

        let password = call.getString("password")

        let configuration: NEHotspotConfiguration
        if let password = password, !password.isEmpty {
            configuration = NEHotspotConfiguration(ssid: ssid, passphrase: password, isWEP: false)
        } else {
            configuration = NEHotspotConfiguration(ssid: ssid)
        }

        configuration.joinOnce = false

        hotspotManager?.apply(configuration) { error in
            if let error = error {
                call.reject("Failed to add network: \(error.localizedDescription)", nil, error)
            } else {
                call.resolve()
            }
        }
    }

    @objc func connect(_ call: CAPPluginCall) {
        connectLock.lock()
        if connectInProgress {
            connectLock.unlock()
            rejectConnect(
                call,
                code: "CONNECTION_IN_PROGRESS",
                message: "Another Wi-Fi connection attempt is already in progress.",
                stage: "request",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
            return
        }
        connectInProgress = true
        connectGeneration += 1
        let generation = connectGeneration
        activeConnectCall = call
        connectLock.unlock()

        guard let ssid = call.getString("ssid"), !ssid.isEmpty else {
            finishConnectAttempt(generation)
            rejectConnect(
                call,
                code: "INVALID_CONFIGURATION",
                message: "SSID is required.",
                stage: "validation",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
            return
        }

        guard let timeoutMs = resolveTimeoutMs(call) else {
            finishConnectAttempt(generation)
            rejectConnect(
                call,
                code: "INVALID_CONFIGURATION",
                message: "timeoutMs must be a positive number.",
                stage: "validation",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
            return
        }

        let password = call.getString("password")
        if let password = password, !password.isEmpty, !isValidWpaPassphrase(password) {
            finishConnectAttempt(generation)
            rejectConnect(
                call,
                code: "INVALID_CONFIGURATION",
                message: "Invalid WPA passphrase format.",
                stage: "validation",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
            return
        }

        let configuration: NEHotspotConfiguration
        if let password = password, !password.isEmpty {
            configuration = NEHotspotConfiguration(ssid: ssid, passphrase: password, isWEP: false)
        } else {
            configuration = NEHotspotConfiguration(ssid: ssid)
        }

        configuration.joinOnce = call.getBool("joinOnce") ?? false
        let deadline = Date().addingTimeInterval(timeoutMs / 1000.0)

        guard let manager = hotspotManager else {
            finishConnectAttempt(generation)
            rejectConnect(
                call,
                code: "UNKNOWN",
                message: "Hotspot configuration manager is unavailable.",
                stage: "request",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
            return
        }

        manager.apply(configuration) { [weak self] error in
            guard let self = self else { return }

            if let error = error as NSError? {
                if error.domain == NEHotspotConfigurationErrorDomain,
                   error.code == NEHotspotConfigurationError.alreadyAssociated.rawValue {
                    self.verifyConnectedSsid(ssid, generation: generation, deadline: deadline, call: call)
                    return
                }

                let mapped = self.mapHotspotConfigurationError(error)
                guard self.finishConnectAttempt(generation) else { return }
                self.rejectConnect(
                    call,
                    code: mapped.code,
                    message: mapped.message,
                    stage: mapped.stage,
                    nativeCode: error.code,
                    nativeMessage: error.localizedDescription,
                    error: error
                )
                return
            }

            self.verifyConnectedSsid(ssid, generation: generation, deadline: deadline, call: call)
        }
    }

    @objc func cancelConnect(_ call: CAPPluginCall) {
        connectLock.lock()
        let hadPending = connectInProgress
        let pendingCall = activeConnectCall
        if hadPending {
            connectGeneration += 1
            connectInProgress = false
            activeConnectCall = nil
        }
        connectLock.unlock()

        if hadPending, let pendingCall = pendingCall {
            rejectConnect(
                pendingCall,
                code: "CONNECTION_CANCELLED",
                message: "Wi-Fi connection attempt was cancelled.",
                stage: "request",
                nativeCode: nil,
                nativeMessage: nil,
                error: nil
            )
        }
        call.resolve()
    }

    @objc func disconnect(_ call: CAPPluginCall) {
        let ssid = call.getString("ssid")

        if let ssid = ssid {
            hotspotManager?.removeConfiguration(forSSID: ssid)
            call.resolve()
        } else {
            // Disconnect from current network by fetching current SSID asynchronously
            Task {
                if let currentSSID = await fetchCurrentNetwork()?.ssid {
                    self.hotspotManager?.removeConfiguration(forSSID: currentSSID)
                }
                call.resolve()
            }
        }
    }

    @objc func getAvailableNetworks(_ call: CAPPluginCall) {
        call.reject("Not supported on iOS")
    }

    @objc func getIpAddress(_ call: CAPPluginCall) {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?

        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else {
            call.reject("Failed to get IP address")
            return
        }

        defer { freeifaddrs(ifaddr) }

        var ipv4Address: String?
        var routableIPv6Address: String?
        var linkLocalIPv6Address: String?

        for ptr in sequence(first: firstAddr, next: { $0.pointee.ifa_next }) {
            let interface = ptr.pointee
            let addrFamily = interface.ifa_addr.pointee.sa_family
            let name = String(cString: interface.ifa_name)

            guard name == "en0",
                  addrFamily == UInt8(AF_INET) || addrFamily == UInt8(AF_INET6) else { continue }

            var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            getnameinfo(interface.ifa_addr, socklen_t(interface.ifa_addr.pointee.sa_len),
                        &hostname, socklen_t(hostname.count),
                        nil, socklen_t(0), NI_NUMERICHOST)
            let resolved = String(cString: hostname)

            if addrFamily == UInt8(AF_INET) {
                ipv4Address = resolved
                break
            } else if resolved.hasPrefix("fe80") {
                if linkLocalIPv6Address == nil { linkLocalIPv6Address = resolved }
            } else {
                if routableIPv6Address == nil { routableIPv6Address = resolved }
            }
        }

        if let address = ipv4Address ?? routableIPv6Address ?? linkLocalIPv6Address {
            call.resolve(["ipAddress": address])
        } else {
            call.reject("No IP address found")
        }
    }

    @objc func getRssi(_ call: CAPPluginCall) {
        call.reject("Not supported on iOS")
    }

    @objc func getSsid(_ call: CAPPluginCall) {
        Task {
            if let ssid = await fetchCurrentNetwork()?.ssid {
                call.resolve(["ssid": ssid])
            } else {
                call.reject("Failed to get SSID")
            }
        }
    }

    @objc func getWifiInfo(_ call: CAPPluginCall) {
        Task {
            guard let network = await fetchCurrentNetwork() else {
                call.reject("Failed to get SSID")
                return
            }

            var result: [String: Any] = [
                "ssid": network.ssid,
                "bssid": network.bssid
            ]

            // Get IP Address
            if let ipAddress = self.getIPAddress() {
                result["ip"] = ipAddress
            } else {
                call.reject("Failed to get IP address")
                return
            }

            // Note: frequency, linkSpeed, and signalStrength are not available on iOS
            // through public APIs, so we only return ssid, bssid, and ip

            call.resolve(result)
        }
    }

    @objc func isEnabled(_ call: CAPPluginCall) {
        call.reject("Not supported on iOS")
    }

    @objc func startScan(_ call: CAPPluginCall) {
        call.reject("Not supported on iOS")
    }

    @objc override public func checkPermissions(_ call: CAPPluginCall) {
        let status = getLocationPermissionStatus()
        call.resolve(["location": status, "localNetwork": "granted"])
    }

    func requestedPermissionNames(from call: CAPPluginCall) -> [String]? {
        if let permissions = call.getArray("permissions", String.self) {
            return permissions
        }
        if let permissions = call.getArray("permissions") as? [String] {
            return permissions
        }
        guard let raw = call.options["permissions"] else {
            return nil
        }
        if let permissions = raw as? [String] {
            return permissions
        }
        if let permissions = raw as? [Any] {
            let names = permissions.compactMap { $0 as? String }
            // A nonempty array with no string names (for example [42]) is unparseable, not an explicit empty list.
            if names.isEmpty && !permissions.isEmpty {
                return nil
            }
            return names
        }
        return nil
    }

    func shouldRequestLocationPermission(for call: CAPPluginCall) -> Bool {
        if let permissions = requestedPermissionNames(from: call) {
            if permissions.isEmpty {
                return true
            }
            return permissions.contains("location")
        }
        if call.options.keys.contains("permissions") {
            return false
        }
        return true
    }

    @objc override public func requestPermissions(_ call: CAPPluginCall) {
        if !shouldRequestLocationPermission(for: call) {
            checkPermissions(call)
            return
        }

        let promptForLocation: () -> Void = {
            let status = self.getLocationPermissionStatus()
            if status != "prompt" {
                call.resolve(["location": status, "localNetwork": "granted"])
                return
            }
            self.permissionCalls.append(call)
            if self.permissionCalls.count > 1 {
                return
            }
            self.locationManager?.requestWhenInUseAuthorization()
        }

        if Thread.isMainThread {
            promptForLocation()
        } else {
            DispatchQueue.main.async(execute: promptForLocation)
        }
    }

    @objc func isNetworkSaved(_ call: CAPPluginCall) {
        guard let ssid = call.getString("ssid") else {
            call.reject("SSID is required")
            return
        }

        guard let manager = hotspotManager else {
            call.reject("Hotspot configuration manager is unavailable")
            return
        }

        manager.getConfiguredSSIDs { ssids in
            call.resolve(["isSaved": ssids.contains(ssid)])
        }
    }

    @objc func shareNetwork(_ call: CAPPluginCall) {
        if #available(iOS 26.2, *) {
            #if canImport(AccessorySetupKit) && canImport(WiFiInfrastructure)
            let bluetoothIdentifier = call.getString("bluetoothIdentifier")
            let accessoryIdentifier = call.getString("accessoryIdentifier")
            let requestAuthorization = call.getBool("requestAuthorization") ?? false
            let askToShare = call.getBool("askToShare") ?? true

            Task {
                do {
                    let response = try await WifiNetworkSharingHelper.shareNetwork(
                        WifiNetworkSharingHelper.ShareRequest(
                            bluetoothIdentifier: bluetoothIdentifier,
                            accessoryIdentifier: accessoryIdentifier,
                            requestAuthorization: requestAuthorization,
                            askToShare: askToShare
                        )
                    )

                    var result = JSObject()
                    result["started"] = response.started
                    if let authorizationState = response.authorizationState {
                        result["authorizationState"] = authorizationState
                    }
                    if let askToShareState = response.askToShareState {
                        result["askToShareState"] = askToShareState
                    }
                    call.resolve(result)
                } catch {
                    call.reject(error.localizedDescription, nil, error)
                }
            }
            return
            #endif
        }

        call.reject("Wi-Fi Infrastructure sharing requires iOS 26.2 or later.")
    }

    @objc func getPluginVersion(_ call: CAPPluginCall) {
        call.resolve(["version": self.pluginVersion])
    }


    private func resolveTimeoutMs(_ call: CAPPluginCall) -> Double? {
        guard let raw = call.getValue("timeoutMs"), !(raw is NSNull) else {
            return defaultConnectTimeoutMs
        }
        if let value = call.getDouble("timeoutMs") {
            return value > 0 ? value : nil
        }
        if let value = call.getInt("timeoutMs") {
            return value > 0 ? Double(value) : nil
        }
        return nil
    }

    /// Atomically claims the active attempt. Returns true only for the caller that ends the attempt, so a
    /// terminal result is delivered at most once and never after cancelConnect() claimed it.
    @discardableResult
    private func finishConnectAttempt(_ generation: Int) -> Bool {
        connectLock.lock()
        defer { connectLock.unlock() }
        guard connectGeneration == generation, connectInProgress else {
            return false
        }
        connectInProgress = false
        activeConnectCall = nil
        return true
    }

    internal func testing_finishConnectAttempt(_ generation: Int) -> Bool {
        return finishConnectAttempt(generation)
    }

    internal func testing_setPendingConnect(_ call: CAPPluginCall) {
        connectLock.lock()
        connectInProgress = true
        connectGeneration += 1
        activeConnectCall = call
        connectLock.unlock()
    }

    internal var testing_isConnectInProgress: Bool {
        connectLock.lock()
        defer { connectLock.unlock() }
        return connectInProgress
    }

    internal var testing_connectGeneration: Int {
        connectLock.lock()
        defer { connectLock.unlock() }
        return connectGeneration
    }

    private func isCurrentConnectAttempt(_ generation: Int) -> Bool {
        connectLock.lock()
        defer { connectLock.unlock() }
        return connectGeneration == generation && connectInProgress
    }

    private func verifyConnectedSsid(_ expectedSsid: String, generation: Int, deadline: Date, call: CAPPluginCall) {
        Task { [weak self] in
            guard let self = self else { return }

            while true {
                guard self.isCurrentConnectAttempt(generation) else { return }

                if Date() > deadline {
                    guard self.finishConnectAttempt(generation) else { return }
                    self.rejectConnect(
                        call,
                        code: "CONNECTION_TIMEOUT",
                        message: "Timed out waiting for Wi-Fi connection confirmation.",
                        stage: "verification",
                        nativeCode: nil,
                        nativeMessage: nil,
                        error: nil
                    )
                    return
                }

                if let current = await self.fetchCurrentNetwork()?.ssid, current == expectedSsid {
                    guard self.finishConnectAttempt(generation) else { return }
                    call.resolve()
                    return
                }

                try? await Task.sleep(nanoseconds: UInt64(self.ssidVerifyPollSeconds * 1_000_000_000))
            }
        }
    }

    private func isValidWpaPassphrase(_ password: String) -> Bool {
        let length = password.count
        if length >= 8 && length <= 63 {
            return true
        }
        if length == 64 {
            let hex = CharacterSet(charactersIn: "0123456789abcdefABCDEF")
            return password.unicodeScalars.allSatisfy { hex.contains($0) }
        }
        return false
    }

    private func mapHotspotConfigurationError(_ error: NSError) -> (code: String, message: String, stage: String) {
        guard error.domain == NEHotspotConfigurationErrorDomain,
              let hotspotError = NEHotspotConfigurationError(rawValue: error.code) else {
            return ("UNKNOWN", "An unexpected Wi-Fi connection error occurred.", "request")
        }

        switch hotspotError {
        case .invalidSSID, .invalidSSIDPrefix, .invalidWPAPassphrase, .invalidWEPPassphrase,
             .invalidEAPSettings, .invalidHS20Settings, .invalidHS20DomainName:
            return ("INVALID_CONFIGURATION", "Invalid Wi-Fi connection configuration.", "validation")
        case .userDenied:
            return ("USER_DENIED", "The user denied the Wi-Fi connection request.", "request")
        case .pending:
            return ("CONNECTION_IN_PROGRESS", "Another Wi-Fi connection attempt is already in progress.", "request")
        case .internal, .systemConfiguration, .joinOnceNotSupported, .applicationIsNotInForeground:
            return ("CONNECTION_FAILED", "Failed to connect to network.", "request")
        case .invalid, .unknown:
            return ("UNKNOWN", "An unexpected Wi-Fi connection error occurred.", "request")
        case .alreadyAssociated:
            return ("CONNECTION_FAILED", "Failed to connect to network.", "verification")
        @unknown default:
            return ("CONNECTION_FAILED", "Failed to connect to network.", "request")
        }
    }

    private func rejectConnect(
        _ call: CAPPluginCall,
        code: String,
        message: String,
        stage: String,
        nativeCode: Int?,
        nativeMessage: String?,
        error: Error?
    ) {
        var data = JSObject()
        data["platform"] = "ios"
        data["connectionStage"] = stage
        if let nativeCode = nativeCode {
            data["nativeCode"] = nativeCode
        }
        if let nativeMessage = nativeMessage {
            data["nativeMessage"] = nativeMessage
        }
        call.reject(message, code, error, data)
    }

    // MARK: - Helper Methods

    /// Fetches the current Wi-Fi network asynchronously.
    /// NEHotspotNetwork.fetchCurrent uses a completion handler (async), so we bridge it
    /// with withCheckedContinuation to avoid returning nil before the callback fires.
    private func fetchCurrentNetwork() async -> NEHotspotNetwork? {
        await withCheckedContinuation { continuation in
            NEHotspotNetwork.fetchCurrent { network in
                continuation.resume(returning: network)
            }
        }
    }

    private func getIPAddress() -> String? {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?

        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else {
            return nil
        }

        defer { freeifaddrs(ifaddr) }

        var ipv4Address: String?
        var routableIPv6Address: String?
        var linkLocalIPv6Address: String?

        for ptr in sequence(first: firstAddr, next: { $0.pointee.ifa_next }) {
            let interface = ptr.pointee
            let addrFamily = interface.ifa_addr.pointee.sa_family
            let name = String(cString: interface.ifa_name)

            guard name == "en0",
                  addrFamily == UInt8(AF_INET) || addrFamily == UInt8(AF_INET6) else { continue }

            var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            getnameinfo(interface.ifa_addr, socklen_t(interface.ifa_addr.pointee.sa_len),
                        &hostname, socklen_t(hostname.count),
                        nil, socklen_t(0), NI_NUMERICHOST)
            let resolved = String(cString: hostname)

            if addrFamily == UInt8(AF_INET) {
                ipv4Address = resolved
                break
            } else if resolved.hasPrefix("fe80") {
                if linkLocalIPv6Address == nil { linkLocalIPv6Address = resolved }
            } else {
                if routableIPv6Address == nil { routableIPv6Address = resolved }
            }
        }

        return ipv4Address ?? routableIPv6Address ?? linkLocalIPv6Address
    }

    private func getLocationPermissionStatus() -> String {
        let manager = locationManager ?? CLLocationManager()
        switch manager.authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse:
            return "granted"
        case .denied, .restricted:
            return "denied"
        case .notDetermined:
            return "prompt"
        @unknown default:
            return "prompt"
        }
    }

    public func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        resolvePermissionCallIfNeeded()
    }

    public func locationManager(_ manager: CLLocationManager, didChangeAuthorization status: CLAuthorizationStatus) {
        resolvePermissionCallIfNeeded()
    }

    private func resolvePermissionCallIfNeeded() {
        if !Thread.isMainThread {
            DispatchQueue.main.async {
                self.resolvePermissionCallIfNeeded()
            }
            return
        }

        if permissionCalls.isEmpty {
            return
        }

        let status = getLocationPermissionStatus()
        if status == "prompt" {
            return
        }

        let pendingCalls = permissionCalls
        permissionCalls.removeAll()
        for pendingCall in pendingCalls {
            pendingCall.resolve(["location": status, "localNetwork": "granted"])
        }
    }
}
