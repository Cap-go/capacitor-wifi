package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PermissionLaunchQueueTest {

    @Test
    public void firstLaunchRunsImmediately() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> log = new ArrayList<>();
        queue.enqueue(() -> log.add("A"));
        assertEquals(List.of("A"), log);
        assertFalse(queue.isIdle());
    }

    @Test
    public void secondLaunchWaitsUntilFirstResultIsConsumed() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> log = new ArrayList<>();
        queue.enqueue(() -> log.add("connect localNetwork"));
        queue.enqueue(() -> log.add("requestPermissions location"));
        assertEquals(List.of("connect localNetwork"), log);

        queue.complete();
        assertEquals(List.of("connect localNetwork", "requestPermissions location"), log);
        assertFalse(queue.isIdle());

        queue.complete();
        assertTrue(queue.isIdle());
    }

    @Test
    public void launchesRunInFifoOrderOneAtATime() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> log = new ArrayList<>();
        queue.enqueue(() -> log.add("A"));
        queue.enqueue(() -> log.add("B"));
        queue.enqueue(() -> log.add("C"));
        assertEquals(List.of("A"), log);
        queue.complete();
        assertEquals(List.of("A", "B"), log);
        queue.complete();
        assertEquals(List.of("A", "B", "C"), log);
    }

    @Test
    public void launchEnqueuedFromInsideAResultCallbackRunsAfterCompletion() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> log = new ArrayList<>();
        queue.enqueue(() -> log.add("A"));
        // A's result callback asks for another permission before it completes.
        queue.enqueue(() -> log.add("B from A callback"));
        assertEquals(List.of("A"), log);
        queue.complete();
        assertEquals(List.of("A", "B from A callback"), log);
    }

    @Test
    public void completeWhenIdleDoesNotStartAnythingOrLeaveTheQueueBusy() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        queue.complete();
        assertTrue(queue.isIdle());
        List<String> log = new ArrayList<>();
        queue.enqueue(() -> log.add("A"));
        assertEquals(List.of("A"), log);
    }

    @Test
    public void failedLaunchReleasesTheSlotAndLaterLaunchesStillRun() {
        PermissionLaunchQueue queue = new PermissionLaunchQueue();
        List<String> log = new ArrayList<>();
        IllegalStateException boom = new IllegalStateException("launch failed");
        queue.enqueue(() -> log.add("A"));
        queue.enqueue(() -> {
            throw boom;
        });
        queue.enqueue(() -> log.add("C"));
        try {
            queue.complete();
            fail("expected the launch failure to surface");
        } catch (IllegalStateException e) {
            assertSame(boom, e);
        }
        assertEquals(List.of("A", "C"), log);
        queue.complete();
        assertTrue(queue.isIdle());
    }
}
