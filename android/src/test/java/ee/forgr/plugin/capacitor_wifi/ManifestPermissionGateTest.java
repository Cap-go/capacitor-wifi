package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ManifestPermissionGateTest {

    private static final String FINE = "android.permission.ACCESS_FINE_LOCATION";
    private static final String COARSE = "android.permission.ACCESS_COARSE_LOCATION";
    private static final String LOCAL_NETWORK = LocalNetworkPermissionPolicy.PERMISSION;

    @Test
    public void rejectedRequestForMissingManifestPermissionDoesNotBlockLaterValidRequest() {
        // Host app removed the location permissions from its merged manifest but declares ACCESS_LOCAL_NETWORK.
        String[] declared = { LOCAL_NETWORK };
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> launched = new ArrayList<>();
        List<String> rejections = new ArrayList<>();

        boolean locationQueued = ManifestPermissionGate.enqueueIfDeclared(
            queue,
            new String[] { FINE, COARSE },
            declared,
            rejections::add,
            () -> launched.add("location")
        );

        assertFalse(locationQueued);
        assertEquals(List.of("Missing the following permissions in AndroidManifest.xml:\n" + FINE + "\n" + COARSE + "\n"), rejections);
        assertTrue("a rejected request must not hold the in-flight slot", queue.isIdle());

        boolean localNetworkQueued = ManifestPermissionGate.enqueueIfDeclared(
            queue,
            new String[] { LOCAL_NETWORK },
            declared,
            rejections::add,
            () -> launched.add("localNetwork")
        );

        assertTrue(localNetworkQueued);
        assertEquals("the later valid localNetwork request launches right away", List.of("localNetwork"), launched);
        assertEquals(1, rejections.size());
        queue.complete();
        assertTrue(queue.isIdle());
    }

    @Test
    public void declaredRequestStillWaitsForTheInFlightOne() {
        String[] declared = { FINE, COARSE, LOCAL_NETWORK };
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> launched = new ArrayList<>();
        List<String> rejections = new ArrayList<>();

        ManifestPermissionGate.enqueueIfDeclared(queue, new String[] { LOCAL_NETWORK }, declared, rejections::add, () ->
            launched.add("localNetwork")
        );
        ManifestPermissionGate.enqueueIfDeclared(queue, new String[] { FINE, COARSE }, declared, rejections::add, () ->
            launched.add("location")
        );

        assertEquals(List.of("localNetwork"), launched);
        queue.complete();
        assertEquals(List.of("localNetwork", "location"), launched);
        assertTrue(rejections.isEmpty());
    }

    @Test
    public void partiallyDeclaredRequestIsRejectedWithOnlyTheMissingPermissions() {
        assertEquals(List.of(COARSE), ManifestPermissionGate.undefinedPermissions(new String[] { FINE, COARSE }, new String[] { FINE }));
    }

    @Test
    public void nullOrEmptyManifestTreatsEveryPermissionAsMissingLikeCapacitor() {
        assertEquals(List.of(LOCAL_NETWORK), ManifestPermissionGate.undefinedPermissions(new String[] { LOCAL_NETWORK }, null));
        assertEquals(List.of(LOCAL_NETWORK), ManifestPermissionGate.undefinedPermissions(new String[] { LOCAL_NETWORK }, new String[0]));
    }
}
