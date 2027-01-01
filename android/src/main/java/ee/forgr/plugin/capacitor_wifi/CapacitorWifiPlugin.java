package ee.forgr.plugin.capacitor_wifi;

import static android.app.Activity.RESULT_OK;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.NetworkSpecifier;
import android.net.TransportInfo;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.net.wifi.WifiNetworkSuggestion;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.activity.result.ActivityResult;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONException;

@CapacitorPlugin(
    name = "CapacitorWifi",
    permissions = {
        @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
        @Permission(alias = LocalNetworkPermissionPolicy.ALIAS, strings = { LocalNetworkPermissionPolicy.PERMISSION })
    }
)
public class CapacitorWifiPlugin extends Plugin {

    private static final String LOCAL_NETWORK_DENIED_MESSAGE =
        "Local network permission is required for autoRouteTraffic when the app targets API 37+ on Android 17+.";
    private static final String LOCAL_NETWORK_UNDECLARED_MESSAGE =
        "android.permission.ACCESS_LOCAL_NETWORK is not declared in the app AndroidManifest.xml. " +
        "Apps targeting API 37+ must declare it to use autoRouteTraffic on Android 17+.";

    private static final String PERMISSION_RESULT_CALLBACK = "permissionResultCallback";

    private final String pluginVersion = "9.1.0";

    private WifiManager wifiManager;
    private ConnectivityManager connectivityManager;
    private BroadcastReceiver scanResultsReceiver;
    private ConnectivityManager.NetworkCallback networkCallback;

    @Nullable
    private ConnectivityManager.NetworkCallback legacyProcessBindLossCallback;

    private final PluginProcessNetworkBinding processNetworkBinding = new PluginProcessNetworkBinding();
    private static final String ACTION_WIFI_DPP_CONFIGURATOR_QR_CODE_GENERATOR = "android.settings.WIFI_DPP_CONFIGURATOR_QR_CODE_GENERATOR";
    private static final String EXTRA_WIFI_SECURITY = "wifi_security";
    private static final String EXTRA_WIFI_SSID = "wifi_ssid";
    private static final String EXTRA_WIFI_PRE_SHARED_KEY = "wifi_psk";
    private static final int WIFI_SECURITY_WPA_PSK = 2;
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 30000;
    private static final long SSID_VERIFY_POLL_MS = 500;

    private final Object connectLock = new Object();
    private final ConnectAttemptGeneration connectAttemptGeneration = new ConnectAttemptGeneration();
    private final Handler connectHandler = new Handler(Looper.getMainLooper());
    private PluginCall activeConnectCall;
    private AtomicBoolean connectCompleted;
    private Runnable connectTimeoutRunnable;
    private Runnable ssidVerifyRunnable;
    private WifiManager.LocalOnlyConnectionFailureListener localOnlyFailureListener;
    private String pendingConnectSsid;
    private Boolean pendingAutoRouteTraffic;

    private final Object ssidCaptureLock = new Object();
    private final Object modernConnectNetworkLock = new Object();
    private final Object legacyBoundNetworkLossCallbackLock = new Object();
    private int networkCallbackCapturedSsidGeneration = -1;

    @Nullable
    private String networkCallbackCapturedSsid;

    private boolean modernConnectNetworkLive;

    @Nullable
    private Network modernConnectNetwork;

    private final AtomicInteger localNetworkPermissionEpoch = new AtomicInteger(0);
    // Epoch captured by each pending localNetwork permission request, keyed by the connect call id.
    private final Map<String, Integer> localNetworkPermissionEpochByCallId = new HashMap<>();

    // Capacitor keeps one FIFO of saved permission calls per plugin, and Android can deliver a later launch's
    // already-granted result before an earlier one. Launch one permission request at a time so the result that
    // arrives always belongs to the FIFO head (for example connect() waiting for localNetwork must not be mixed
    // up with a concurrent requestPermissions({ permissions: ['location'] })).
    private final PermissionLaunchQueue permissionLaunchQueue = new PermissionLaunchQueue();

    @Nullable
    private volatile String inFlightPermissionCallback;

