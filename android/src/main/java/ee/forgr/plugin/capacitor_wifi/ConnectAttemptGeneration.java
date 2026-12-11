package ee.forgr.plugin.capacitor_wifi;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks connect attempt generations so stale {@code NetworkCallback} instances stop acting
 * after monitoring is invalidated (for example while localNetwork permission is pending).
 */
final class ConnectAttemptGeneration {

    private final AtomicInteger generation = new AtomicInteger(0);

    int invalidateMonitoring() {
        return generation.incrementAndGet();
    }

    int beginAttempt() {
        return generation.incrementAndGet();
    }

    int current() {
        return generation.get();
    }

    boolean isCurrent(int value) {
        return value == generation.get();
    }
}
