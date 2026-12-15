# @capgo/capacitor-wifi

Manage Wi-Fi from your Capacitor app: connect to networks, read the current SSID, IP and signal, and scan nearby networks on Android.

<a href="https://capgo.app/?ref=plugin_wifi"><img src="https://capgo.app/readme-banner.svg?repo=Cap-go/capacitor-wifi" alt="Capgo - Build Capacitor apps with AI, ship updates instantly" /></a>

<div align="center">
  <p><b>Capgo</b>: push fixes to your Capacitor users in minutes, build signed iOS and Android apps without a Mac, and roll back in one click.</p>
  <h2><a href="https://capgo.app/register/?ref=plugin_wifi">➡️ Get started for free</a></h2>
  <p>14-day unlimited free trial. No credit card required</p>
</div>

> 🤖 **Building with an AI coding agent?** Install [Capgo skills](https://capgo.app/skills/?ref=plugin_wifi) so Claude Code, Codex, Cursor, Copilot, or Gemini CLI know how to install and use `@capgo/capacitor-wifi` in your Capacitor app: `npx skills add Cap-go/capgo-skills`. Then ask your agent: *"Add @capgo/capacitor-wifi to my Capacitor app and wire it up."* [Agent setup guides](https://capgo.app/agents/?ref=plugin_wifi) · [Hosted MCP](https://capgo.app/docs/ai/mcp/?ref=plugin_wifi)

<p align="center">
  <img src="https://raw.githubusercontent.com/Cap-go/capacitor-wifi/main/assets/github-social-preview.png" alt="@capgo/capacitor-wifi for Capacitor apps" width="300" />
</p>

## Built and maintained with AI

We build, improve and fix our plugins with heavy use of AI, so issues usually get fixed in under a day and pull requests get feedback the same day. A human still reviews, tests and merges 50+ pull requests daily.

- Most plugin issues get a fix pull request the same day, often within a couple of hours, and are usually resolved in one to two days.
- Every pull request goes through our AI review system, usually within minutes.
- Our AI pre-checks tests, code review, conventions and security, then a human reviews, tests and merges.
- A human, Martin, reviews, tests and merges 50+ pull requests every day.
- In the last 90 days, 95% of plugin issues were resolved.

[Learn more about how we build with AI](https://capgo.app/docs/plugins/ai-engineering/)

## Key features

- **Connect**: `connect()`, `cancelConnect()`, `addNetwork()` and `disconnect()`. On iOS, pass `joinOnce: true` to `connect()` for temporary accessory Wi-Fi that clears when the app exits, sleeps, or remains in the background for more than 15 seconds.
- **Current network**: `getSsid()`, `getIpAddress()` and `getWifiInfo()`.
- **Scanning on Android**: `startScan()`, `getAvailableNetworks()`, `getRssi()` and the `networksScanned` event.
- **Saved networks and sharing**: `isNetworkSaved()` and `shareNetwork()`.
- **Permissions**: `location` and `localNetwork` permission helpers. On Android, scans, SSID, RSSI and `getWifiInfo()` need location permission. Apps targeting API 37+ running on Android 17 (API 37)+ also need `localNetwork` (`ACCESS_LOCAL_NETWORK`) for local LAN traffic after `connect({ autoRouteTraffic: true })`.
- **Platforms**: iOS and Android. iOS uses NetworkExtension hotspot configuration, so some calls are Android only. Not available on web.

## Why Capacitor WiFi?

A free and powerful WiFi management plugin with modern platform support:

- **Network management** - Connect, disconnect, and add WiFi networks programmatically
- **Network scanning** - Discover available WiFi networks (Android only)
- **Network info** - Get SSID, IP address, and signal strength (RSSI)
- **Modern APIs** - Uses NetworkExtension (iOS) and handles Android 10+ restrictions
- **Cross-platform** - Consistent API across iOS and Android

Perfect for IoT apps, network diagnostic tools, and smart home applications.

## Cancel a pending connection with `cancelConnect()`

Wi-Fi joins can hang: a system consent dialog waits for the user, a hotspot never answers, or the person taps the wrong network and wants another one now. `cancelConnect()` (since 9.2.0) gives your app a clean way out. It stops the pending `connect()`, rejects it once with the stable `CONNECTION_CANCELLED` error code, tears down timers, listeners and temporary routing, and clears plugin state so the next `connect()` can start right away, even to the same SSID. If you are already on a network, it stays connected.

- **Retry without waiting**: skip `CONNECTION_IN_PROGRESS` on iOS and start a fresh attempt immediately.
- **Network pickers**: switch from one SSID to another when the user changes their mind.
- **Device onboarding**: let people back out of an IoT or smart home pairing flow with a Cancel button.
- **Screen teardown**: cancel on page leave to stop a pending attempt. If `connect()` already finished, there is nothing left to cancel, so keep a teardown guard (like `screenActive` below) in your result handlers.
- **Safe to call anytime**: it resolves even when nothing is pending, so you never need to track state yourself.

```typescript
import { CapacitorWifi, WifiConnectionErrorCode } from '@capgo/capacitor-wifi';

let screenActive = true;

// Attach both handlers when the attempt starts, so an early failure is never unhandled.
const attempt = CapacitorWifi.connect({ ssid: 'MyNetwork', password: wifiPassword }).then(
  () => {
    if (screenActive) showConnected();
  },
  (error: any) => {
    if (error.code === WifiConnectionErrorCode.CONNECTION_CANCELLED) {
      return; // The user backed out, no error toast needed
    }
    if (screenActive) showConnectionError(error); // Report real failures such as CONNECTION_FAILED
  },
);

// When the user taps Cancel or leaves the screen:
screenActive = false;
await CapacitorWifi.cancelConnect();
await attempt;
```

The OS may keep its own consent dialog open, so `cancelConnect()` guarantees plugin state and promises, not system UI. See the [API reference](#cancelconnect) for details.

## Documentation

The most complete doc is available here: https://capgo.app/docs/plugins/wifi/

## Compatibility

| Plugin version | Capacitor compatibility | Maintained |
| -------------- | ----------------------- | ---------- |
| v9.\*.\* | v9.\*.\* | ✅ |
| v8.\*.\* | v8.\*.\* | On demand |
| v7.\*.\*       | v7.\*.\*                | On demand   |
| v6.\*.\*       | v6.\*.\*                | ❌          |
| v5.\*.\*       | v5.\*.\*                | ❌          |

> **Note:** The major version of this plugin follows the major version of Capacitor. Use the version that matches your Capacitor installation (e.g., plugin v9 for Capacitor 9). Only the latest major version is actively maintained.

## Migrating from v8 to v9

v9 of `@capgo/capacitor-wifi` targets Capacitor 9. Update Capacitor and this plugin together, then sync the native projects:

```bash
npm install @capacitor/core@^9.0.0 @capacitor/cli@^9.0.0 @capacitor/ios@^9.0.0 @capacitor/android@^9.0.0 @capgo/capacitor-wifi@^9.0.0
npx cap sync
```

Capacitor 9 needs Node.js 24+, iOS 16+ (Xcode 27) and Android minSdk 26 / compileSdk 37. Follow the official [Capacitor 9 update guide](https://capacitorjs.com/docs/updating/9-0) for the app side changes.

No plugin API was removed: the JavaScript API of v9 is the same as v8.

## Install

You can use our AI-Assisted Setup to install the plugin. Add the Capgo skills to your AI tool using the following command:

```bash
npx skills add https://github.com/cap-go/capacitor-skills --skill capacitor-plugins
```

Then use the following prompt:

```text
Use the `capacitor-plugins` skill from `cap-go/capacitor-skills` to install the `@capgo/capacitor-wifi` plugin in my project.
```

If you prefer Manual Setup, install the plugin by running the following commands and follow the platform-specific instructions below:

```bash
npm install @capgo/capacitor-wifi
npx cap sync
```

## Requirements

- **iOS**: Requires location permission (`NSLocationWhenInUseUsageDescription` in Info.plist) to access WiFi information. Uses NetworkExtension framework.
- **Android**: Requires location permissions. Network scanning and RSSI available on Android only. Android 10+ uses system dialogs for adding networks. See [Android local network permission](#android-local-network-permission) if your app targets API 37+.

### Android local network permission

Android 17 (API 37) blocks local network traffic (for example a WebView talking to a device AP at `192.168.x.x` after `connect({ autoRouteTraffic: true })`) only for apps that **target API 37+ and run on an Android 17+ device**. See [Android local network permission](https://developer.android.com/privacy-and-security/local-network-permission).

- **App targets API 37+**: declare the permission in your app's `android/app/src/main/AndroidManifest.xml`. The plugin does not declare it for you:

  ```xml
  <uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK" />
  ```

  Then call `requestPermissions({ permissions: ['localNetwork'] })` before connecting, or let `connect({ autoRouteTraffic: true })` prompt for it (NEARBY_DEVICES group). If the user denies it, `connect` rejects with `PERMISSION_DENIED`. If the permission is not declared, `checkPermissions()` reports `localNetwork: 'denied'` and `connect({ autoRouteTraffic: true })` rejects with `PERMISSION_DENIED` and a message naming the missing manifest entry.
- **App targets API 36 or lower**: do not declare or request `ACCESS_LOCAL_NETWORK`. Local network access comes with `INTERNET`, the plugin never prompts, and `localNetwork` is always `granted`.
- **Device below Android 17**: `localNetwork` is always `granted`.

## API

<docgen-index>

* [`addNetwork(...)`](#addnetwork)
* [`connect(...)`](#connect)
* [`cancelConnect()`](#cancelconnect)
* [`disconnect(...)`](#disconnect)
* [`getAvailableNetworks()`](#getavailablenetworks)
* [`getIpAddress()`](#getipaddress)
* [`getRssi()`](#getrssi)
* [`getSsid()`](#getssid)
* [`getWifiInfo()`](#getwifiinfo)
* [`isEnabled()`](#isenabled)
* [`startScan()`](#startscan)
* [`checkPermissions()`](#checkpermissions)
* [`requestPermissions(...)`](#requestpermissions)
* [`addListener('networksScanned', ...)`](#addlistenernetworksscanned-)
* [`removeAllListeners()`](#removealllisteners)
* [`isNetworkSaved(...)`](#isnetworksaved)
* [`shareNetwork(...)`](#sharenetwork)
* [`getPluginVersion()`](#getpluginversion)
* [Interfaces](#interfaces)
* [Type Aliases](#type-aliases)
* [Enums](#enums)

</docgen-index>

<docgen-api>
<!--Update the source file JSDoc comments and rerun docgen to update the docs below-->

WiFi plugin for managing device WiFi connectivity

### addNetwork(...)

```typescript
addNetwork(options: AddNetworkOptions) => Promise<void>
```

Show a system dialog to add a Wi-Fi network to the device.
On Android SDK 30+, this opens the system Wi-Fi settings with the network pre-filled.
On iOS, this connects to the network directly.

| Param         | Type                                                            | Description                                            |
| ------------- | --------------------------------------------------------------- | ------------------------------------------------------ |
| **`options`** | <code><a href="#addnetworkoptions">AddNetworkOptions</a></code> | - <a href="#network">Network</a> configuration options |

**Since:** 7.0.0

--------------------


### connect(...)

```typescript
connect(options: ConnectOptions) => Promise<void>
```

Connect to a Wi-Fi network.
On Android, this creates a temporary connection that doesn't route traffic through the network by default.
Set autoRouteTraffic to true to bind app traffic to the connected network (useful for local/device-hosted APs).
When the app targets API 37+ and runs on an Android 17 (API 37)+ device, `autoRouteTraffic: true` also needs the
`localNetwork` runtime permission (`ACCESS_LOCAL_NETWORK`, NEARBY_DEVICES group), which the app must declare in its
own AndroidManifest.xml. The plugin prompts for it on connect and rejects with `PERMISSION_DENIED` if it is denied
or not declared. Apps targeting API 36 or lower are never prompted (local network access comes with INTERNET).
For a persistent connection on Android, use addNetwork() instead.
On iOS, this creates a persistent connection by default.
Set `joinOnce` to `true` on iOS for a temporary connection that is removed when the app quits, sleeps, or stays in the background for more than 15 seconds.

Resolves only after the device is confirmed associated with the requested SSID.
On failure, rejects with a Capacitor error that includes a stable `code`
from {@link WifiConnectionErrorCode}. Prefer `error.code` over parsing `error.message`.
Specific codes are returned only when the native OS provides that reason;
otherwise the plugin returns `CONNECTION_FAILED`.

| Param         | Type                                                      | Description          |
| ------------- | --------------------------------------------------------- | -------------------- |
| **`options`** | <code><a href="#connectoptions">ConnectOptions</a></code> | - Connection options |

**Since:** 7.0.0

--------------------


### cancelConnect()

```typescript
cancelConnect() => Promise<void>
```

Cancel a pending {@link connect} call without disconnecting an established network.

If a connection attempt is still in progress, the pending `connect()` rejects once with
{@link WifiConnectionErrorCode.CONNECTION_CANCELLED}. Timers, SSID verification, network
requests, listeners, and temporary routing owned by that attempt are torn down. Pending plugin
state is cleared before this method resolves so another `connect()` (including to the same
SSID) can start immediately.

If no attempt is pending or it already completed, this resolves without changing the current
Wi-Fi association. Repeated calls are safe.

The OS may keep a system consent dialog open or finish work already started; this API only
guarantees plugin state and promises.

**Since:** 9.2.0

--------------------


### disconnect(...)

```typescript
disconnect(options?: DisconnectOptions | undefined) => Promise<void>
```

Disconnect from the current Wi-Fi network.
On iOS, only disconnects from networks that were added via this plugin.

| Param         | Type                                                            | Description                   |
| ------------- | --------------------------------------------------------------- | ----------------------------- |
| **`options`** | <code><a href="#disconnectoptions">DisconnectOptions</a></code> | - Optional disconnect options |

**Since:** 7.0.0

--------------------


### getAvailableNetworks()

```typescript
getAvailableNetworks() => Promise<GetAvailableNetworksResult>
```

Get a list of available Wi-Fi networks from the last scan.
Only available on Android.

**Returns:** <code>Promise&lt;<a href="#getavailablenetworksresult">GetAvailableNetworksResult</a>&gt;</code>

**Since:** 7.0.0

--------------------


### getIpAddress()

```typescript
getIpAddress() => Promise<GetIpAddressResult>
```

Get the device's current IP address.
Available on both Android and iOS.

**Returns:** <code>Promise&lt;<a href="#getipaddressresult">GetIpAddressResult</a>&gt;</code>

**Since:** 7.0.0

--------------------


### getRssi()

```typescript
getRssi() => Promise<GetRssiResult>
```

Get the received signal strength indicator (RSSI) of the current network in dBm.
Only available on Android.

**Returns:** <code>Promise&lt;<a href="#getrssiresult">GetRssiResult</a>&gt;</code>

**Since:** 7.0.0

--------------------


### getSsid()

```typescript
getSsid() => Promise<GetSsidResult>
```

Get the service set identifier (SSID) of the current network.
Available on both Android and iOS.

**Returns:** <code>Promise&lt;<a href="#getssidresult">GetSsidResult</a>&gt;</code>

**Since:** 7.0.0

--------------------


### getWifiInfo()

```typescript
getWifiInfo() => Promise<WifiInfo>
```

Get comprehensive information about the currently connected WiFi network.
This method provides detailed network information including SSID, BSSID, IP address,
frequency, link speed, and signal strength in a single call.
On iOS, some fields may not be available and will be undefined.

**Returns:** <code>Promise&lt;<a href="#wifiinfo">WifiInfo</a>&gt;</code>

**Since:** 7.0.0

--------------------


### isEnabled()

```typescript
isEnabled() => Promise<IsEnabledResult>
```

Check if Wi-Fi is enabled on the device.
Only available on Android.

**Returns:** <code>Promise&lt;<a href="#isenabledresult">IsEnabledResult</a>&gt;</code>

**Since:** 7.0.0

--------------------


### startScan()

```typescript
startScan() => Promise<void>
```

Start scanning for Wi-Fi networks.
Only available on Android.
Results are delivered via the 'networksScanned' event listener.
Note: May fail due to system throttling or hardware issues.

**Since:** 7.0.0

--------------------


### checkPermissions()

```typescript
checkPermissions() => Promise<PermissionStatus>
```

Check permission status for Wi-Fi related runtime permissions.
Location permission is required for Wi-Fi operations on both platforms.
On Android, `localNetwork` reflects `ACCESS_LOCAL_NETWORK` only when the app targets API 37+ and runs on an
Android 17 (API 37)+ device. It is `granted` otherwise (local network access comes with INTERNET), and `denied`
when the app targets API 37+ but does not declare `ACCESS_LOCAL_NETWORK` in its manifest.
On iOS, `localNetwork` is always `granted` (not applicable). On web, permission methods are not implemented.

**Returns:** <code>Promise&lt;<a href="#permissionstatus">PermissionStatus</a>&gt;</code>

**Since:** 7.0.0

--------------------


### requestPermissions(...)

```typescript
requestPermissions(options?: RequestPermissionsOptions | undefined) => Promise<PermissionStatus>
```

Request Wi-Fi related runtime permissions from the user.
Location permission is required for Wi-Fi operations on both platforms.
Request `localNetwork` before `connect({ autoRouteTraffic: true })` to local APs. Android only prompts for it when
the app targets API 37+, runs on an Android 17 (API 37)+ device, and declares `ACCESS_LOCAL_NETWORK`; otherwise
the current `localNetwork` state is returned without a prompt. On iOS, requesting only `localNetwork` does not
trigger the location prompt.
Default selection: with no `options` or an empty `permissions` list, every alias is requested. On Android that
includes `localNetwork` when the app targets API 37+, runs on Android 17 (API 37)+ and declares
`ACCESS_LOCAL_NETWORK`, so the user may see both prompts. Pass `permissions: ['location']` to request location only.

| Param         | Type                                                                            | Description                           |
| ------------- | ------------------------------------------------------------------------------- | ------------------------------------- |
| **`options`** | <code><a href="#requestpermissionsoptions">RequestPermissionsOptions</a></code> | - Optional permission request options |

**Returns:** <code>Promise&lt;<a href="#permissionstatus">PermissionStatus</a>&gt;</code>

**Since:** 7.0.0

--------------------


### addListener('networksScanned', ...)

```typescript
addListener(eventName: 'networksScanned', listenerFunc: () => void) => Promise<PluginListenerHandle>
```

Add a listener for the 'networksScanned' event.
Only available on Android.
This event is fired when Wi-Fi scan results are available.

| Param              | Type                           | Description                          |
| ------------------ | ------------------------------ | ------------------------------------ |
| **`eventName`**    | <code>'networksScanned'</code> | - The event name ('networksScanned') |
| **`listenerFunc`** | <code>() =&gt; void</code>     | - The callback function to execute   |

**Returns:** <code>Promise&lt;<a href="#pluginlistenerhandle">PluginListenerHandle</a>&gt;</code>

**Since:** 7.0.0

--------------------


### removeAllListeners()

```typescript
removeAllListeners() => Promise<void>
```

Remove all listeners for this plugin.

**Since:** 7.0.0

--------------------


### isNetworkSaved(...)

```typescript
isNetworkSaved(options: IsNetworkSavedOptions) => Promise<IsNetworkSavedResult>
```

Check whether a network with the given SSID has already been saved/configured by this app.
On Android SDK 30+, this checks the app's Wi-Fi network suggestions.
On older Android (including SDK 29), this checks the system's configured networks list.
On iOS, this checks the hotspot configurations managed by this app.
Use this to decide whether to call addNetwork() (first time) or connect() (already saved).

| Param         | Type                                                                    | Description                            |
| ------------- | ----------------------------------------------------------------------- | -------------------------------------- |
| **`options`** | <code><a href="#isnetworksavedoptions">IsNetworkSavedOptions</a></code> | - Options containing the SSID to check |

**Returns:** <code>Promise&lt;<a href="#isnetworksavedresult">IsNetworkSavedResult</a>&gt;</code>

**Since:** 8.2.0

--------------------


### shareNetwork(...)

```typescript
shareNetwork(options?: ShareNetworkOptions | undefined) => Promise<ShareNetworkResult>
```

Share Wi-Fi network credentials using platform-native sharing flows.

On Android 10+, this uses Wi-Fi Easy Connect (DPP). When `dppUri` is provided, the system
provisions credentials to the target device. Otherwise, it opens the system UI to share the
current or specified network (optionally via QR code when `ssid` and `password` are provided).

On iOS 26.2+, this uses the Wi-Fi Infrastructure framework with a paired AccessorySetupKit
accessory. The host app must pair the accessory first and pass its `bluetoothIdentifier` or
`accessoryIdentifier`. The app also needs the `com.apple.developer.wifi-infrastructure` entitlement.

| Param         | Type                                                                | Description       |
| ------------- | ------------------------------------------------------------------- | ----------------- |
| **`options`** | <code><a href="#sharenetworkoptions">ShareNetworkOptions</a></code> | - Sharing options |

**Returns:** <code>Promise&lt;<a href="#sharenetworkresult">ShareNetworkResult</a>&gt;</code>

**Since:** 8.4.0

--------------------


### getPluginVersion()

```typescript
getPluginVersion() => Promise<{ version: string; }>
```

Get the native plugin version.

**Returns:** <code>Promise&lt;{ version: string; }&gt;</code>

**Since:** 7.0.0

--------------------


### Interfaces


#### AddNetworkOptions

Options for adding a network

| Prop               | Type                                                                | Description                                               | Default                                   | Since |
| ------------------ | ------------------------------------------------------------------- | --------------------------------------------------------- | ----------------------------------------- | ----- |
| **`ssid`**         | <code>string</code>                                                 | The SSID of the network to add                            |                                           | 7.0.0 |
| **`password`**     | <code>string</code>                                                 | The password for the network (optional for open networks) |                                           | 7.0.0 |
| **`isHiddenSsid`** | <code>boolean</code>                                                | Whether the network is hidden (Android only)              | <code>false</code>                        | 7.0.0 |
| **`securityType`** | <code><a href="#networksecuritytype">NetworkSecurityType</a></code> | The security type of the network (Android only)           | <code>NetworkSecurityType.WPA2_PSK</code> | 7.0.0 |


#### ConnectOptions

Options for connecting to a network

| Prop                   | Type                 | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                              | Default            | Since |
| ---------------------- | -------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------ | ----- |
| **`ssid`**             | <code>string</code>  | The SSID of the network to connect to                                                                                                                                                                                                                                                                                                                                                                                                                                                    |                    | 7.0.0 |
| **`password`**         | <code>string</code>  | The password for the network (optional for open networks)                                                                                                                                                                                                                                                                                                                                                                                                                                |                    | 7.0.0 |
| **`isHiddenSsid`**     | <code>boolean</code> | Whether the network is hidden (Android only)                                                                                                                                                                                                                                                                                                                                                                                                                                             | <code>false</code> | 7.0.0 |
| **`autoRouteTraffic`** | <code>boolean</code> | Whether to automatically route app traffic through the connected Wi-Fi network (Android only) When enabled, it binds the app process to the connected network using ConnectivityManager.bindProcessToNetwork() This is useful for connecting to local/device-hosted APs (e.g., ESP32, IoT devices) that don't have internet access. When the app targets API 37+ and runs on an Android 17 (API 37)+ device, also requires the `localNetwork` permission for LAN HTTP/WebSocket traffic. | <code>false</code> | 7.0.0 |
| **`timeoutMs`**        | <code>number</code>  | Maximum time in milliseconds to wait for confirmation that the device is associated with the requested SSID before rejecting with `CONNECTION_TIMEOUT`. Must be a positive number when provided.                                                                                                                                                                                                                                                                                         | <code>30000</code> | 8.5.0 |
| **`joinOnce`**         | <code>boolean</code> | Whether the iOS hotspot configuration should be removed after the app quits, the device sleeps, or the app stays in the background for more than 15 seconds (iOS only). Maps to `NEHotspotConfiguration.joinOnce`.                                                                                                                                                                                                                                                                       | <code>false</code> | 8.6.0 |


#### DisconnectOptions

Options for disconnecting from a network

| Prop       | Type                | Description                                           | Since |
| ---------- | ------------------- | ----------------------------------------------------- | ----- |
| **`ssid`** | <code>string</code> | The SSID of the network to disconnect from (optional) | 7.0.0 |


#### GetAvailableNetworksResult

Result from getAvailableNetworks()

| Prop           | Type                   | Description                | Since |
| -------------- | ---------------------- | -------------------------- | ----- |
| **`networks`** | <code>Network[]</code> | List of available networks | 7.0.0 |


#### Network

Represents a Wi-Fi network

| Prop                | Type                               | Description                                                         | Since |
| ------------------- | ---------------------------------- | ------------------------------------------------------------------- | ----- |
| **`ssid`**          | <code>string</code>                | The SSID of the network                                             | 7.0.0 |
| **`rssi`**          | <code>number</code>                | The signal strength in dBm                                          | 7.0.0 |
| **`securityTypes`** | <code>NetworkSecurityType[]</code> | The security types supported by this network (Android SDK 33+ only) | 7.0.0 |


#### GetIpAddressResult

Result from getIpAddress()

| Prop            | Type                | Description             | Since |
| --------------- | ------------------- | ----------------------- | ----- |
| **`ipAddress`** | <code>string</code> | The device's IP address | 7.0.0 |


#### GetRssiResult

Result from getRssi()

| Prop       | Type                | Description                | Since |
| ---------- | ------------------- | -------------------------- | ----- |
| **`rssi`** | <code>number</code> | The signal strength in dBm | 7.0.0 |


#### GetSsidResult

Result from getSsid()

| Prop       | Type                | Description                     | Since |
| ---------- | ------------------- | ------------------------------- | ----- |
| **`ssid`** | <code>string</code> | The SSID of the current network | 7.0.0 |


#### WifiInfo

Comprehensive WiFi information

| Prop                 | Type                | Description                                                                         | Since |
| -------------------- | ------------------- | ----------------------------------------------------------------------------------- | ----- |
| **`ssid`**           | <code>string</code> | The SSID (network name) of the current network                                      | 7.0.0 |
| **`bssid`**          | <code>string</code> | The BSSID (MAC address) of the access point. Not available on iOS.                  | 7.0.0 |
| **`ip`**             | <code>string</code> | The device's IP address on the network                                              | 7.0.0 |
| **`frequency`**      | <code>number</code> | The network frequency in MHz. Not available on iOS.                                 | 7.0.0 |
| **`linkSpeed`**      | <code>number</code> | The connection speed in Mbps. Not available on iOS.                                 | 7.0.0 |
| **`signalStrength`** | <code>number</code> | The signal strength (0-100). Calculated from RSSI on Android. Not available on iOS. | 7.0.0 |


#### IsEnabledResult

Result from isEnabled()

| Prop          | Type                 | Description              | Since |
| ------------- | -------------------- | ------------------------ | ----- |
| **`enabled`** | <code>boolean</code> | Whether Wi-Fi is enabled | 7.0.0 |


#### PermissionStatus

Permission status

| Prop               | Type                                                                                   | Description                                                                                                                                                                                                                                                                                                                                               | Since |
| ------------------ | -------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----- |
| **`location`**     | <code><a href="#permissionstate">PermissionState</a></code>                            | Location permission state                                                                                                                                                                                                                                                                                                                                 | 7.0.0 |
| **`localNetwork`** | <code><a href="#permissionstate">PermissionState</a> \| 'prompt-with-rationale'</code> | Local network permission state (Android `ACCESS_LOCAL_NETWORK`). Runtime state only when the app targets API 37+ and runs on an Android 17 (API 37)+ device; `denied` in that case if the app manifest does not declare `ACCESS_LOCAL_NETWORK`. Always `granted` for apps targeting API 36 or lower, on devices below API 37, and on iOS. Omitted on web. | 9.1.0 |


#### RequestPermissionsOptions

Options for requesting permissions

| Prop              | Type                                          | Description                                                                                                                                  | Since |
| ----------------- | --------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- | ----- |
| **`permissions`** | <code>('location' \| 'localNetwork')[]</code> | Permissions to request. Omitted or empty requests every alias (`location`, plus `localNetwork` on Android when it is enforced and declared). | 7.0.0 |


#### PluginListenerHandle

| Prop         | Type                                      |
| ------------ | ----------------------------------------- |
| **`remove`** | <code>() =&gt; Promise&lt;void&gt;</code> |


#### IsNetworkSavedResult

Result from isNetworkSaved()

| Prop          | Type                 | Description                                                       | Since |
| ------------- | -------------------- | ----------------------------------------------------------------- | ----- |
| **`isSaved`** | <code>boolean</code> | Whether the network has already been saved/configured by this app | 8.2.0 |


#### IsNetworkSavedOptions

Options for checking whether a network is saved

| Prop       | Type                | Description                      | Since |
| ---------- | ------------------- | -------------------------------- | ----- |
| **`ssid`** | <code>string</code> | The SSID of the network to check | 8.2.0 |


#### ShareNetworkResult

Result from shareNetwork()

| Prop                     | Type                                                                                    | Description                                                            | Since |
| ------------------------ | --------------------------------------------------------------------------------------- | ---------------------------------------------------------------------- | ----- |
| **`started`**            | <code>boolean</code>                                                                    | Whether the platform sharing flow was started or completed.            | 8.4.0 |
| **`authorizationState`** | <code><a href="#wifisharingauthorizationstate">WifiSharingAuthorizationState</a></code> | iOS: Authorization state after `requestAuthorization`, when requested. | 8.4.0 |
| **`askToShareState`**    | <code><a href="#wifisharingaskstate">WifiSharingAskState</a></code>                     | iOS: Result of `askToShare` when requested.                            | 8.4.0 |


#### ShareNetworkOptions

Options for sharing Wi-Fi network credentials

| Prop                       | Type                 | Description                                                                                                                                                                                                   | Default            | Since |
| -------------------------- | -------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------ | ----- |
| **`dppUri`**               | <code>string</code>  | Android: Wi-Fi Easy Connect (DPP) URI from the target device. When provided, launches the system UI to provision Wi-Fi credentials to that device.                                                            |                    | 8.4.0 |
| **`ssid`**                 | <code>string</code>  | <a href="#network">Network</a> SSID to share via QR code on Android. When omitted, the system uses the currently connected network when possible.                                                             |                    | 8.4.0 |
| **`password`**             | <code>string</code>  | <a href="#network">Network</a> password for QR code sharing on Android. Required when sharing a specific WPA/WPA2/WPA3 network via QR code. iOS does not allow reading saved Wi-Fi passwords from the system. |                    | 8.4.0 |
| **`bluetoothIdentifier`**  | <code>string</code>  | iOS 26.2+: Bluetooth identifier of a paired AccessorySetupKit accessory. Required for Wi-Fi Infrastructure network sharing on iOS unless `accessoryIdentifier` is set.                                        |                    | 8.4.0 |
| **`accessoryIdentifier`**  | <code>string</code>  | iOS 26.2+: Accessory UUID from AccessorySetupKit. Alternative lookup key when `bluetoothIdentifier` is unavailable.                                                                                           |                    | 8.4.0 |
| **`requestAuthorization`** | <code>boolean</code> | iOS 26.2+: Request initial Wi-Fi network sharing authorization for the accessory.                                                                                                                             | <code>false</code> | 8.4.0 |
| **`askToShare`**           | <code>boolean</code> | iOS 26.2+: Prompt the user to share the current Wi-Fi network with the accessory.                                                                                                                             | <code>true</code>  | 8.4.0 |


### Type Aliases


#### PermissionState

<code>'prompt' | 'prompt-with-rationale' | 'granted' | 'denied'</code>


#### WifiSharingAuthorizationState

Authorization state returned by iOS Wi-Fi Infrastructure sharing

<code>'authorized' | 'denied' | 'notDetermined' | 'unsupported'</code>


#### WifiSharingAskState

Result state returned by iOS Wi-Fi Infrastructure askToShare()

<code>'shared' | 'declined' | 'cancelled' | 'notNeeded' | 'unsupported'</code>


### Enums


#### NetworkSecurityType

| Members                       | Value           | Description                    | Since |
| ----------------------------- | --------------- | ------------------------------ | ----- |
| **`OPEN`**                    | <code>0</code>  | Open network with no security  | 7.0.0 |
| **`WEP`**                     | <code>1</code>  | WEP security                   | 7.0.0 |
| **`WPA2_PSK`**                | <code>2</code>  | WPA/WPA2 Personal (PSK)        | 7.0.0 |
| **`EAP`**                     | <code>3</code>  | WPA/WPA2/WPA3 Enterprise (EAP) | 7.0.0 |
| **`SAE`**                     | <code>4</code>  | WPA3 Personal (SAE)            | 7.0.0 |
| **`WPA3_ENTERPRISE`**         | <code>5</code>  | WPA3 Enterprise                | 7.0.0 |
| **`WPA3_ENTERPRISE_192_BIT`** | <code>6</code>  | WPA3 Enterprise 192-bit mode   | 7.0.0 |
| **`PASSPOINT`**               | <code>7</code>  | Passpoint network              | 7.0.0 |
| **`OWE`**                     | <code>8</code>  | Enhanced Open (OWE)            | 7.0.0 |
| **`WAPI_PSK`**                | <code>9</code>  | WAPI PSK                       | 7.0.0 |
| **`WAPI_CERT`**               | <code>10</code> | WAPI Certificate               | 7.0.0 |

</docgen-api>