    @Override
    public void load() {
        wifiManager = (WifiManager) getContext().getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        connectivityManager = (ConnectivityManager) getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    @Override
    public Map<String, PermissionState> getPermissionStates() {
        Map<String, PermissionState> states = new HashMap<>(super.getPermissionStates());
        PermissionState override = LocalNetworkPermissionPolicy.stateOverride(
            requiresLocalNetworkPermissionForAutoRoute(),
            isLocalNetworkPermissionDeclared()
        );
        if (override != null) {
            states.put(LocalNetworkPermissionPolicy.ALIAS, override);
        }
        return states;
    }

    @PluginMethod
    @Override
    public void requestPermissions(PluginCall call) {
        if (requiresLocalNetworkPermissionForAutoRoute() && isLocalNetworkPermissionDeclared()) {
            super.requestPermissions(call);
            return;
        }
        // localNetwork must not be requested here (app targets API 36 or lower, device below API 37,
        // or the permission is not declared). Drop it and let Capacitor handle the rest; checkPermissions
        // then reports the localNetwork state from getPermissionStates().
        List<String> requested = null;
        JSArray providedPerms = call.getArray("permissions");
        if (providedPerms != null) {
            try {
                requested = providedPerms.toList();
            } catch (JSONException ignored) {
                requested = null;
            }
        }
        List<String> remaining = LocalNetworkPermissionPolicy.withoutLocalNetwork(requested);
        if (remaining.isEmpty()) {
            checkPermissions(call);
            return;
        }
        call.getData().put("permissions", new JSArray(remaining));
        super.requestPermissions(call);
    }

    @Override
    protected void requestPermissionForAliases(@NonNull String[] aliases, @NonNull PluginCall call, @NonNull String callbackName) {
        if (aliases.length == 0) {
            super.requestPermissionForAliases(aliases, call, callbackName);
            return;
        }
        // Capacitor's validatePermissions() rejects a result for permissions missing from the merged manifest and
        // then never calls permissionResultCallback(), so such a request would hold the queue slot forever and block
        // every later permission request. Reject it here, with Capacitor's message, before it takes the slot.
        ManifestPermissionGate.enqueueIfDeclared(
            permissionLaunchQueue,
            permissionStringsForAliases(aliases),
            getManifestPermissions(),
            call::reject,
            () -> {
                inFlightPermissionCallback = callbackName;
                try {
                    super.requestPermissionForAliases(aliases, call, PERMISSION_RESULT_CALLBACK);
                } catch (RuntimeException e) {
                    inFlightPermissionCallback = null;
                    throw e;
                }
            }
        );
    }

    private String[] permissionStringsForAliases(@NonNull String[] aliases) {
        List<String> aliasList = Arrays.asList(aliases);
        Set<String> permissions = new LinkedHashSet<>();
        CapacitorPlugin annotation = CapacitorWifiPlugin.class.getAnnotation(CapacitorPlugin.class);
        if (annotation != null) {
            for (Permission permission : annotation.permissions()) {
                if (aliasList.contains(permission.alias())) {
                    permissions.addAll(Arrays.asList(permission.strings()));
                }
            }
        }
        return permissions.toArray(new String[0]);
    }

    @Nullable
    private String[] getManifestPermissions() {
        try {
            PackageManager packageManager = getContext().getPackageManager();
            String packageName = getContext().getPackageName();
            PackageInfo info;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                info = packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS));
            } else {
                info = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS);
            }
            return info.requestedPermissions;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * Single permission result entry point. Every permission launch of this plugin goes through it, one at a
     * time, and the result is handed to the callback that asked for it.
     */
    @PermissionCallback
    private void permissionResultCallback(@Nullable PluginCall call) {
        String callbackName = inFlightPermissionCallback;
        inFlightPermissionCallback = null;
        try {
            // call is null when the saved call was released while the dialog was open (for example disconnect()
            // settled a connect that was waiting for localNetwork): there is nobody to resume.
            if (call != null && callbackName != null) {
                dispatchPermissionResult(callbackName, call);
            }
        } finally {
            permissionLaunchQueue.complete();
        }
    }

    private void dispatchPermissionResult(String callbackName, PluginCall call) {
        switch (callbackName) {
            case "addNetworkCallback":
                addNetworkCallback(call);
                break;
            case "connectCallback":
                connectCallback(call);
                break;
            case "connectModernAfterLocalNetworkCallback":
                connectModernAfterLocalNetworkCallback(call);
                break;
            case "getAvailableNetworksCallback":
                getAvailableNetworksCallback(call);
                break;
            case "getRssiCallback":
                getRssiCallback(call);
                break;
            case "getSsidCallback":
                getSsidCallback(call);
                break;
            case "getWifiInfoCallback":
                getWifiInfoCallback(call);
                break;
            case "startScanCallback":
                startScanCallback(call);
                break;
            case "checkPermissions":
                checkPermissions(call);
                break;
            default:
                call.reject("Unknown permission callback: " + callbackName);
                break;
        }
    }

    private boolean requiresLocalNetworkPermissionForAutoRoute() {
        return LocalNetworkPermissionPolicy.isEnforced(Build.VERSION.SDK_INT, getContext().getApplicationInfo().targetSdkVersion);
    }

    @SuppressWarnings("deprecation")
    private boolean isLocalNetworkPermissionDeclared() {
        return LocalNetworkPermissionPolicy.isDeclared(getManifestPermissions());
    }

    @PluginMethod
    public void addNetwork(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            addNetworkModern(call);
        } else {
            addNetworkLegacy(call);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void addNetworkModern(PluginCall call) {
        String ssid = call.getString("ssid");
        if (ssid == null || ssid.isEmpty()) {
            call.reject("SSID is required");
            return;
        }

        String password = call.getString("password");
        Boolean isHiddenSsid = call.getBoolean("isHiddenSsid", false);
        Integer securityType = call.getInt("securityType", 2); // Default to WPA2_PSK

        try {
            // Open system settings to add network
            Intent intent = new Intent(Settings.ACTION_WIFI_ADD_NETWORKS);
            WifiNetworkSuggestion.Builder suggestionBuilder = new WifiNetworkSuggestion.Builder().setSsid(ssid);

            if (isHiddenSsid != null && isHiddenSsid) {
                suggestionBuilder.setIsHiddenSsid(true);
            }

            if (password != null && !password.isEmpty()) {
                // Determine security type based on parameter
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    switch (securityType) {
                        case 1: // WEP
                            suggestionBuilder.setWpa2Passphrase(password); // WEP not supported, fallback to WPA2
                            break;
                        case 2: // WPA2_PSK
                            suggestionBuilder.setWpa2Passphrase(password);
                            break;
                        case 3: // EAP
                            // Enterprise networks require more configuration
                            suggestionBuilder.setWpa2Passphrase(password);
                            break;
                        case 4: // SAE (WPA3)
                            suggestionBuilder.setWpa3Passphrase(password);
                            break;
                        default:
                            suggestionBuilder.setWpa2Passphrase(password);
                            break;
                    }
                } else {
                    suggestionBuilder.setWpa2Passphrase(password);
                }
            }

            ArrayList<WifiNetworkSuggestion> suggestionsList = new ArrayList<>();
            suggestionsList.add(suggestionBuilder.build());

            intent.putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, suggestionsList);
            startActivityForResult(call, intent, "handleAddNetworkModernResult");
        } catch (Exception e) {
            call.reject("Failed to add network: " + e.getMessage(), e);
        }
    }

    @ActivityCallback
    private void handleAddNetworkModernResult(@Nullable PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }

        if (result.getResultCode() != RESULT_OK) {
            call.reject("Adding network was canceled");
            return;
        }

        Intent data = result.getData();
        if (data == null || !data.hasExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST)) {
            call.reject("Failed to add network");
            return;
        }

        ArrayList<Integer> codes = data.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);
        Integer firstCode = codes != null && !codes.isEmpty() ? codes.get(0) : null;

        if (firstCode == null) {
            call.reject("Failed to add network");
            return;
        }

        switch (firstCode) {
            case Settings.ADD_WIFI_RESULT_SUCCESS:
            case Settings.ADD_WIFI_RESULT_ALREADY_EXISTS:
                call.resolve();
                return;
            case Settings.ADD_WIFI_RESULT_ADD_OR_UPDATE_FAILED:
                call.reject("Failed to add network");
                return;
            default:
                call.reject("Failed to add network");
        }
    }

    private void addNetworkLegacy(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "addNetworkCallback");
            return;
        }

        String ssid = call.getString("ssid");
        if (ssid == null || ssid.isEmpty()) {
            call.reject("SSID is required");
            return;
        }

        String password = call.getString("password");
        Boolean isHiddenSsid = call.getBoolean("isHiddenSsid", false);
        Integer securityType = call.getInt("securityType", 2);

        try {
            WifiConfiguration wifiConfig = new WifiConfiguration();
            wifiConfig.SSID = "\"" + ssid + "\"";

            if (isHiddenSsid != null && isHiddenSsid) {
                wifiConfig.hiddenSSID = true;
            }

            if (password != null && !password.isEmpty()) {
                if (securityType == 1) {
                    // WEP
                    wifiConfig.wepKeys[0] = "\"" + password + "\"";
                    wifiConfig.wepTxKeyIndex = 0;
                    wifiConfig.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                    wifiConfig.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.WEP40);
                } else {
                    // WPA/WPA2
                    wifiConfig.preSharedKey = "\"" + password + "\"";
                }
            } else {
                // Open network
                wifiConfig.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            }

            int netId = wifiManager.addNetwork(wifiConfig);
            if (netId == -1) {
                call.reject("Failed to add network");
                return;
            }

            boolean enableResult = wifiManager.enableNetwork(netId, true);
            if (!enableResult) {
                call.reject("Failed to enable network");
                return;
            }

            call.resolve();
        } catch (Exception e) {
            call.reject("Failed to add network: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void connect(PluginCall call) {
        synchronized (connectLock) {
            if (activeConnectCall != null) {
                rejectConnect(
                    call,
                    "CONNECTION_IN_PROGRESS",
                    "Another Wi-Fi connection attempt is already in progress.",
                    "request",
                    null,
                    null
                );
                return;
            }
        }
        ConnectValidationFailure validationFailure = validateConnectInputs(call, Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q);
        if (validationFailure != null) {
            rejectConnect(call, validationFailure.code, validationFailure.message, validationFailure.stage, null, null);
            return;
        }
        // Retire stale monitoring (and release any owned bind) before any async permission work.
        invalidateStaleConnectMonitoring();
        synchronized (connectLock) {
            activeConnectCall = call;
            connectCompleted = new AtomicBoolean(false);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            connectModern(call);
        } else {
            connectLegacy(call);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void connectModern(PluginCall call) {
        ConnectValidationFailure validationFailure = validateConnectInputs(call, true);
        if (validationFailure != null) {
            rejectConnectAndClear(call, validationFailure.code, validationFailure.message, validationFailure.stage);
            return;
        }

        String ssid = call.getString("ssid");
        String password = call.getString("password");
        Integer timeoutMs = resolveTimeoutMs(call);
        Boolean isHiddenSsid = call.getBoolean("isHiddenSsid", false);
        Boolean autoRouteTraffic = call.getBoolean("autoRouteTraffic", false);

        PermissionState localNetworkState = getPermissionState(LocalNetworkPermissionPolicy.ALIAS);
        if (
            Boolean.TRUE.equals(autoRouteTraffic) &&
            requiresLocalNetworkPermissionForAutoRoute() &&
            localNetworkState != PermissionState.GRANTED
        ) {
            // Prior connect() may still hold a live NetworkCallback with the same generation; only
            // the permission result may start the new network request for this reserved call.
            invalidateStaleConnectMonitoring();
            final int permissionEpoch = localNetworkPermissionEpoch.get();
            synchronized (connectLock) {
                localNetworkPermissionEpochByCallId.put(call.getCallbackId(), permissionEpoch);
            }
            requestPermissionForAlias(LocalNetworkPermissionPolicy.ALIAS, call, "connectModernAfterLocalNetworkCallback");
            return;
        }

        final int generation = beginConnectAttempt(call, ssid, autoRouteTraffic, timeoutMs);
        if (generation == NO_CONNECT_ATTEMPT) {
            // The reservation was released (disconnect/destroy) while validating: do not start Wi-Fi work.
            return;
        }

        try {
            // Drop any previous local-only callback so a new request can take over.
            processNetworkBinding.unbindIfMatches(connectivityManager, null);
            if (networkCallback != null) {
                try {
                    connectivityManager.unregisterNetworkCallback(networkCallback);
                } catch (Exception ignored) {
                    // already unregistered
                }
                networkCallback = null;
            }

            WifiNetworkSpecifier.Builder specifierBuilder = new WifiNetworkSpecifier.Builder().setSsid(ssid);

            if (isHiddenSsid != null && isHiddenSsid) {
                specifierBuilder.setIsHiddenSsid(true);
            }

            if (password != null && !password.isEmpty()) {
                specifierBuilder.setWpa2Passphrase(password);
            }

            NetworkSpecifier specifier = specifierBuilder.build();

            NetworkRequest.Builder requestBuilder = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(specifier);

            // Only remove internet capability if autoRouteTraffic is false
            // If autoRouteTraffic is true, we want Android to consider this network valid for routing
            boolean localOnly = autoRouteTraffic == null || !autoRouteTraffic;
            if (localOnly) {
                requestBuilder.removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }

            NetworkRequest request = requestBuilder.build();

            if (localOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                registerLocalOnlyFailureListener(generation, specifier);
            }

            final ConnectNetworkCallback attemptCallback;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                attemptCallback = new ConnectNetworkCallback(
                    generation,
                    ssid,
                    autoRouteTraffic,
                    localOnly,
                    ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO
                );
            } else {
                attemptCallback = new ConnectNetworkCallback(generation, ssid, autoRouteTraffic, localOnly);
            }
            networkCallback = attemptCallback;

            connectivityManager.requestNetwork(request, attemptCallback);
            if (!isCurrentConnectAttempt(generation)) {
                // Timed out / torn down while setting up: drop this attempt's request so it cannot linger.
                try {
                    connectivityManager.unregisterNetworkCallback(attemptCallback);
                } catch (Exception ignored) {
                    // already unregistered
                }
                if (networkCallback == attemptCallback) {
                    networkCallback = null;
                }
                removeLocalOnlyFailureListener();
            }
        } catch (SecurityException e) {
            completeConnectFailure(
                generation,
                "PERMISSION_DENIED",
                "Missing permission to connect to Wi-Fi.",
                "permission",
                null,
                e.getMessage(),
                true
            );
        } catch (IllegalArgumentException e) {
            completeConnectFailure(
                generation,
                "INVALID_CONFIGURATION",
                "Invalid Wi-Fi connection configuration.",
                "validation",
                null,
                e.getMessage(),
                true
            );
        } catch (Exception e) {
            completeConnectFailure(
                generation,
                "UNKNOWN",
                "Unexpected error while connecting to Wi-Fi.",
                "request",
                null,
                e.getMessage(),
                true
            );
        }
    }

    private void connectLegacy(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "connectCallback");
            return;
        }

        ConnectValidationFailure validationFailure = validateConnectInputs(call, false);
        if (validationFailure != null) {
            rejectConnectAndClear(call, validationFailure.code, validationFailure.message, validationFailure.stage);
            return;
        }

        String ssid = call.getString("ssid");
        Integer timeoutMs = resolveTimeoutMs(call);
        Boolean isHiddenSsid = call.getBoolean("isHiddenSsid", false);
        Boolean autoRouteTraffic = call.getBoolean("autoRouteTraffic", false);
        String password = call.getString("password");

        final int generation = beginConnectAttempt(call, ssid, autoRouteTraffic, timeoutMs);
        if (generation == NO_CONNECT_ATTEMPT) {
            // The reservation was released (disconnect/destroy) while validating: do not start Wi-Fi work.
            return;
        }

        try {
            WifiConfiguration wifiConfig = new WifiConfiguration();
            wifiConfig.SSID = "\"" + ssid + "\"";

            if (isHiddenSsid != null && isHiddenSsid) {
                wifiConfig.hiddenSSID = true;
            }

            if (password != null && !password.isEmpty()) {
                wifiConfig.preSharedKey = "\"" + password + "\"";
            } else {
                wifiConfig.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
            }

            int netId = wifiManager.addNetwork(wifiConfig);
            if (netId == -1) {
                completeConnectFailure(
                    generation,
                    "CONNECTION_FAILED",
                    "Failed to add network configuration.",
                    "request",
                    null,
                    null,
                    true
                );
                return;
            }

            boolean disconnectResult = wifiManager.disconnect();
            if (!disconnectResult) {
                completeConnectFailure(
                    generation,
                    "CONNECTION_FAILED",
                    "Failed to disconnect from current network.",
                    "request",
                    null,
                    null,
                    true
                );
                return;
            }

            boolean enableResult = wifiManager.enableNetwork(netId, true);
            if (!enableResult) {
                completeConnectFailure(generation, "CONNECTION_FAILED", "Failed to enable network.", "request", null, null, true);
                return;
            }

            boolean reconnectResult = wifiManager.reconnect();
            if (!reconnectResult) {
                completeConnectFailure(generation, "CONNECTION_FAILED", "Failed to reconnect.", "request", null, null, true);
                return;
            }

            // Do not resolve after reconnect(); wait until the connected SSID matches.
            startSsidVerification(generation, null, ssid, false);
        } catch (SecurityException e) {
            completeConnectFailure(
                generation,
                "PERMISSION_DENIED",
                "Missing permission to connect to Wi-Fi.",
                "permission",
                null,
                e.getMessage(),
                true
            );
        } catch (IllegalArgumentException e) {
            completeConnectFailure(
                generation,
                "INVALID_CONFIGURATION",
                "Invalid Wi-Fi connection configuration.",
                "validation",
                null,
                e.getMessage(),
                true
            );
        } catch (Exception e) {
            completeConnectFailure(
                generation,
                "UNKNOWN",
                "Unexpected error while connecting to Wi-Fi.",
                "request",
                null,
                e.getMessage(),
                true
            );
        }
    }

    @PluginMethod
    public void disconnect(PluginCall call) {
        try {
            localNetworkPermissionEpoch.incrementAndGet();
            int generation = connectAttemptGeneration.current();
            completeConnectFailure(
                generation,
                "CONNECTION_FAILED",
                "Connection canceled because disconnect() was called.",
                "request",
                null,
                null,
                false
            );

            // Retire the attempt first so in-flight callbacks cannot rebind after teardown.
            RuntimeException releaseFailure = invalidateStaleConnectMonitoring();

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                wifiManager.disconnect();
            }
            if (releaseFailure != null) {
                // Other cleanup is done; the callback is kept so calling disconnect() again can retry.
                call.reject("Failed to disconnect: " + releaseFailure.getMessage(), releaseFailure);
                return;
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("Failed to disconnect: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void getAvailableNetworks(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "getAvailableNetworksCallback");
            return;
        }

        try {
            List<ScanResult> scanResults = wifiManager.getScanResults();
            JSArray networks = new JSArray();

            for (ScanResult result : scanResults) {
                JSObject network = new JSObject();
                network.put("ssid", result.SSID);
                network.put("rssi", result.level);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    JSArray securityTypes = new JSArray();
                    int[] types = result.getSecurityTypes();
                    for (int type : types) {
                        securityTypes.put(type);
                    }
                    network.put("securityTypes", securityTypes);
                }

                networks.put(network);
            }

            JSObject ret = new JSObject();
            ret.put("networks", networks);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Failed to get available networks: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void getIpAddress(PluginCall call) {
        try {
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo == null) {
                call.reject("Failed to get WiFi info");
                return;
            }

            String ipAddress = resolveWifiIpAddress(wifiInfo);

            if (ipAddress != null && !ipAddress.isEmpty()) {
                JSObject ret = new JSObject();
                ret.put("ipAddress", ipAddress);
                call.resolve(ret);
            } else {
                call.reject("No IP address found");
            }
        } catch (Exception e) {
            call.reject("Failed to get IP address: " + e.getMessage(), e);
        }
    }

    private String getWifiIpAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (intf.getName().contains("wlan")) {
                    List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                    for (InetAddress addr : addrs) {
                        if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                            return addr.getHostAddress();
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @PluginMethod
    public void getRssi(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "getRssiCallback");
            return;
        }

        try {
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo != null) {
                int rssi = wifiInfo.getRssi();
                JSObject ret = new JSObject();
                ret.put("rssi", rssi);
                call.resolve(ret);
            } else {
                call.reject("Failed to get WiFi info");
            }
        } catch (Exception e) {
            call.reject("Failed to get RSSI: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void getSsid(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "getSsidCallback");
            return;
        }

        try {
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo != null) {
                String ssid = wifiInfo.getSSID();
                if (ssid != null) {
                    // Remove quotes if present
                    ssid = ssid.replace("\"", "");
                    JSObject ret = new JSObject();
                    ret.put("ssid", ssid);
                    call.resolve(ret);
                } else {
                    call.reject("No SSID found");
                }
            } else {
                call.reject("Failed to get WiFi info");
            }
        } catch (Exception e) {
            call.reject("Failed to get SSID: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void getWifiInfo(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "getWifiInfoCallback");
            return;
        }

        try {
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo == null) {
                call.reject("Failed to get WiFi info");
                return;
            }

            JSObject ret = new JSObject();

            // Get SSID
            String ssid = wifiInfo.getSSID();
            if (ssid != null) {
                ssid = ssid.replace("\"", "");
                ret.put("ssid", ssid);
            } else {
                call.reject("No SSID found");
                return;
            }

            // Get BSSID (MAC address of access point)
            String bssid = wifiInfo.getBSSID();
            if (bssid != null) {
                ret.put("bssid", bssid);
            }

            // Get IP Address
            String ipAddress = resolveWifiIpAddress(wifiInfo);
            if (ipAddress != null && !ipAddress.isEmpty()) {
                ret.put("ip", ipAddress);
            } else {
                call.reject("No IP address found");
                return;
            }

            // Get Frequency (API 21+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                int frequency = wifiInfo.getFrequency();
                ret.put("frequency", frequency);
            }

            // Get Link Speed
            int linkSpeed = wifiInfo.getLinkSpeed();
            ret.put("linkSpeed", linkSpeed);

            // Get Signal Strength (0-100)
            int rssi = wifiInfo.getRssi();
            int signalStrength = calculateSignalStrength(rssi);
            ret.put("signalStrength", signalStrength);

            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Failed to get WiFi info: " + e.getMessage(), e);
        }
    }

    private String resolveWifiIpAddress(@NonNull WifiInfo wifiInfo) {
        String ipAddress = formatIpv4Address(wifiInfo.getIpAddress());
        if (ipAddress != null) {
            return ipAddress;
        }
        return getWifiIpAddress();
    }

    private String formatIpv4Address(int ipAddress) {
        if (ipAddress == 0) {
            return null;
        }
        return (ipAddress & 0xff) + "." + ((ipAddress >> 8) & 0xff) + "." + ((ipAddress >> 16) & 0xff) + "." + ((ipAddress >> 24) & 0xff);
    }

    /**
     * Calculate signal strength percentage (0-100) from RSSI
     * RSSI typically ranges from -100 (weak) to -50 (strong)
     */
    private int calculateSignalStrength(int rssi) {
        if (rssi <= -100) {
            return 0;
        } else if (rssi >= -50) {
            return 100;
        } else {
            return 2 * (rssi + 100);
        }
    }

    @PluginMethod
    public void isEnabled(PluginCall call) {
        try {
            boolean enabled = wifiManager.isWifiEnabled();
            JSObject ret = new JSObject();
            ret.put("enabled", enabled);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Failed to check WiFi status: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void startScan(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "startScanCallback");
            return;
        }

        try {
            // Register broadcast receiver for scan results
            if (scanResultsReceiver == null) {
                scanResultsReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        boolean success = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false);
                        if (success) {
                            notifyListeners("networksScanned", new JSObject());
                        }
                    }
                };

                IntentFilter intentFilter = new IntentFilter();
                intentFilter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
                getContext().registerReceiver(scanResultsReceiver, intentFilter);
            }

            boolean scanStarted = wifiManager.startScan();
            if (scanStarted) {
                call.resolve();
            } else {
                call.reject("Failed to start scan");
            }
        } catch (Exception e) {
            call.reject("Failed to start scan: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void isNetworkSaved(PluginCall call) {
        String ssid = call.getString("ssid");
        if (ssid == null || ssid.isEmpty()) {
            call.reject("SSID is required");
            return;
        }

        try {
            boolean isSaved;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                isSaved = isNetworkSavedModern(ssid);
            } else {
                // API 29 (Q): getNetworkSuggestions() isn't available yet, fall back to the
                // legacy WifiConfiguration-based lookup which works on API 28 and API 29.
                isSaved = isNetworkSavedLegacy(ssid);
            }
            JSObject ret = new JSObject();
            ret.put("isSaved", isSaved);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("Failed to check network saved status: " + e.getMessage(), e);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    private boolean isNetworkSavedModern(String ssid) {
        List<WifiNetworkSuggestion> suggestions = wifiManager.getNetworkSuggestions();
        for (WifiNetworkSuggestion suggestion : suggestions) {
            // getSsid() returns the raw (unquoted) SSID; strip quotes defensively in case the
            // platform ever returns a quoted value.
            String suggestionSsid = suggestion.getSsid();
            if (suggestionSsid != null) {
                suggestionSsid = suggestionSsid.replace("\"", "");
            }
            if (ssid.equals(suggestionSsid)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private boolean isNetworkSavedLegacy(String ssid) {
        List<WifiConfiguration> configs = wifiManager.getConfiguredNetworks();
        if (configs == null) {
            // getConfiguredNetworks() can return null when the caller lacks ACCESS_WIFI_STATE
            // permission or Wi-Fi is disabled; treat this as an indeterminate state.
            throw new IllegalStateException("Unable to retrieve configured networks; check permissions and Wi-Fi state");
        }
        String quotedSsid = "\"" + ssid + "\"";
        for (WifiConfiguration config : configs) {
            if (quotedSsid.equals(config.SSID)) {
                return true;
            }
        }
        return false;
    }

    @PluginMethod
    public void shareNetwork(PluginCall call) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            call.reject("Wi-Fi credential sharing requires Android 10 or later");
            return;
        }

        if (!wifiManager.isEasyConnectSupported()) {
            call.reject("Wi-Fi Easy Connect is not supported on this device");
            return;
        }

        String dppUri = call.getString("dppUri");
        if (dppUri != null && !dppUri.isEmpty()) {
            shareNetworkViaDppUri(call, dppUri);
            return;
        }

        shareNetworkViaQrGenerator(call);
    }

    private void shareNetworkViaDppUri(PluginCall call, String dppUri) {
        try {
            Intent intent = new Intent(Settings.ACTION_PROCESS_WIFI_EASY_CONNECT_URI);
            intent.setData(Uri.parse(dppUri));
            startActivityForResult(call, intent, "handleShareNetworkResult");
        } catch (Exception e) {
            call.reject("Failed to start Wi-Fi Easy Connect flow: " + e.getMessage(), e);
        }
    }

    private void shareNetworkViaQrGenerator(PluginCall call) {
        try {
            Intent intent = new Intent(ACTION_WIFI_DPP_CONFIGURATOR_QR_CODE_GENERATOR);

            String ssid = call.getString("ssid");
            String password = call.getString("password");

            if (ssid != null && !ssid.isEmpty()) {
                intent.putExtra(EXTRA_WIFI_SSID, ssid);
                if (password != null && !password.isEmpty()) {
                    intent.putExtra(EXTRA_WIFI_SECURITY, WIFI_SECURITY_WPA_PSK);
                    intent.putExtra(EXTRA_WIFI_PRE_SHARED_KEY, password);
                }
            }

            startActivityForResult(call, intent, "handleShareNetworkResult");
        } catch (Exception e) {
            call.reject("Failed to start Wi-Fi sharing UI: " + e.getMessage(), e);
        }
    }

    @ActivityCallback
    private void handleShareNetworkResult(@Nullable PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }

        if (result.getResultCode() != RESULT_OK) {
            call.reject("Wi-Fi sharing was canceled");
            return;
        }

        JSObject ret = new JSObject();
        ret.put("started", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void getPluginVersion(final PluginCall call) {
        try {
            final JSObject ret = new JSObject();
            ret.put("version", this.pluginVersion);
            call.resolve(ret);
        } catch (final Exception e) {
            call.reject("Could not get plugin version", e);
        }
    }

    private void addNetworkCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            addNetworkLegacy(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    private void connectCallback(PluginCall call) {
        if (call == null) {
            return;
        }
        // Permission results arrive on the main thread; resume on the plugin task queue (like the modern
        // path) so this cannot interleave with disconnect(), and only if this call still owns the slot.
        getBridge().execute(() -> {
            synchronized (connectLock) {
                if (activeConnectCall != call) {
                    return;
                }
            }
            if (getPermissionState("location") == PermissionState.GRANTED) {
                connectLegacy(call);
            } else {
                rejectConnectAndClear(call, "PERMISSION_DENIED", "Location permission is required.", "permission");
            }
        });
    }

    private void connectModernAfterLocalNetworkCallback(PluginCall call) {
        if (call == null) {
            // disconnect() settled this connect while the dialog was open and Capacitor released the call.
            return;
        }
        // Permission results arrive on the main thread while connect() and disconnect() run on the plugin
        // task queue. Resume on that queue so the epoch and reservation checks cannot interleave with them.
        getBridge().execute(() -> resumeConnectAfterLocalNetworkPermission(call));
    }

    private void resumeConnectAfterLocalNetworkPermission(PluginCall call) {
        Integer permissionEpoch;
        boolean ownsReservation;
        synchronized (connectLock) {
            permissionEpoch = localNetworkPermissionEpochByCallId.remove(call.getCallbackId());
            // disconnect() may have settled this call and a newer connect() may hold the slot now:
            // only the call that still owns the active reservation may resume or clear it.
            ownsReservation =
                activeConnectCall != null &&
                call.getCallbackId() != null &&
                call.getCallbackId().equals(activeConnectCall.getCallbackId()) &&
                connectCompleted != null &&
                !connectCompleted.get();
        }
        if (permissionEpoch == null || permissionEpoch != localNetworkPermissionEpoch.get() || !ownsReservation) {
            return;
        }

        if (getPermissionState(LocalNetworkPermissionPolicy.ALIAS) != PermissionState.GRANTED) {
            rejectConnectAndClear(call, "PERMISSION_DENIED", LOCAL_NETWORK_DENIED_MESSAGE, "permission");
            return;
        }
        connectModern(call);
    }

    private void getAvailableNetworksCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            getAvailableNetworks(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    private void getRssiCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            getRssi(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    private void getSsidCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            getSsid(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    private void getWifiInfoCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            getWifiInfo(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    private void startScanCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            startScan(call);
        } else {
            call.reject("Location permission is required");
        }
    }

    @Override
    protected void handleOnDestroy() {
        ConnectHandlerTasks.removePendingCallbacks(connectHandler::removeCallbacks, connectTimeoutRunnable, ssidVerifyRunnable);
        connectTimeoutRunnable = null;
        ssidVerifyRunnable = null;
        synchronized (connectLock) {
            connectAttemptGeneration.invalidateMonitoring();
            activeConnectCall = null;
            connectCompleted = null;
            pendingConnectSsid = null;
            pendingAutoRouteTraffic = null;
        }
        clearSsidVerification();
        removeLocalOnlyFailureListener();
        processNetworkBinding.unbindIfMatches(connectivityManager, null);
        unregisterLegacyBoundNetworkLossCallback();

        if (scanResultsReceiver != null) {
            try {
                getContext().unregisterReceiver(scanResultsReceiver);
            } catch (Exception e) {
                // Receiver not registered
            }
            scanResultsReceiver = null;
        }

        if (networkCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback);
            } catch (Exception e) {
                // Callback not registered
            }
            networkCallback = null;
        }
    }

    /** Returns a connected Wi-Fi network (never cellular), preferring the default network when it is Wi-Fi. */
    @Nullable
    @SuppressWarnings("deprecation") // getAllNetworks(): only used on the legacy (pre-Q) connect path
    private Network findConnectedWifiNetwork() {
        try {
            Network active = connectivityManager.getActiveNetwork();
            if (isWifiNetwork(active)) {
                return active;
            }
            for (Network candidate : connectivityManager.getAllNetworks()) {
                if (isWifiNetwork(candidate)) {
                    return candidate;
                }
            }
        } catch (RuntimeException e) {
            // e.g. SecurityException without ACCESS_NETWORK_STATE: treat as no routable Wi-Fi network.
            android.util.Log.w("CapacitorWifi", "Failed to look up Wi-Fi network: " + e.getMessage());
        }
        return null;
    }

    private boolean isNetworkStillPresent(@NonNull Network network) {
        try {
            return connectivityManager.getNetworkCapabilities(network) != null;
        } catch (RuntimeException e) {
            android.util.Log.w("CapacitorWifi", "Failed to read network capabilities: " + e.getMessage());
            return false;
        }
    }

    private boolean isWifiNetwork(@Nullable Network network) {
        if (network == null) {
            return false;
        }
        NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    /** @return a genuine release failure (callback kept so a later teardown can retry), or null. */
    @Nullable
    private RuntimeException unregisterLegacyBoundNetworkLossCallback() {
        ConnectivityManager.NetworkCallback callback;
        synchronized (legacyBoundNetworkLossCallbackLock) {
            callback = legacyProcessBindLossCallback;
            legacyProcessBindLossCallback = null;
        }
        if (callback == null) {
            return null;
        }
        try {
            connectivityManager.unregisterNetworkCallback(callback);
        } catch (IllegalArgumentException alreadyUnregistered) {
            // already unregistered
        } catch (RuntimeException e) {
            synchronized (legacyBoundNetworkLossCallbackLock) {
                if (legacyProcessBindLossCallback == null) {
                    legacyProcessBindLossCallback = callback;
                }
            }
            return e;
        }
        return null;
    }

    private boolean registerLegacyBoundNetworkLossCallback(int generation, @NonNull final Network boundNetwork) {
        if (!connectAttemptGeneration.isCurrent(generation)) {
            return false;
        }
        final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onLost(@NonNull Network network) {
                if (!boundNetwork.equals(network)) {
                    return;
                }
                synchronized (legacyBoundNetworkLossCallbackLock) {
                    if (legacyProcessBindLossCallback != this) {
                        return;
                    }
                    legacyProcessBindLossCallback = null;
                }
                processNetworkBinding.unbindIfMatches(connectivityManager, network);
                try {
                    connectivityManager.unregisterNetworkCallback(this);
                } catch (IllegalArgumentException alreadyUnregistered) {
                    // already unregistered
                } catch (RuntimeException e) {
                    // Genuine release failure: keep the handle so disconnect()/destroy can retry.
                    synchronized (legacyBoundNetworkLossCallbackLock) {
                        if (legacyProcessBindLossCallback == null) {
                            legacyProcessBindLossCallback = this;
                        }
                    }
                }
            }
        };
        ConnectivityManager.NetworkCallback previousCallback;
        synchronized (legacyBoundNetworkLossCallbackLock) {
            previousCallback = legacyProcessBindLossCallback;
            legacyProcessBindLossCallback = callback;
        }
        if (previousCallback != null) {
            try {
                connectivityManager.unregisterNetworkCallback(previousCallback);
            } catch (Exception ignored) {
                // already unregistered
            }
        }
        NetworkRequest request = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        try {
            connectivityManager.registerNetworkCallback(request, callback);
        } catch (RuntimeException e) {
            synchronized (legacyBoundNetworkLossCallbackLock) {
                if (legacyProcessBindLossCallback == callback) {
                    legacyProcessBindLossCallback = null;
                }
            }
            throw e;
        }
        synchronized (legacyBoundNetworkLossCallbackLock) {
            if (legacyProcessBindLossCallback != callback || !connectAttemptGeneration.isCurrent(generation)) {
                try {
                    connectivityManager.unregisterNetworkCallback(callback);
                } catch (Exception ignored) {
                    // already unregistered
                }
                if (legacyProcessBindLossCallback == callback) {
                    legacyProcessBindLossCallback = null;
                }
                return false;
            }
        }
        return true;
    }

    /** @return a genuine NetworkCallback release failure (callback kept for retry), or null. */
    @Nullable
    private RuntimeException invalidateStaleConnectMonitoring() {
        // Invalidate before unbinding: callbacks re-check the generation after binding, so either
        // they observe the retirement and unbind themselves, or their bind lands before this unbind.
        synchronized (connectLock) {
            processNetworkBinding.retire(connectAttemptGeneration::invalidateMonitoring);
        }
        processNetworkBinding.unbindIfMatches(connectivityManager, null);
        RuntimeException legacyReleaseFailure = unregisterLegacyBoundNetworkLossCallback();
        clearSsidVerification();
        synchronized (ssidCaptureLock) {
            networkCallbackCapturedSsidGeneration = -1;
            networkCallbackCapturedSsid = null;
        }
        synchronized (modernConnectNetworkLock) {
            modernConnectNetworkLive = false;
            modernConnectNetwork = null;
        }
        removeLocalOnlyFailureListener();
        RuntimeException releaseFailure = releaseConnectNetworkCallback();
        return releaseFailure != null ? releaseFailure : legacyReleaseFailure;
    }

    /**
     * Unregisters the connect NetworkCallback. "Not registered" is treated as success; a genuine release
     * failure keeps the callback so a later disconnect() can retry, and is returned to the caller.
     */
    @Nullable
    private RuntimeException releaseConnectNetworkCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || networkCallback == null) {
            return null;
        }
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        } catch (IllegalArgumentException alreadyUnregistered) {
            // already unregistered
        } catch (RuntimeException e) {
            return e;
        }
        networkCallback = null;
        return null;
    }

    private void clearConnectReservation() {
        synchronized (connectLock) {
            activeConnectCall = null;
            connectCompleted = null;
            pendingConnectSsid = null;
            pendingAutoRouteTraffic = null;
        }
        clearConnectTimeout();
        clearSsidVerification();
    }

    private void releaseConnectReservation(@Nullable PluginCall settledCall) {
        synchronized (connectLock) {
            if (settledCall != null && activeConnectCall != settledCall) {
                return;
            }
            activeConnectCall = null;
            pendingConnectSsid = null;
            pendingAutoRouteTraffic = null;
        }
    }

    private void settleConnectSuccessCall(int generation, @Nullable PluginCall call) {
        if (call == null) {
            return;
        }
        if (connectAttemptGeneration.isCurrent(generation)) {
            call.resolve();
        } else {
            rejectConnect(call, "CONNECTION_FAILED", "Wi-Fi connection attempt was superseded by a newer request.", "request", null, null);
        }
        releaseConnectReservation(call);
    }

    private void rejectConnectAndClear(PluginCall call, String code, String message, String stage) {
        clearConnectReservation();
        rejectConnect(call, code, message, stage, null, null);
    }

    private Integer resolveTimeoutMs(PluginCall call) {
        if (!call.getData().has("timeoutMs")) {
            return DEFAULT_CONNECT_TIMEOUT_MS;
        }
        Integer timeoutMs = call.getInt("timeoutMs");
        if (timeoutMs == null || timeoutMs <= 0) {
            return null;
        }
        return timeoutMs;
    }

    private static final class ConnectValidationFailure {

        final String code;
        final String message;
        final String stage;

        ConnectValidationFailure(String code, String message, String stage) {
            this.code = code;
            this.message = message;
            this.stage = stage;
        }
    }

    @Nullable
    private ConnectValidationFailure validateConnectInputs(PluginCall call, boolean modern) {
        String ssid = call.getString("ssid");
        if (ssid == null || ssid.isEmpty()) {
            return new ConnectValidationFailure("INVALID_CONFIGURATION", "SSID is required.", "validation");
        }

        if (resolveTimeoutMs(call) == null) {
            return new ConnectValidationFailure("INVALID_CONFIGURATION", "timeoutMs must be a positive number.", "validation");
        }

        if (!wifiManager.isWifiEnabled()) {
            return new ConnectValidationFailure("WIFI_DISABLED", "Wi-Fi is disabled.", "request");
        }

        String password = call.getString("password");
        if (password != null && !password.isEmpty() && !isValidWpaPassphrase(password)) {
            return new ConnectValidationFailure("INVALID_CONFIGURATION", "Invalid WPA passphrase format.", "validation");
        }

        if (modern) {
            Boolean autoRouteTraffic = call.getBoolean("autoRouteTraffic", false);
            if (
                Boolean.TRUE.equals(autoRouteTraffic) && requiresLocalNetworkPermissionForAutoRoute() && !isLocalNetworkPermissionDeclared()
            ) {
                return new ConnectValidationFailure("PERMISSION_DENIED", LOCAL_NETWORK_UNDECLARED_MESSAGE, "permission");
            }

            PermissionState localNetworkState = getPermissionState(LocalNetworkPermissionPolicy.ALIAS);
            if (
                Boolean.TRUE.equals(autoRouteTraffic) &&
                requiresLocalNetworkPermissionForAutoRoute() &&
                localNetworkState == PermissionState.DENIED
            ) {
                return new ConnectValidationFailure("PERMISSION_DENIED", LOCAL_NETWORK_DENIED_MESSAGE, "permission");
            }
        }

        return null;
    }

    private boolean isValidWpaPassphrase(String password) {
        int length = password.length();
        if (length >= 8 && length <= 63) {
            return true;
        }
        if (length == 64) {
            for (int i = 0; i < length; i++) {
                char c = password.charAt(i);
                boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
                if (!hex) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static final int NO_CONNECT_ATTEMPT = Integer.MIN_VALUE;

    /** Starts an attempt only if {@code call} still owns the connect reservation; else returns {@link #NO_CONNECT_ATTEMPT}. */
    private int beginConnectAttempt(PluginCall call, String ssid, Boolean autoRouteTraffic, int timeoutMs) {
        final int generation;
        synchronized (connectLock) {
            if (activeConnectCall != call) {
                return NO_CONNECT_ATTEMPT;
            }
            generation = connectAttemptGeneration.beginAttempt();
            activeConnectCall = call;
            if (connectCompleted == null) {
                connectCompleted = new AtomicBoolean(false);
            } else {
                connectCompleted.set(false);
            }
            pendingConnectSsid = ssid;
            pendingAutoRouteTraffic = autoRouteTraffic;
        }
        clearConnectTimeout();
        clearSsidVerification();
        synchronized (ssidCaptureLock) {
            networkCallbackCapturedSsidGeneration = -1;
            networkCallbackCapturedSsid = null;
        }
        synchronized (modernConnectNetworkLock) {
            modernConnectNetworkLive = false;
            modernConnectNetwork = null;
        }
        removeLocalOnlyFailureListener();

        connectTimeoutRunnable = () ->
            completeConnectFailure(
                generation,
                "CONNECTION_TIMEOUT",
                "Timed out waiting for Wi-Fi connection confirmation.",
                "verification",
                null,
                null,
                true
            );
        connectHandler.postDelayed(connectTimeoutRunnable, timeoutMs);
        return generation;
    }

    private boolean isCurrentConnectAttempt(int generation) {
        return connectAttemptGeneration.isCurrent(generation);
    }

    private void startSsidVerification(int generation, @Nullable Network network, String expectedSsid, boolean keepCallbackOnSuccess) {
        clearSsidVerification();
        ssidVerifyRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isCurrentConnectAttempt(generation)) {
                    return;
                }
                synchronized (connectLock) {
                    if (connectCompleted == null || connectCompleted.get()) {
                        return;
                    }
                }

                // Modern path: never report success for a network that was lost after onAvailable;
                // keep polling until a fresh onAvailable or the timeout settles the attempt.
                boolean requestedNetworkLive = !keepCallbackOnSuccess || isModernConnectNetworkAvailable(generation, network);
                if (requestedNetworkLive && ssidMatches(expectedSsid, network, generation)) {
                    completeConnectSuccess(generation, network, keepCallbackOnSuccess);
                    return;
                }

                connectHandler.postDelayed(this, SSID_VERIFY_POLL_MS);
            }
        };
        connectHandler.post(ssidVerifyRunnable);
    }

    private boolean ssidMatches(String expectedSsid, @Nullable Network network, int generation) {
        String current = getConnectedSsid(network, generation);
        boolean specifierMatchedNetwork = isModernConnectNetworkAvailable(generation, network);
        return WifiSsidHelper.ssidMatches(expectedSsid, current, specifierMatchedNetwork);
    }

    private boolean isModernConnectNetworkAvailable(int generation, @Nullable Network network) {
        if (network == null || !isCurrentConnectAttempt(generation)) {
            return false;
        }
        synchronized (modernConnectNetworkLock) {
            return modernConnectNetworkLive && network.equals(modernConnectNetwork);
        }
    }

    @Nullable
    private String getConnectedSsid(@Nullable Network network, int generation) {
        try {
            String callbackRawSsid = null;
            if (isModernConnectNetworkAvailable(generation, network)) {
                synchronized (ssidCaptureLock) {
                    if (networkCallbackCapturedSsidGeneration == generation) {
                        callbackRawSsid = networkCallbackCapturedSsid;
                    }
                }
            }

            String transportRawSsid = null;
            if (network != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
                if (capabilities != null) {
                    TransportInfo transportInfo = capabilities.getTransportInfo();
                    if (transportInfo instanceof WifiInfo) {
                        transportRawSsid = ((WifiInfo) transportInfo).getSSID();
                    }
                }
            }

            String wifiManagerRawSsid = null;
            WifiInfo wifiInfo = wifiManager.getConnectionInfo();
            if (wifiInfo != null) {
                wifiManagerRawSsid = wifiInfo.getSSID();
            }

            return WifiSsidHelper.resolveConnectedSsid(callbackRawSsid, transportRawSsid, wifiManagerRawSsid);
        } catch (Exception e) {
            android.util.Log.e("CapacitorWifi", "Failed to read connected SSID: " + e.getMessage());
        }
        return null;
    }

    @RequiresApi(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private void registerLocalOnlyFailureListener(int generation, NetworkSpecifier specifier) {
        removeLocalOnlyFailureListener();
        if (!(specifier instanceof WifiNetworkSpecifier)) {
            return;
        }
        localOnlyFailureListener = (failedSpecifier, failureReason) -> {
            if (!isCurrentConnectAttempt(generation)) {
                return;
            }
            // Only one plugin connect attempt is active at a time; accept the failure for this generation.
            String code = mapLocalOnlyFailureReason(failureReason);
            String stage = mapLocalOnlyFailureStage(failureReason);
            completeConnectFailure(generation, code, "Failed to connect to network.", stage, failureReason, null, true);
        };
        Executor executor = (command) -> connectHandler.post(command);
        wifiManager.addLocalOnlyConnectionFailureListener(executor, localOnlyFailureListener);
    }

    private String mapLocalOnlyFailureReason(int failureReason) {
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_AUTHENTICATION) {
            return "AUTHENTICATION_FAILED";
        }
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_NOT_FOUND) {
            return "NETWORK_NOT_FOUND";
        }
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_USER_REJECT) {
            return "USER_DENIED";
        }
        // ASSOCIATION, IP_PROVISIONING, NO_RESPONSE, UNKNOWN -> CONNECTION_FAILED
        return "CONNECTION_FAILED";
    }

    private String mapLocalOnlyFailureStage(int failureReason) {
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_AUTHENTICATION) {
            return "authentication";
        }
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_IP_PROVISIONING) {
            return "ipProvisioning";
        }
        if (failureReason == WifiManager.STATUS_LOCAL_ONLY_CONNECTION_FAILURE_ASSOCIATION) {
            return "association";
        }
        return "request";
    }

    private void completeConnectSuccess(int generation, @Nullable Network network, boolean keepCallbackOnSuccess) {
        PluginCall call;
        Boolean autoRouteTraffic;
        synchronized (connectLock) {
            if (!connectAttemptGeneration.isCurrent(generation)) {
                return;
            }
            if (connectCompleted == null || !connectCompleted.compareAndSet(false, true)) {
                return;
            }
            call = activeConnectCall;
            autoRouteTraffic = pendingAutoRouteTraffic;
        }

        clearConnectTimeout();
        clearSsidVerification();
        removeLocalOnlyFailureListener();

        if (!connectAttemptGeneration.isCurrent(generation)) {
            processNetworkBinding.unbindIfMatches(connectivityManager, null);
            unregisterLegacyBoundNetworkLossCallback();
            settleConnectSuccessCall(generation, call);
            return;
        }

        // Legacy path: bind after SSID confirmation when requested.
        if (!keepCallbackOnSuccess && autoRouteTraffic != null && autoRouteTraffic) {
            Network activeNetwork = network != null ? network : findConnectedWifiNetwork();
            PluginProcessNetworkBinding.BindResult legacyBindResult = activeNetwork == null
                ? PluginProcessNetworkBinding.BindResult.RETURNED_FALSE
                : processNetworkBinding.bind(connectivityManager, activeNetwork, () -> connectAttemptGeneration.isCurrent(generation));
            if (legacyBindResult == PluginProcessNetworkBinding.BindResult.NOT_CURRENT) {
                // Retired (disconnect/replacement) before binding: nothing was bound; settle as superseded.
                unregisterLegacyBoundNetworkLossCallback();
                settleConnectSuccessCall(generation, call);
                return;
            }
            if (legacyBindResult != PluginProcessNetworkBinding.BindResult.SUCCESS) {
                processNetworkBinding.unbindIfMatches(connectivityManager, null);
                if (!keepCallbackOnSuccess && networkCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        connectivityManager.unregisterNetworkCallback(networkCallback);
                    } catch (Exception ignored) {
                        // already unregistered
                    }
                    networkCallback = null;
                }
                if (call != null) {
                    rejectConnect(
                        call,
                        "PROCESS_NETWORK_BIND_FAILED",
                        "Failed to bind app traffic to the connected Wi-Fi network.",
                        "routing",
                        null,
                        null
                    );
                    releaseConnectReservation(call);
                }
                return;
            }
            if (activeNetwork != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                if (!connectAttemptGeneration.isCurrent(generation)) {
                    processNetworkBinding.unbindIfMatches(connectivityManager, null);
                    settleConnectSuccessCall(generation, call);
                    return;
                }
                try {
                    if (!registerLegacyBoundNetworkLossCallback(generation, activeNetwork)) {
                        processNetworkBinding.unbindIfMatches(connectivityManager, null);
                        if (call != null) {
                            if (connectAttemptGeneration.isCurrent(generation)) {
                                rejectConnect(
                                    call,
                                    "PROCESS_NETWORK_BIND_FAILED",
                                    "Failed to monitor the connected Wi-Fi network for process routing.",
                                    "routing",
                                    null,
                                    null
                                );
                            } else {
                                rejectConnect(
                                    call,
                                    "CONNECTION_FAILED",
                                    "Wi-Fi connection attempt was superseded by a newer request.",
                                    "request",
                                    null,
                                    null
                                );
                            }
                            releaseConnectReservation(call);
                        }
                        return;
                    }
                } catch (RuntimeException e) {
                    processNetworkBinding.unbindIfMatches(connectivityManager, null);
                    unregisterLegacyBoundNetworkLossCallback();
                    if (call != null) {
                        rejectConnect(
                            call,
                            "PROCESS_NETWORK_BIND_FAILED",
                            "Failed to monitor the connected Wi-Fi network for process routing.",
                            "routing",
                            null,
                            e.getMessage()
                        );
                    }
                    releaseConnectReservation(call);
                    return;
                }
                if (!connectAttemptGeneration.isCurrent(generation)) {
                    processNetworkBinding.unbindIfMatches(connectivityManager, null);
                    unregisterLegacyBoundNetworkLossCallback();
                    settleConnectSuccessCall(generation, call);
                    return;
                }
                if (!isNetworkStillPresent(activeNetwork)) {
                    processNetworkBinding.unbindIfMatches(connectivityManager, activeNetwork);
                    unregisterLegacyBoundNetworkLossCallback();
                    if (call != null) {
                        rejectConnect(
                            call,
                            "PROCESS_NETWORK_BIND_FAILED",
                            "Connected Wi-Fi network was lost before routing could be confirmed.",
                            "routing",
                            null,
                            null
                        );
                    }
                    releaseConnectReservation(call);
                    return;
                }
            }
        }

        if (!keepCallbackOnSuccess && networkCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Legacy connect does not keep a NetworkCallback.
        }

        settleConnectSuccessCall(generation, call);
    }

    private void completeConnectFailure(
        int generation,
        String code,
        String message,
        String stage,
        @Nullable Integer nativeCode,
        @Nullable String nativeMessage,
        boolean cleanupNetworkCallback
    ) {
        PluginCall call;
        synchronized (connectLock) {
            if (!connectAttemptGeneration.isCurrent(generation)) {
                return;
            }
            if (connectCompleted == null || !connectCompleted.compareAndSet(false, true)) {
                return;
            }
            call = activeConnectCall;
            // Terminal failure: retire this attempt so in-flight callbacks cannot rebind afterwards.
            processNetworkBinding.retire(connectAttemptGeneration::invalidateMonitoring);
        }

        // Keep the reservation until this attempt's shared resources are cleaned up, so a new
        // connect() cannot install timers/callbacks that this cleanup would then tear down.
        try {
            clearConnectTimeout();
            clearSsidVerification();
            removeLocalOnlyFailureListener();
            try {
                processNetworkBinding.unbindIfMatches(connectivityManager, null);
            } catch (RuntimeException e) {
                android.util.Log.w("CapacitorWifi", "Failed to unbind process network: " + e.getMessage());
            }
            unregisterLegacyBoundNetworkLossCallback();

            if (cleanupNetworkCallback && networkCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    connectivityManager.unregisterNetworkCallback(networkCallback);
                } catch (Exception ignored) {
                    // already unregistered
                }
                networkCallback = null;
            }
        } finally {
            // Always settle and release, even if native cleanup throws, so the slot cannot stay occupied.
            if (call != null) {
                releaseConnectReservation(call);
                rejectConnect(call, code, message, stage, nativeCode, nativeMessage);
            }
        }
    }

    private void rejectConnect(
        PluginCall call,
        String code,
        String message,
        String stage,
        @Nullable Integer nativeCode,
        @Nullable String nativeMessage
    ) {
        JSObject data = new JSObject();
        data.put("platform", "android");
        data.put("androidApiLevel", Build.VERSION.SDK_INT);
        data.put("connectionStage", stage);
        if (nativeCode != null) {
            data.put("nativeCode", nativeCode);
        }
        if (nativeMessage != null) {
            data.put("nativeMessage", nativeMessage);
        }
        call.reject(message, code, data);
    }

    private void clearConnectTimeout() {
        connectTimeoutRunnable = ConnectHandlerTasks.clearCallback(connectHandler::removeCallbacks, connectTimeoutRunnable);
    }

    private void clearSsidVerification() {
        ssidVerifyRunnable = ConnectHandlerTasks.clearCallback(connectHandler::removeCallbacks, ssidVerifyRunnable);
    }

    private void removeLocalOnlyFailureListener() {
        if (localOnlyFailureListener != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                wifiManager.removeLocalOnlyConnectionFailureListener(localOnlyFailureListener);
            } catch (Exception ignored) {
                // already removed
            }
            localOnlyFailureListener = null;
        }
    }

    private final class ConnectNetworkCallback extends ConnectivityManager.NetworkCallback {

        private final int generation;
        private final String expectedSsid;
        private final Boolean autoRouteTraffic;
        private final boolean localOnly;

        private ConnectNetworkCallback(int generation, String expectedSsid, Boolean autoRouteTraffic, boolean localOnly) {
            super();
            this.generation = generation;
            this.expectedSsid = expectedSsid;
            this.autoRouteTraffic = autoRouteTraffic;
            this.localOnly = localOnly;
        }

        @RequiresApi(api = Build.VERSION_CODES.S)
        private ConnectNetworkCallback(int generation, String expectedSsid, Boolean autoRouteTraffic, boolean localOnly, int flags) {
            super(flags);
            this.generation = generation;
            this.expectedSsid = expectedSsid;
            this.autoRouteTraffic = autoRouteTraffic;
            this.localOnly = localOnly;
        }

        private void captureSsidFromCapabilities(@Nullable NetworkCapabilities capabilities) {
            if (capabilities == null) {
                return;
            }
            TransportInfo transportInfo = capabilities.getTransportInfo();
            if (transportInfo instanceof WifiInfo) {
                String rawSsid = ((WifiInfo) transportInfo).getSSID();
                if (WifiSsidHelper.normalizeSsid(rawSsid) == null) {
                    return;
                }
                synchronized (ssidCaptureLock) {
                    if (!isCurrentConnectAttempt(generation)) {
                        return;
                    }
                    networkCallbackCapturedSsidGeneration = generation;
                    networkCallbackCapturedSsid = rawSsid;
                }
            }
        }

        @Override
        public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
            super.onCapabilitiesChanged(network, networkCapabilities);
            if (!isCurrentConnectAttempt(generation)) {
                return;
            }
            captureSsidFromCapabilities(networkCapabilities);
        }

        @Override
        public void onAvailable(@NonNull Network network) {
            super.onAvailable(network);

            if (!isCurrentConnectAttempt(generation)) {
                return;
            }

            synchronized (modernConnectNetworkLock) {
                modernConnectNetwork = network;
                modernConnectNetworkLive = true;
            }

            if (autoRouteTraffic != null && autoRouteTraffic) {
                PluginProcessNetworkBinding.BindResult bindResult = processNetworkBinding.bind(connectivityManager, network, () ->
                    isCurrentConnectAttempt(generation)
                );
                if (bindResult == PluginProcessNetworkBinding.BindResult.NOT_CURRENT) {
                    return;
                }
                if (bindResult != PluginProcessNetworkBinding.BindResult.SUCCESS) {
                    completeConnectFailure(
                        generation,
                        "PROCESS_NETWORK_BIND_FAILED",
                        "Failed to bind app traffic to the connected Wi-Fi network.",
                        "routing",
                        null,
                        null,
                        true
                    );
                    return;
                }
                if (!isCurrentConnectAttempt(generation)) {
                    // Torn down while binding: release the bind we just installed.
                    processNetworkBinding.unbindIfMatches(connectivityManager, network);
                    return;
                }
            }

            startSsidVerification(generation, network, expectedSsid, true);
        }

        @Override
        public void onLost(@NonNull Network network) {
            super.onLost(network);
            if (!isCurrentConnectAttempt(generation)) {
                return;
            }
            synchronized (modernConnectNetworkLock) {
                if (modernConnectNetwork != null && modernConnectNetwork.equals(network)) {
                    modernConnectNetworkLive = false;
                }
            }
            synchronized (ssidCaptureLock) {
                if (networkCallbackCapturedSsidGeneration == generation) {
                    networkCallbackCapturedSsidGeneration = -1;
                    networkCallbackCapturedSsid = null;
                }
            }
            if (autoRouteTraffic != null && autoRouteTraffic) {
                processNetworkBinding.unbindIfMatches(connectivityManager, network);
            }
        }

        @Override
        public void onUnavailable() {
            super.onUnavailable();
            if (localOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                return;
            }
            completeConnectFailure(generation, "CONNECTION_FAILED", "Failed to connect to network.", "association", null, null, true);
        }
    }
}
