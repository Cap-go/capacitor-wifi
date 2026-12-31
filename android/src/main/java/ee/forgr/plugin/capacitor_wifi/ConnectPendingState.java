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

    /** True when the call with {@code callbackId} still owns the active, uncompleted connect reservation. */
    static boolean ownsReservation(
        @Nullable String callbackId,
        @Nullable String activeCallbackId,
        @Nullable AtomicBoolean connectCompleted
    ) {
        return callbackId != null && callbackId.equals(activeCallbackId) && connectCompleted != null && !connectCompleted.get();
    }

    /**
     * True when {@code cancelConnect()} must unbind process routing: only a binding that the cancelled attempt
     * installed itself is released, never one left by an earlier successful connect.
     */
    static boolean shouldReleaseBindingOnCancel(boolean hasBoundNetwork, int boundNetworkGeneration, int cancelledGeneration) {
        return hasBoundNetwork && boundNetworkGeneration == cancelledGeneration;
    }

    static boolean shouldIgnoreLateEvent(ConnectAttemptGeneration tracker, int eventGeneration) {
        return !tracker.isCurrent(eventGeneration);
    }
}
