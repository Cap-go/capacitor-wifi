import type { PluginListenerHandle } from '@capacitor/core';

/**
 * WiFi plugin for managing device WiFi connectivity
 *
 * @since 7.0.0
 */
export interface CapacitorWifiPlugin {
  /**
   * Show a system dialog to add a Wi-Fi network to the device.
   * On Android SDK 30+, this opens the system Wi-Fi settings with the network pre-filled.
   * On iOS, this connects to the network directly.
   *
   * @param options - Network configuration options
   * @returns Promise that resolves when the network is added
   * @throws Error if adding the network fails
   * @since 7.0.0
   * @example
   * ```typescript
   * await CapacitorWifi.addNetwork({
   *   ssid: 'MyNetwork',
   *   password: 'mypassword',
   *   isHiddenSsid: false,
   *   securityType: NetworkSecurityType.WPA2_PSK
   * });
   * ```
   */
  addNetwork(options: AddNetworkOptions): Promise<void>;

  /**
   * Connect to a Wi-Fi network.
   * On Android, this creates a temporary connection that doesn't route traffic through the network by default.
   * Set autoRouteTraffic to true to bind app traffic to the connected network (useful for local/device-hosted APs).
   * When the app targets API 37+ and runs on an Android 17 (API 37)+ device, `autoRouteTraffic: true` also needs the
   * `localNetwork` runtime permission (`ACCESS_LOCAL_NETWORK`, NEARBY_DEVICES group), which the app must declare in its
   * own AndroidManifest.xml. The plugin prompts for it on connect and rejects with `PERMISSION_DENIED` if it is denied
   * or not declared. Apps targeting API 36 or lower are never prompted (local network access comes with INTERNET).
   * For a persistent connection on Android, use addNetwork() instead.
   * On iOS, this creates a persistent connection by default.
   * Set `joinOnce` to `true` on iOS for a temporary connection that is removed when the app quits, sleeps, or stays in the background for more than 15 seconds.
   *
   * Resolves only after the device is confirmed associated with the requested SSID.
   * On failure, rejects with a Capacitor error that includes a stable `code`
   * from {@link WifiConnectionErrorCode}. Prefer `error.code` over parsing `error.message`.
   * Specific codes are returned only when the native OS provides that reason;
   * otherwise the plugin returns `CONNECTION_FAILED`.
   *
   * @param options - Connection options
   * @returns Promise that resolves when connected
   * @throws CapacitorException with `code` from {@link WifiConnectionErrorCode}
   * @since 7.0.0
   * @example
   * ```typescript
   * try {
   *   await CapacitorWifi.connect({
   *     ssid: 'MyNetwork',
   *     password: 'mypassword',
   *     autoRouteTraffic: true, // Android only
   *     timeoutMs: 30000,
   *   });
   * } catch (error: any) {
   *   switch (error.code) {
   *     case WifiConnectionErrorCode.WIFI_DISABLED:
   *       // Ask the user to enable Wi-Fi
   *       break;
   *     case WifiConnectionErrorCode.PERMISSION_DENIED:
   *       // Request location and, for targetSdk 37+ apps on Android 17+, localNetwork when using autoRouteTraffic
   *       break;
   *     default:
   *       // Generic connection error
   *       break;
   *   }
   * }
   * ```
   */
  connect(options: ConnectOptions): Promise<void>;

  /**
   * Cancel a pending {@link connect} call without disconnecting an established network.
   *
   * If a connection attempt is still in progress, the pending `connect()` rejects once with
   * {@link WifiConnectionErrorCode.CONNECTION_CANCELLED}. Timers, SSID verification, network
   * requests, listeners, and temporary routing owned by that attempt are torn down. Pending plugin
   * state is cleared before this method resolves so another `connect()` (including to the same
   * SSID) can start immediately.
   *
   * If no attempt is pending or it already completed, this resolves without changing the current
   * Wi-Fi association. Repeated calls are safe.
   *
   * The OS may keep a system consent dialog open or finish work already started; this API only
   * guarantees plugin state and promises.
   *
   * @returns Promise that resolves when cancellation is applied (or when there was nothing to cancel)
   * @since 9.2.0
   * @example
   * ```typescript
   * const connectPromise = CapacitorWifi.connect({ ssid: 'MyNetwork', password: 'password123' });
   * await CapacitorWifi.cancelConnect();
   * try {
   *   await connectPromise;
   * } catch (error: any) {
   *   if (error.code === WifiConnectionErrorCode.CONNECTION_CANCELLED) {
   *     // User chose another network
   *   }
   * }
   * ```
   */
  cancelConnect(): Promise<void>;

