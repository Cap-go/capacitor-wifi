package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ConnectAttemptGenerationTest {

    @Test
    public void invalidateMonitoring_retiresPriorCallbackGeneration() {
        ConnectAttemptGeneration tracker = new ConnectAttemptGeneration();
        int priorAttempt = tracker.beginAttempt();
        assertTrue(tracker.isCurrent(priorAttempt));

        tracker.invalidateMonitoring();
        assertFalse(tracker.isCurrent(priorAttempt));

        int nextAttempt = tracker.beginAttempt();
        assertTrue(tracker.isCurrent(nextAttempt));
        assertFalse(tracker.isCurrent(priorAttempt));
    }

    @Test
    public void reserveThenBegin_onlyLatestGenerationCompletes() {
        ConnectAttemptGeneration tracker = new ConnectAttemptGeneration();
        int reserved = tracker.invalidateMonitoring();
        int active = tracker.beginAttempt();
        assertFalse(tracker.isCurrent(reserved));
        assertTrue(tracker.isCurrent(active));
        tracker.invalidateMonitoring();
        assertFalse(tracker.isCurrent(active));
    }

    @Test
    public void currentReflectsLastInvalidateOrBegin() {
        ConnectAttemptGeneration tracker = new ConnectAttemptGeneration();
        int first = tracker.beginAttempt();
        int invalidated = tracker.invalidateMonitoring();
        int second = tracker.beginAttempt();
        assertEquals(tracker.current(), second);
        assertFalse(tracker.isCurrent(first));
        assertFalse(tracker.isCurrent(invalidated));
        assertTrue(tracker.isCurrent(second));
    }
}
