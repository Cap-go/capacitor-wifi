package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.getcapacitor.PermissionState;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class LocalNetworkPermissionPolicyTest {

    private static final List<String> PLUGIN_ALIASES = Arrays.asList("location", "localNetwork");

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
    public void aliasesWithoutLocalNetwork_dropsLocalNetwork() {
        assertEquals(Collections.singletonList("location"), LocalNetworkPermissionPolicy.aliasesWithoutLocalNetwork(null, PLUGIN_ALIASES));
        assertEquals(
            Collections.singletonList("location"),
            LocalNetworkPermissionPolicy.aliasesWithoutLocalNetwork(Collections.emptyList(), PLUGIN_ALIASES)
        );
        assertEquals(
            Collections.singletonList("location"),
            LocalNetworkPermissionPolicy.aliasesWithoutLocalNetwork(Arrays.asList("location", "localNetwork"), PLUGIN_ALIASES)
        );
        assertTrue(
            LocalNetworkPermissionPolicy.aliasesWithoutLocalNetwork(Collections.singletonList("localNetwork"), PLUGIN_ALIASES).isEmpty()
        );
    }

    @Test
    public void hasValidAlias_rejectsUnknownAliasesOnly() {
        assertTrue(LocalNetworkPermissionPolicy.hasValidAlias(null, PLUGIN_ALIASES));
        assertTrue(LocalNetworkPermissionPolicy.hasValidAlias(Collections.singletonList("localNetwork"), PLUGIN_ALIASES));
        assertFalse(LocalNetworkPermissionPolicy.hasValidAlias(Collections.singletonList("camera"), PLUGIN_ALIASES));
    }
}