  /**
   * Disconnect from the current Wi-Fi network.
   * On iOS, only disconnects from networks that were added via this plugin.
   *
   * @param options - Optional disconnect options
   * @returns Promise that resolves when disconnected
   * @throws Error if disconnection fails
   * @since 7.0.0
   * @example
   * ```typescript
   * await CapacitorWifi.disconnect();
   * ```
   */
  disconnect(options?: DisconnectOptions): Promise<void>;

  /**
   * Get a list of available Wi-Fi networks from the last scan.
   * Only available on Android.
   *
   * @returns Promise that resolves with the list of networks
   * @throws Error if getting networks fails or on unsupported platform
   * @since 7.0.0
   * @example
   * ```typescript
   * const { networks } = await CapacitorWifi.getAvailableNetworks();
   * networks.forEach(network => {
   *   console.log(`SSID: ${network.ssid}, Signal: ${network.rssi} dBm`);
   * });
   * ```
   */
  getAvailableNetworks(): Promise<GetAvailableNetworksResult>;

  /**
   * Get the device's current IP address.
   * Available on both Android and iOS.
   *
   * @returns Promise that resolves with the IP address
   * @throws Error if getting IP address fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const { ipAddress } = await CapacitorWifi.getIpAddress();
   * console.log('IP Address:', ipAddress);
   * ```
   */
  getIpAddress(): Promise<GetIpAddressResult>;

  /**
   * Get the received signal strength indicator (RSSI) of the current network in dBm.
   * Only available on Android.
   *
   * @returns Promise that resolves with the RSSI value
   * @throws Error if getting RSSI fails or on unsupported platform
   * @since 7.0.0
   * @example
   * ```typescript
   * const { rssi } = await CapacitorWifi.getRssi();
   * console.log('Signal strength:', rssi, 'dBm');
   * ```
   */
  getRssi(): Promise<GetRssiResult>;

  /**
   * Get the service set identifier (SSID) of the current network.
   * Available on both Android and iOS.
   *
   * @returns Promise that resolves with the SSID
   * @throws Error if getting SSID fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const { ssid } = await CapacitorWifi.getSsid();
   * console.log('Connected to:', ssid);
   * ```
   */
  getSsid(): Promise<GetSsidResult>;

  /**
   * Get comprehensive information about the currently connected WiFi network.
   * This method provides detailed network information including SSID, BSSID, IP address,
   * frequency, link speed, and signal strength in a single call.
   * On iOS, some fields may not be available and will be undefined.
   *
   * @returns Promise that resolves with the WiFi information
   * @throws Error if getting WiFi info fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const info = await CapacitorWifi.getWifiInfo();
   * console.log('Network:', info.ssid);
   * console.log('BSSID:', info.bssid);
   * console.log('IP:', info.ip);
   * console.log('Frequency:', info.frequency, 'MHz');
   * console.log('Speed:', info.linkSpeed, 'Mbps');
   * console.log('Signal:', info.signalStrength);
   * ```
   */
  getWifiInfo(): Promise<WifiInfo>;

  /**
   * Check if Wi-Fi is enabled on the device.
   * Only available on Android.
   *
   * @returns Promise that resolves with the Wi-Fi enabled status
   * @throws Error if checking status fails or on unsupported platform
   * @since 7.0.0
   * @example
   * ```typescript
   * const { enabled } = await CapacitorWifi.isEnabled();
   * console.log('WiFi is', enabled ? 'enabled' : 'disabled');
   * ```
   */
  isEnabled(): Promise<IsEnabledResult>;

  /**
   * Start scanning for Wi-Fi networks.
   * Only available on Android.
   * Results are delivered via the 'networksScanned' event listener.
   * Note: May fail due to system throttling or hardware issues.
   *
   * @returns Promise that resolves when scan starts
   * @throws Error if scan fails or on unsupported platform
   * @since 7.0.0
   * @example
   * ```typescript
   * await CapacitorWifi.addListener('networksScanned', () => {
   *   console.log('Scan completed');
   * });
   * await CapacitorWifi.startScan();
   * ```
   */
  startScan(): Promise<void>;

