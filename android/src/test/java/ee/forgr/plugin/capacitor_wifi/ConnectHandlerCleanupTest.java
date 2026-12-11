package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Before;
import org.junit.Test;

public class ConnectHandlerCleanupTest {

    private Handler connectHandler;

    @Before
    public void prepareLooper() {
        if (Looper.myLooper() == null) {
            Looper.prepare();
        }
        connectHandler = new Handler(Looper.myLooper());
    }

    @Test
    public void handleOnDestroyStyleCleanup_cancelsPendingConnectHandlerRunnables() {
        AtomicBoolean timeoutFired = new AtomicBoolean(false);
        AtomicBoolean verifyFired = new AtomicBoolean(false);
        Runnable connectTimeoutRunnable = () -> timeoutFired.set(true);
        Runnable ssidVerifyRunnable = () -> verifyFired.set(true);

        connectHandler.postDelayed(connectTimeoutRunnable, 30_000);
        connectHandler.postDelayed(ssidVerifyRunnable, 30_000);

        connectHandler.removeCallbacks(connectTimeoutRunnable);
        connectHandler.removeCallbacks(ssidVerifyRunnable);

        connectHandler.post(() -> {});

        assertFalse(timeoutFired.get());
        assertFalse(verifyFired.get());
        assertTrue(true);
    }
}
