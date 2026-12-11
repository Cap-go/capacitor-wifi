package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ConnectHandlerTasksTest {

    @Test
    public void handleOnDestroyCleanup_removesConnectTimeoutAndSsidVerifyRunnables() {
        RecordingRemover remover = new RecordingRemover();
        Runnable timeout = () -> {};
        Runnable verify = () -> {};

        ConnectHandlerTasks.removePendingCallbacks(remover, timeout, verify);

        assertEquals(2, remover.removed.size());
        assertTrue(remover.removed.contains(timeout));
        assertTrue(remover.removed.contains(verify));
    }

    @Test
    public void clearCallback_removesSingleRunnableAndReturnsNull() {
        RecordingRemover remover = new RecordingRemover();
        Runnable timeout = () -> {};

        Runnable cleared = ConnectHandlerTasks.clearCallback(remover, timeout);

        assertNull(cleared);
        assertEquals(1, remover.removed.size());
        assertEquals(timeout, remover.removed.get(0));
    }

    private static final class RecordingRemover implements ConnectHandlerTasks.CallbackRemover {

        final List<Runnable> removed = new ArrayList<>();

        @Override
        public void removeCallbacks(Runnable runnable) {
            removed.add(runnable);
        }
    }
}
