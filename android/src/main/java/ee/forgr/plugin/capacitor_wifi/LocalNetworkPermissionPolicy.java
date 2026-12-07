package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.Nullable;
import com.getcapacitor.PermissionState;
import java.util.ArrayList;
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

    static boolean hasValidAlias(@Nullable List<String> requested, List<String> pluginAliases) {
        if (requested == null || requested.isEmpty()) {
            return true;
        }
        for (String alias : requested) {
            if (pluginAliases.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    /** Plugin aliases to hand to the Capacitor permission launcher, with localNetwork removed. */
    static List<String> aliasesWithoutLocalNetwork(@Nullable List<String> requested, List<String> pluginAliases) {
        List<String> aliases = new ArrayList<>();
        boolean requestAll = requested == null || requested.isEmpty();
        for (String alias : pluginAliases) {
            if (ALIAS.equals(alias)) {
                continue;
            }
            if (requestAll || requested.contains(alias)) {
                aliases.add(alias);
            }
        }
        return aliases;
    }
}
