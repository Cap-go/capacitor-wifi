package ee.forgr.plugin.capacitor_wifi;

import androidx.annotation.Nullable;

/**
 * Removes pending connect {@link android.os.Handler} callbacks without tying tests to Android stubs.
 */
/** Connect {@link android.os.Handler} runnables torn down on plugin destroy. */
final class ConnectHandlerTasks {

    interface CallbackRemover {
        void removeCallbacks(Runnable runnable);
    }

    static void removePendingCallbacks(CallbackRemover remover, @Nullable Runnable connectTimeout, @Nullable Runnable ssidVerify) {
        if (connectTimeout != null) {
            remover.removeCallbacks(connectTimeout);
        }
        if (ssidVerify != null) {
            remover.removeCallbacks(ssidVerify);
        }
    }

    @Nullable
    static Runnable clearCallback(CallbackRemover remover, @Nullable Runnable runnable) {
        if (runnable != null) {
            remover.removeCallbacks(runnable);
        }
        return null;
    }

    private ConnectHandlerTasks() {}
}
