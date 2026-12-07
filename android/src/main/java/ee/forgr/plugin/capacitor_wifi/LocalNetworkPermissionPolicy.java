package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.Nullable;
import com.getcapacitor.PermissionState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Android 17 local network permission rules.
 *
 * <p>Per https://developer.android.com/privacy-and-security/local-network-permission, only apps that
 * target API 37+ running on an API 37+ device must declare and request ACCESS_LOCAL_NETWORK. Apps
 * targeting API 36 or lower keep local network access through INTERNET and must not request it.
 */
final class LocalNetworkPermissionPolicy {

    static final String ALIAS = "localNetwork";
    static final String PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK";
    static final int MIN_SDK = 37;
    /** Plugin permission aliases other than localNetwork, as declared on CapacitorWifiPlugin. */
    static final List<String> OTHER_ALIASES = Collections.singletonList("location");

    private LocalNetworkPermissionPolicy() {}

    static boolean isEnforced(int deviceSdkInt, int appTargetSdkVersion) {
        return deviceSdkInt >= MIN_SDK && appTargetSdkVersion >= MIN_SDK;
    }

    static boolean isDeclared(@Nullable String[] requestedPermissions) {
        if (requestedPermissions == null) {
            return false;
        }
        for (String permission : requestedPermissions) {
            if (PERMISSION.equals(permission)) {
                return true;
            }
        }
        return false;
    }

    /**
     * State to report instead of the runtime check, or null to use the real runtime state.
     * Not enforced: granted (INTERNET covers it). Enforced but undeclared: denied, since Android can
     * never grant an undeclared permission.
     */
    @Nullable
    static PermissionState stateOverride(boolean enforced, boolean declared) {
        if (!enforced) {
            return PermissionState.GRANTED;
        }
        if (!declared) {
            return PermissionState.DENIED;
        }
        return null;
    }

    /**
     * Aliases to hand to Capacitor's requestPermissions when localNetwork must not be requested.
     * No list (or an empty one) means every alias, so it becomes the other plugin aliases.
     * An empty result means only localNetwork was asked for.
     */
    static List<String> withoutLocalNetwork(@Nullable List<String> requested) {
        List<String> source = requested == null || requested.isEmpty() ? OTHER_ALIASES : requested;
        List<String> aliases = new ArrayList<>();
        for (String alias : source) {
            if (!ALIAS.equals(alias) && !aliases.contains(alias)) {
                aliases.add(alias);
            }
        }
        return aliases;
    }
}
