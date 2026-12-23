package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

public class ConnectPendingStateTest {

    @Test
    public void hasPendingConnect_trueWhenCallActiveAndNotCompleted() {
        Object activeCall = new Object();
        AtomicBoolean completed = new AtomicBoolean(false);
        assertTrue(ConnectPendingState.hasPendingConnect(activeCall, completed));
    }

    @Test
    public void hasPendingConnect_falseWhenCompletedOrNoCall() {
        Object activeCall = new Object();
        AtomicBoolean completed = new AtomicBoolean(true);
        assertFalse(ConnectPendingState.hasPendingConnect(activeCall, completed));
        assertFalse(ConnectPendingState.hasPendingConnect(null, completed));
        assertFalse(ConnectPendingState.hasPendingConnect(activeCall, null));
    }

    @Test
    public void shouldIgnoreLateEvent_afterCancelInvalidatesGeneration() {
        ConnectAttemptGeneration tracker = new ConnectAttemptGeneration();
        int attempt = tracker.beginAttempt();
        assertFalse(ConnectPendingState.shouldIgnoreLateEvent(tracker, attempt));

        tracker.invalidateMonitoring();
        assertTrue(ConnectPendingState.shouldIgnoreLateEvent(tracker, attempt));

        int next = tracker.beginAttempt();
        assertFalse(ConnectPendingState.shouldIgnoreLateEvent(tracker, next));
        assertTrue(ConnectPendingState.shouldIgnoreLateEvent(tracker, attempt));
    }

    @Test
    public void ownsReservation_onlyForTheActiveUncompletedCall() {
        AtomicBoolean completed = new AtomicBoolean(false);
        assertTrue(ConnectPendingState.ownsReservation("call-a", "call-a", completed));
        assertFalse(ConnectPendingState.ownsReservation("call-a", "call-b", completed));
        assertFalse(ConnectPendingState.ownsReservation("call-a", null, completed));
        assertFalse(ConnectPendingState.ownsReservation(null, null, completed));
        assertFalse(ConnectPendingState.ownsReservation("call-a", "call-a", null));
        completed.set(true);
        assertFalse(ConnectPendingState.ownsReservation("call-a", "call-a", completed));
    }

    @Test
    public void ownsReservation_cancelledQueuedLegacyLaunchDoesNotResume() {
        // cancelConnect() clears the active call and completion flag: a queued launch for it must not resume.
        assertFalse(ConnectPendingState.ownsReservation("queued-call", null, null));
        // A newer connect() now holds the slot under another callback id.
        assertFalse(ConnectPendingState.ownsReservation("queued-call", "newer-call", new AtomicBoolean(false)));
    }

    @Test
    public void shouldReleaseBindingOnCancel_onlyWhenCancelledAttemptInstalledIt() {
        assertTrue(ConnectPendingState.shouldReleaseBindingOnCancel(true, 7, 7));
        // Binding left by an earlier successful connect must survive cancelling a newer attempt.
        assertFalse(ConnectPendingState.shouldReleaseBindingOnCancel(true, 3, 7));
        assertFalse(ConnectPendingState.shouldReleaseBindingOnCancel(false, -1, 7));
        assertFalse(ConnectPendingState.shouldReleaseBindingOnCancel(false, 7, 7));
    }

    @Test
    public void cancelInvalidatesGenerationBeforeBinding_lateOnAvailableIsIgnored() {
        ConnectAttemptGeneration tracker = new ConnectAttemptGeneration();
        int attempt = tracker.beginAttempt();
        // cancelConnect(): capture generation, then invalidate before touching the routing lock.
        int cancelled = tracker.current();
        tracker.invalidateMonitoring();
        assertEquals(attempt, cancelled);
        // onAvailable() re-checks under the routing lock and must not bind.
        assertTrue(ConnectPendingState.shouldIgnoreLateEvent(tracker, attempt));
    }

    @Test
    public void connectionCancelledCode_isDistinct() {
        assertEquals("CONNECTION_CANCELLED", ConnectPendingState.CONNECTION_CANCELLED_CODE);
    }
}
