package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.Nullable;

/**
 * SSID normalization and resolution for connect verification (unit-testable).
 */
final class WifiSsidHelper {

    private WifiSsidHelper() {}

    @Nullable
    static String normalizeSsid(@Nullable String ssid) {
        if (ssid == null || ssid.isEmpty() || "<unknown ssid>".equalsIgnoreCase(ssid)) {
            return null;
        }
        if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() >= 2) {
            return ssid.substring(1, ssid.length() - 1);
        }
        return ssid;
    }

    /**
     * Prefer callback-captured SSID (unredacted on API 31+), then network transport, then WifiManager.
     */
    @Nullable
    static String resolveConnectedSsid(
        @Nullable String callbackCapturedSsid,
        @Nullable String transportInfoRawSsid,
        @Nullable String wifiManagerRawSsid
    ) {
        String fromCallback = normalizeSsid(callbackCapturedSsid);
        if (fromCallback != null) {
            return fromCallback;
        }
        String fromTransport = normalizeSsid(transportInfoRawSsid);
        if (fromTransport != null) {
            return fromTransport;
        }
        return normalizeSsid(wifiManagerRawSsid);
    }

    /**
     * @param specifierMatchedNetwork true when {@code requestNetwork} reported {@code onAvailable} for the specifier
     */
    static boolean ssidMatches(String expectedSsid, @Nullable String resolvedSsid, boolean specifierMatchedNetwork) {
        if (resolvedSsid != null) {
            return expectedSsid.equals(resolvedSsid);
        }
        return specifierMatchedNetwork;
    }
}