  /**
   * Check permission status for Wi-Fi related runtime permissions.
   * Location permission is required for Wi-Fi operations on both platforms.
   * On Android, `localNetwork` reflects `ACCESS_LOCAL_NETWORK` only when the app targets API 37+ and runs on an
   * Android 17 (API 37)+ device. It is `granted` otherwise (local network access comes with INTERNET), and `denied`
   * when the app targets API 37+ but does not declare `ACCESS_LOCAL_NETWORK` in its manifest.
   * On iOS, `localNetwork` is always `granted` (not applicable). On web, permission methods are not implemented.
   *
   * @returns Promise that resolves with the permission status
   * @throws Error if checking permissions fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const status = await CapacitorWifi.checkPermissions();
   * console.log('Location permission:', status.location);
   * console.log('Local network permission:', status.localNetwork);
   * ```
   */
  checkPermissions(): Promise<PermissionStatus>;

  /**
   * Request Wi-Fi related runtime permissions from the user.
   * Location permission is required for Wi-Fi operations on both platforms.
   * Request `localNetwork` before `connect({ autoRouteTraffic: true })` to local APs. Android only prompts for it when
   * the app targets API 37+, runs on an Android 17 (API 37)+ device, and declares `ACCESS_LOCAL_NETWORK`; otherwise
   * the current `localNetwork` state is returned without a prompt. On iOS, requesting only `localNetwork` does not
   * trigger the location prompt.
   * Default selection: with no `options` or an empty `permissions` list, every alias is requested. On Android that
   * includes `localNetwork` when the app targets API 37+, runs on Android 17 (API 37)+ and declares
   * `ACCESS_LOCAL_NETWORK`, so the user may see both prompts. Pass `permissions: ['location']` to request location only.
   *
   * @param options - Optional permission request options
   * @returns Promise that resolves with the updated permission status
   * @throws Error if requesting permissions fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const status = await CapacitorWifi.requestPermissions({
   *   permissions: ['location', 'localNetwork'],
   * });
   * if (status.location === 'granted' && status.localNetwork === 'granted') {
   *   console.log('Permissions granted');
   * }
   * ```
   */
  requestPermissions(options?: RequestPermissionsOptions): Promise<PermissionStatus>;

  /**
   * Add a listener for the 'networksScanned' event.
   * Only available on Android.
   * This event is fired when Wi-Fi scan results are available.
   *
   * @param eventName - The event name ('networksScanned')
   * @param listenerFunc - The callback function to execute
   * @returns Promise that resolves with a listener handle
   * @since 7.0.0
   * @example
   * ```typescript
   * const listener = await CapacitorWifi.addListener('networksScanned', async () => {
   *   const { networks } = await CapacitorWifi.getAvailableNetworks();
   *   console.log('Found networks:', networks);
   * });
   * ```
   */
  addListener(eventName: 'networksScanned', listenerFunc: () => void): Promise<PluginListenerHandle>;

  /**
   * Remove all listeners for this plugin.
   *
   * @returns Promise that resolves when all listeners are removed
   * @since 7.0.0
   * @example
   * ```typescript
   * await CapacitorWifi.removeAllListeners();
   * ```
   */
  removeAllListeners(): Promise<void>;

  /**
   * Check whether a network with the given SSID has already been saved/configured by this app.
   * On Android SDK 30+, this checks the app's Wi-Fi network suggestions.
   * On older Android (including SDK 29), this checks the system's configured networks list.
   * On iOS, this checks the hotspot configurations managed by this app.
   * Use this to decide whether to call addNetwork() (first time) or connect() (already saved).
   *
   * @param options - Options containing the SSID to check
   * @returns Promise that resolves with whether the network is saved
   * @throws Error if the check fails
   * @since 8.2.0
   * @example
   * ```typescript
   * const { isSaved } = await CapacitorWifi.isNetworkSaved({ ssid: 'MyNetwork' });
   * if (isSaved) {
   *   await CapacitorWifi.connect({ ssid: 'MyNetwork', password: 'mypassword' });
   * } else {
   *   await CapacitorWifi.addNetwork({ ssid: 'MyNetwork', password: 'mypassword' });
   * }
   * ```
   */
  isNetworkSaved(options: IsNetworkSavedOptions): Promise<IsNetworkSavedResult>;

