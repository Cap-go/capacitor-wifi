package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.getcapacitor.PermissionState;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class LocalNetworkPermissionPolicyTest {

    @Test
    public void isEnforced_requiresBothTargetSdkAndDeviceSdk37() {
        assertTrue(LocalNetworkPermissionPolicy.isEnforced(37, 37));
        assertTrue(LocalNetworkPermissionPolicy.isEnforced(38, 37));
        // App targeting 36 on an Android 17 device keeps INTERNET based local network access.
        assertFalse(LocalNetworkPermissionPolicy.isEnforced(37, 36));
        // App targeting 37 on an Android 16 device: permission does not exist yet.
        assertFalse(LocalNetworkPermissionPolicy.isEnforced(36, 37));
        assertFalse(LocalNetworkPermissionPolicy.isEnforced(35, 35));
    }

    @Test
    public void isDeclared_matchesManifestEntry() {
        assertTrue(
            LocalNetworkPermissionPolicy.isDeclared(
                new String[] { "android.permission.INTERNET", "android.permission.ACCESS_LOCAL_NETWORK" }
            )
        );
        assertFalse(LocalNetworkPermissionPolicy.isDeclared(new String[] { "android.permission.INTERNET" }));
        assertFalse(LocalNetworkPermissionPolicy.isDeclared(new String[0]));
        assertFalse(LocalNetworkPermissionPolicy.isDeclared(null));
    }

    @Test
    public void stateOverride_grantedWhenNotEnforced() {
        assertEquals(PermissionState.GRANTED, LocalNetworkPermissionPolicy.stateOverride(false, false));
        assertEquals(PermissionState.GRANTED, LocalNetworkPermissionPolicy.stateOverride(false, true));
    }

    @Test
    public void stateOverride_deniedWhenEnforcedButUndeclared() {
        assertEquals(PermissionState.DENIED, LocalNetworkPermissionPolicy.stateOverride(true, false));
    }

    @Test
    public void stateOverride_runtimeStateWhenEnforcedAndDeclared() {
        assertNull(LocalNetworkPermissionPolicy.stateOverride(true, true));
    }

    @Test
    public void withoutLocalNetwork_defaultsToOtherAliases() {
        assertEquals(Collections.singletonList("location"), LocalNetworkPermissionPolicy.withoutLocalNetwork(null));
        assertEquals(Collections.singletonList("location"), LocalNetworkPermissionPolicy.withoutLocalNetwork(Collections.emptyList()));
    }

    @Test
    public void withoutLocalNetwork_dropsOnlyLocalNetwork() {
        assertEquals(
            Collections.singletonList("location"),
            LocalNetworkPermissionPolicy.withoutLocalNetwork(Arrays.asList("location", "localNetwork"))
        );
        assertTrue(LocalNetworkPermissionPolicy.withoutLocalNetwork(Collections.singletonList("localNetwork")).isEmpty());
        // Unknown aliases are kept so Capacitor rejects them like any other plugin.
        assertEquals(
            Collections.singletonList("camera"),
            LocalNetworkPermissionPolicy.withoutLocalNetwork(Arrays.asList("camera", "localNetwork"))
        );
    }

    @Test
    public void otherAliases_matchPluginAnnotation() {
        List<String> declared = new java.util.ArrayList<>();
        CapacitorPlugin annotation = CapacitorWifiPlugin.class.getAnnotation(CapacitorPlugin.class);
        for (Permission permission : annotation.permissions()) {
            if (!LocalNetworkPermissionPolicy.ALIAS.equals(permission.alias())) {
                declared.add(permission.alias());
            }
        }
        assertEquals(declared, LocalNetworkPermissionPolicy.OTHER_ALIASES);
    }
}
