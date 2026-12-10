package ee.forgr.plugin.capacitor_wifi;

import java.util.ArrayDeque;

/**
 * Runs permission launches one at a time.
 *
 * Capacitor keeps a single FIFO of saved permission calls per plugin, and the AndroidX Activity result API can
 * deliver a later launch's already-granted result before an earlier launch's result. Capacitor then hands the
 * earlier call (the FIFO head) to the wrong permission callback. Launching the next request only after the
 * previous result has been consumed keeps the FIFO head and the delivered result in step.
 */
final class PermissionLaunchQueue {

    private final Object lock = new Object();
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private boolean inFlight;

    /**
     * Run {@code launch} now when no permission request is in flight, otherwise after every earlier launch has
     * been completed. {@code launch} must start exactly one permission request whose result ends in {@link #complete()}.
     */
    void enqueue(Runnable launch) {
        synchronized (lock) {
            pending.add(launch);
        }
        drain();
    }

    /** Mark the in-flight permission result as consumed and start the next queued launch, if any. */
    void complete() {
        synchronized (lock) {
            inFlight = false;
        }
        drain();
    }

    boolean isIdle() {
        synchronized (lock) {
            return !inFlight && pending.isEmpty();
        }
    }

    private void drain() {
        RuntimeException failure = null;
        while (true) {
            Runnable next;
            synchronized (lock) {
                if (inFlight || pending.isEmpty()) {
                    break;
                }
                next = pending.poll();
                inFlight = true;
            }
            try {
                next.run();
                break;
            } catch (RuntimeException e) {
                // The launch never started a request, so no result will release the slot: release it here.
                synchronized (lock) {
                    inFlight = false;
                }
                if (failure == null) {
                    failure = e;
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