  /**
   * Share Wi-Fi network credentials using platform-native sharing flows.
   *
   * On Android 10+, this uses Wi-Fi Easy Connect (DPP). When `dppUri` is provided, the system
   * provisions credentials to the target device. Otherwise, it opens the system UI to share the
   * current or specified network (optionally via QR code when `ssid` and `password` are provided).
   *
   * On iOS 26.2+, this uses the Wi-Fi Infrastructure framework with a paired AccessorySetupKit
   * accessory. The host app must pair the accessory first and pass its `bluetoothIdentifier` or
   * `accessoryIdentifier`. The app also needs the `com.apple.developer.wifi-infrastructure` entitlement.
   *
   * @param options - Sharing options
   * @returns Promise that resolves when the sharing flow starts or completes
   * @throws Error if sharing is unavailable or fails
   * @since 8.4.0
   * @example
   * ```typescript
   * // Android: provision credentials to an IoT device via DPP URI
   * await CapacitorWifi.shareNetwork({ dppUri: 'DPP:...' });
   *
   * // Android: show system UI to share the current network
   * await CapacitorWifi.shareNetwork();
   *
   * // iOS: share with a paired Bluetooth accessory
   * await CapacitorWifi.shareNetwork({
   *   bluetoothIdentifier: accessory.bluetoothIdentifier,
   *   requestAuthorization: true,
   *   askToShare: true,
   * });
   * ```
   */
  shareNetwork(options?: ShareNetworkOptions): Promise<ShareNetworkResult>;

  /**
   * Get the native plugin version.
   *
   * @returns Promise that resolves with the plugin version
   * @throws Error if getting the version fails
   * @since 7.0.0
   * @example
   * ```typescript
   * const { version } = await CapacitorWifi.getPluginVersion();
   * console.log('Plugin version:', version);
   * ```
   */
  getPluginVersion(): Promise<{ version: string }>;
}

/**
 * Options for adding a network
 *
 * @since 7.0.0
 */
export interface AddNetworkOptions {
  /**
   * The SSID of the network to add
   *
   * @since 7.0.0
   */
  ssid: string;

  /**
   * The password for the network (optional for open networks)
   *
   * @since 7.0.0
   */
  password?: string;

  /**
   * Whether the network is hidden (Android only)
   *
   * @since 7.0.0
   * @default false
   */
  isHiddenSsid?: boolean;

  /**
   * The security type of the network (Android only)
   *
   * @since 7.0.0
   * @default NetworkSecurityType.WPA2_PSK
   */
  securityType?: NetworkSecurityType;
}

/**
 * Options for connecting to a network
 *
 * @since 7.0.0
 */
export interface ConnectOptions {
  /**
   * The SSID of the network to connect to
   *
   * @since 7.0.0
   */
  ssid: string;

  /**
   * The password for the network (optional for open networks)
   *
   * @since 7.0.0
   */
  password?: string;

  /**
   * Whether the network is hidden (Android only)
   *
   * @since 7.0.0
   * @default false
   */
  isHiddenSsid?: boolean;

  /**
   * Whether to automatically route app traffic through the connected Wi-Fi network (Android only)
   * When enabled, it binds the app process to the connected network using ConnectivityManager.bindProcessToNetwork()
   * This is useful for connecting to local/device-hosted APs (e.g., ESP32, IoT devices) that don't have internet access.
   * When the app targets API 37+ and runs on an Android 17 (API 37)+ device, also requires the `localNetwork` permission for LAN HTTP/WebSocket traffic.
   *
   * @since 7.0.0
   * @default false
   */
  autoRouteTraffic?: boolean;

  /**
   * Maximum time in milliseconds to wait for confirmation that the device is associated
   * with the requested SSID before rejecting with `CONNECTION_TIMEOUT`.
   * Must be a positive number when provided.
   *
   * @since 8.5.0
   * @default 30000
   */
  timeoutMs?: number;

