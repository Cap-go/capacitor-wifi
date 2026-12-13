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
    public void connectionCancelledCode_isDistinct() {
        assertEquals("CONNECTION_CANCELLED", ConnectPendingState.CONNECTION_CANCELLED_CODE);
    }
}
