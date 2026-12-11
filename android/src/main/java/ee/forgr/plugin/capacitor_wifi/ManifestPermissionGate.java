package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Rejects a permission request whose Android permissions are missing from the merged manifest before it can take
 * the {@link PermissionLaunchQueue} slot.
 *
 * Capacitor's {@code Bridge.validatePermissions()} rejects such a call when the result arrives and returns false, so
 * the plugin's permission result callback never runs and the queue slot would never be released. Checking the
 * manifest up front, with the same rule and message as Capacitor, keeps a request that can only be rejected out of
 * the queue so later valid requests still launch.
 */
final class ManifestPermissionGate {

    interface Rejecter {
        void reject(@NonNull String message);
    }

    private ManifestPermissionGate() {}

    /**
     * Permissions from {@code needed} that are not in {@code declared}. Mirrors Capacitor's
     * {@code PermissionHelper.getUndefinedPermissions()}: when the manifest list is null or empty, every needed
     * permission counts as undefined.
     */
    @NonNull
    static List<String> undefinedPermissions(@NonNull String[] needed, @Nullable String[] declared) {
        Set<String> unique = new LinkedHashSet<>(Arrays.asList(needed));
        if (declared == null || declared.length == 0) {
            return new ArrayList<>(unique);
        }
        List<String> declaredList = Arrays.asList(declared);
        List<String> missing = new ArrayList<>();
        for (String permission : unique) {
            if (!declaredList.contains(permission)) {
                missing.add(permission);
            }
        }
        return missing;
    }

    /** Same text Capacitor's {@code Bridge.validatePermissions()} uses for this rejection. */
    @NonNull
    static String missingPermissionsMessage(@NonNull List<String> missing) {
        StringBuilder builder = new StringBuilder("Missing the following permissions in AndroidManifest.xml:\n");
        for (String permission : missing) {
            builder.append(permission).append('\n');
        }
        return builder.toString();
    }

    /**
     * Enqueue {@code launch} only when every needed permission is declared. Otherwise reject right away without
     * touching the queue and return false.
     */
    static boolean enqueueIfDeclared(
        @NonNull PermissionLaunchQueue queue,
        @NonNull String[] needed,
        @Nullable String[] declared,
        @NonNull Rejecter rejecter,
        @NonNull Runnable launch
    ) {
        List<String> missing = undefinedPermissions(needed, declared);
        if (!missing.isEmpty()) {
            rejecter.reject(missingPermissionsMessage(missing));
            return false;
        }
        queue.enqueue(launch);
        return true;
    }
}