  /**
   * Whether the iOS hotspot configuration should be removed after the app quits, the device sleeps,
   * or the app stays in the background for more than 15 seconds (iOS only).
   * Maps to `NEHotspotConfiguration.joinOnce`.
   *
   * @since 8.6.0
   * @default false
   */
  joinOnce?: boolean;
}

/**
 * Stable error codes returned by {@link CapacitorWifiPlugin.connect} on failure.
 * Specific codes are returned only when the native platform explicitly provides that reason.
 * Otherwise the plugin returns {@link WifiConnectionErrorCode.CONNECTION_FAILED}.
 *
 * @since 8.5.0
 */
export enum WifiConnectionErrorCode {
  /**
   * The SSID, password format, security configuration, timeout, or native request parameters are invalid.
   *
   * @since 8.5.0
   */
  INVALID_CONFIGURATION = 'INVALID_CONFIGURATION',

  /**
   * A required permission or authorization is missing or was denied.
   *
   * @since 8.5.0
   */
  PERMISSION_DENIED = 'PERMISSION_DENIED',

  /**
   * Wi-Fi is disabled and the connection cannot be started.
   *
   * @since 8.5.0
   */
  WIFI_DISABLED = 'WIFI_DISABLED',

  /**
   * The native API explicitly reports that the user rejected the connection request.
   * Available on iOS; on Android only when the OS reports user rejection (API 36+).
   *
   * @since 8.5.0
   */
  USER_DENIED = 'USER_DENIED',

  /**
   * The native API explicitly reports an authentication failure.
   * Not reliably available on Android API 29–33.
   *
   * @since 8.5.0
   */
  AUTHENTICATION_FAILED = 'AUTHENTICATION_FAILED',

  /**
   * The native API explicitly reports that the requested access point was not found.
   * Not reliably available on Android API 29–33.
   *
   * @since 8.5.0
   */
  NETWORK_NOT_FOUND = 'NETWORK_NOT_FOUND',

  /**
   * The plugin timeout expired before the requested network was confirmed as connected.
   *
   * @since 8.5.0
   */
  CONNECTION_TIMEOUT = 'CONNECTION_TIMEOUT',

  /**
   * The connection failed, but the platform did not provide a reliable detailed reason.
   *
   * @since 8.5.0
   */
  CONNECTION_FAILED = 'CONNECTION_FAILED',

  /**
   * Another Wi-Fi connection attempt is already active.
   *
   * @since 8.5.0
   */
  CONNECTION_IN_PROGRESS = 'CONNECTION_IN_PROGRESS',

  /**
   * The app cancelled the connection attempt via {@link CapacitorWifiPlugin.cancelConnect}.
   *
   * @since 9.2.0
   */
  CONNECTION_CANCELLED = 'CONNECTION_CANCELLED',

  /**
   * An unexpected plugin or native error occurred.
   *
   * @since 8.5.0
   */
  UNKNOWN = 'UNKNOWN',
}

/**
 * Optional platform-specific diagnostics attached to a rejected `connect()` call.
 * Applications should depend only on the stable plugin `code`.
 *
 * @since 8.5.0
 */
export interface WifiConnectionErrorData {
  /**
   * Platform that produced the error
   *
   * @since 8.5.0
   */
  platform: 'android' | 'ios';

  /**
   * Native error or reason code when available
   *
   * @since 8.5.0
   */
  nativeCode?: number | string;

  /**
   * Native error message when available (may be localized; do not parse for logic)
   *
   * @since 8.5.0
   */
  nativeMessage?: string;

  /**
   * Android API level of the device
   *
   * @since 8.5.0
   */
  androidApiLevel?: number;

  /**
   * Stage of the connection flow where the failure occurred
   *
   * @since 8.5.0
   */
  connectionStage?:
    | 'validation'
    | 'permission'
    | 'request'
    | 'association'
    | 'authentication'
    | 'ipProvisioning'
    | 'verification';
}

/**
 * Options for disconnecting from a network
 *
 * @since 7.0.0
 */
export interface DisconnectOptions {
  /**
   * The SSID of the network to disconnect from (optional)
   *
   * @since 7.0.0
   */
  ssid?: string;
}

/**
 * Result from getAvailableNetworks()
 *
 * @since 7.0.0
 */
