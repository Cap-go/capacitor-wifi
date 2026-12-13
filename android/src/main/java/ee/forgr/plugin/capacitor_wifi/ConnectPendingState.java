package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.Nullable;
import java.util.concurrent.atomic.AtomicBoolean;

/** Pure helpers for pending {@code connect()} lifecycle (including cancellation). */
final class ConnectPendingState {

    static final String CONNECTION_CANCELLED_CODE = "CONNECTION_CANCELLED";

    private ConnectPendingState() {}

    static boolean hasPendingConnect(@Nullable Object activeConnectCall, @Nullable AtomicBoolean connectCompleted) {
        return activeConnectCall != null && connectCompleted != null && !connectCompleted.get();
    }

    static boolean shouldIgnoreLateEvent(ConnectAttemptGeneration tracker, int eventGeneration) {
        return !tracker.isCurrent(eventGeneration);
    }
}