export interface GetAvailableNetworksResult {
  /**
   * List of available networks
   *
   * @since 7.0.0
   */
  networks: Network[];
}

/**
 * Represents a Wi-Fi network
 *
 * @since 7.0.0
 */
export interface Network {
  /**
   * The SSID of the network
   *
   * @since 7.0.0
   */
  ssid: string;

  /**
   * The signal strength in dBm
   *
   * @since 7.0.0
   */
  rssi: number;

  /**
   * The security types supported by this network (Android SDK 33+ only)
   *
   * @since 7.0.0
   */
  securityTypes?: NetworkSecurityType[];
}

/**
 * Result from getIpAddress()
 *
 * @since 7.0.0
 */
export interface GetIpAddressResult {
  /**
   * The device's IP address
   *
   * @since 7.0.0
   */
  ipAddress: string;
}

/**
 * Result from getRssi()
 *
 * @since 7.0.0
 */
export interface GetRssiResult {
  /**
   * The signal strength in dBm
   *
   * @since 7.0.0
   */
  rssi: number;
}

/**
 * Result from getSsid()
 *
 * @since 7.0.0
 */
export interface GetSsidResult {
  /**
   * The SSID of the current network
   *
   * @since 7.0.0
   */
  ssid: string;
}

/**
 * Comprehensive WiFi information
 *
 * @since 7.0.0
 */
export interface WifiInfo {
  /**
   * The SSID (network name) of the current network
   *
   * @since 7.0.0
   */
  ssid: string;

  /**
   * The BSSID (MAC address) of the access point.
   * Not available on iOS.
   *
   * @since 7.0.0
   */
  bssid?: string;

  /**
   * The device's IP address on the network
   *
   * @since 7.0.0
   */
  ip: string;

  /**
   * The network frequency in MHz.
   * Not available on iOS.
   *
   * @since 7.0.0
   */
  frequency?: number;

  /**
   * The connection speed in Mbps.
   * Not available on iOS.
   *
   * @since 7.0.0
   */
  linkSpeed?: number;

  /**
   * The signal strength (0-100).
   * Calculated from RSSI on Android.
   * Not available on iOS.
   *
   * @since 7.0.0
   */
  signalStrength?: number;
}

/**
 * Result from isEnabled()
 *
 * @since 7.0.0
 */
export interface IsEnabledResult {
  /**
   * Whether Wi-Fi is enabled
   *
   * @since 7.0.0
   */
  enabled: boolean;
}

/**
 * Permission status
 *
 * @since 7.0.0
 */
export interface PermissionStatus {
  /**
   * Location permission state
   *
   * @since 7.0.0
   */
  location: PermissionState;

  /**
   * Local network permission state (Android `ACCESS_LOCAL_NETWORK`).
   * Runtime state only when the app targets API 37+ and runs on an Android 17 (API 37)+ device; `denied` in that case
   * if the app manifest does not declare `ACCESS_LOCAL_NETWORK`. Always `granted` for apps targeting API 36 or lower,
   * on devices below API 37, and on iOS. Omitted on web.
   *
   * @since 9.1.0
   */
  localNetwork?: PermissionState | 'prompt-with-rationale';
}

/**
 * Possible permission states
 *
 * @since 7.0.0
 */
export type PermissionState = 'granted' | 'denied' | 'prompt';

/**
 * Options for requesting permissions
 *
 * @since 7.0.0
 */
export interface RequestPermissionsOptions {
  /**
   * Permissions to request.
   * Omitted or empty requests every alias (`location`, plus `localNetwork` on Android when it is enforced and declared).
   *
   * @since 7.0.0
   */
  permissions?: ('location' | 'localNetwork')[];
}

/**
 * Network security types
 *
 * @since 7.0.0
 */
export enum NetworkSecurityType {
  /**
   * Open network with no security
   *
   * @since 7.0.0
   */
  OPEN = 0,

  /**
   * WEP security
   *
   * @since 7.0.0
   */
  WEP = 1,

  /**
   * WPA/WPA2 Personal (PSK)
   *
   * @since 7.0.0
   */
  WPA2_PSK = 2,

  /**
   * WPA/WPA2/WPA3 Enterprise (EAP)
   *
   * @since 7.0.0
   */
  EAP = 3,

  /**
   * WPA3 Personal (SAE)
   *
   * @since 7.0.0
   */
  SAE = 4,

  /**
   * WPA3 Enterprise
   *
   * @since 7.0.0
   */
  WPA3_ENTERPRISE = 5,

  /**
   * WPA3 Enterprise 192-bit mode
   *
   * @since 7.0.0
   */
  WPA3_ENTERPRISE_192_BIT = 6,

  /**
   * Passpoint network
   *
   * @since 7.0.0
   */
  PASSPOINT = 7,

  /**
   * Enhanced Open (OWE)
   *
   * @since 7.0.0
   */
  OWE = 8,

  /**
   * WAPI PSK
   *
   * @since 7.0.0
   */
  WAPI_PSK = 9,

  /**
   * WAPI Certificate
   *
   * @since 7.0.0
   */
  WAPI_CERT = 10,
}

/**
 * Options for checking whether a network is saved
 *
 * @since 8.2.0
 */
export interface IsNetworkSavedOptions {
  /**
   * The SSID of the network to check
   *
   * @since 8.2.0
   */
  ssid: string;
}

/**
 * Result from isNetworkSaved()
 *
 * @since 8.2.0
 */
export interface IsNetworkSavedResult {
  /**
   * Whether the network has already been saved/configured by this app
   *
   * @since 8.2.0
   */
  isSaved: boolean;
}

/**
 * Options for sharing Wi-Fi network credentials
 *
 * @since 8.4.0
 */
export interface ShareNetworkOptions {
  /**
   * Android: Wi-Fi Easy Connect (DPP) URI from the target device.
   * When provided, launches the system UI to provision Wi-Fi credentials to that device.
   *
   * @since 8.4.0
   */
  dppUri?: string;

  /**
   * Network SSID to share via QR code on Android.
   * When omitted, the system uses the currently connected network when possible.
   *
   * @since 8.4.0
   */
  ssid?: string;

  /**
   * Network password for QR code sharing on Android.
   * Required when sharing a specific WPA/WPA2/WPA3 network via QR code.
   * iOS does not allow reading saved Wi-Fi passwords from the system.
   *
   * @since 8.4.0
   */
  password?: string;

  /**
   * iOS 26.2+: Bluetooth identifier of a paired AccessorySetupKit accessory.
   * Required for Wi-Fi Infrastructure network sharing on iOS unless `accessoryIdentifier` is set.
   *
   * @since 8.4.0
   */
  bluetoothIdentifier?: string;

  /**
   * iOS 26.2+: Accessory UUID from AccessorySetupKit.
   * Alternative lookup key when `bluetoothIdentifier` is unavailable.
   *
   * @since 8.4.0
   */
  accessoryIdentifier?: string;

  /**
   * iOS 26.2+: Request initial Wi-Fi network sharing authorization for the accessory.
   *
   * @since 8.4.0
   * @default false
   */
  requestAuthorization?: boolean;

  /**
   * iOS 26.2+: Prompt the user to share the current Wi-Fi network with the accessory.
   *
   * @since 8.4.0
   * @default true
   */
  askToShare?: boolean;
}

/**
 * Authorization state returned by iOS Wi-Fi Infrastructure sharing
 *
 * @since 8.4.0
 */
export type WifiSharingAuthorizationState = 'authorized' | 'denied' | 'notDetermined' | 'unsupported';

/**
 * Result state returned by iOS Wi-Fi Infrastructure askToShare()
 *
 * @since 8.4.0
 */
export type WifiSharingAskState = 'shared' | 'declined' | 'cancelled' | 'notNeeded' | 'unsupported';

/**
 * Result from shareNetwork()
 *
 * @since 8.4.0
 */
export interface ShareNetworkResult {
  /**
   * Whether the platform sharing flow was started or completed.
   *
   * @since 8.4.0
   */
  started: boolean;

  /**
   * iOS: Authorization state after `requestAuthorization`, when requested.
   *
   * @since 8.4.0
   */
  authorizationState?: WifiSharingAuthorizationState;

  /**
   * iOS: Result of `askToShare` when requested.
   *
   * @since 8.4.0
   */
  askToShareState?: WifiSharingAskState;
}
