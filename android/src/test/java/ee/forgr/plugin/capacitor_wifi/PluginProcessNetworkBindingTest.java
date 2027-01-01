package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.Nullable;
import org.junit.Before;
import org.junit.Test;

public class PluginProcessNetworkBindingTest {

    private final PluginProcessNetworkBinding binding = new PluginProcessNetworkBinding();
    private RecordingConnectivity connectivityManager;

    @Before
    public void setUp() {
        connectivityManager = new RecordingConnectivity();
    }

    @Test
    public void unbindOnLost_unbindsWhenProcessStillBoundToPluginNetwork() {
        String pluginNetwork = "net-1";
        connectivityManager.setProcessBound(pluginNetwork);
        assertEquals(PluginProcessNetworkBinding.BindResult.SUCCESS, binding.bind(connectivityManager, pluginNetwork));
        assertEquals(pluginNetwork, binding.getBoundNetwork());

        assertTrue(binding.unbindIfMatches(connectivityManager, pluginNetwork));

        assertEquals(1, connectivityManager.unbindCalls);
        assertNull(connectivityManager.processBound);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void unbindOnLost_skipsWhenExpectedNetworkDoesNotMatch() {
        String pluginNetwork = "net-1";
        String otherNetwork = "net-2";
        connectivityManager.setProcessBound(pluginNetwork);
        binding.bind(connectivityManager, pluginNetwork);
        assertEquals(pluginNetwork, binding.getBoundNetwork());

        assertFalse(binding.unbindIfMatches(connectivityManager, otherNetwork));

        assertEquals(0, connectivityManager.unbindCalls);
        assertEquals(pluginNetwork, connectivityManager.processBound);
        assertTrue(binding.unbindIfMatches(connectivityManager, pluginNetwork));
    }

    @Test
    public void unbindIfMatches_doesNotClobberUnrelatedProcessBinding() {
        String pluginNetwork = "net-1";
        String foreignNetwork = "net-9";
        connectivityManager.setProcessBound(pluginNetwork);
        binding.bind(connectivityManager, pluginNetwork);
        assertEquals(pluginNetwork, binding.getBoundNetwork());

        connectivityManager.setProcessBound(foreignNetwork);

        assertFalse(binding.unbindIfMatches(connectivityManager, pluginNetwork));

        assertEquals(0, connectivityManager.unbindCalls);
        assertEquals(foreignNetwork, connectivityManager.processBound);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void invalidateReplacementConnect_unbindsPreviousBinding() {
        String first = "net-3";
        connectivityManager.setProcessBound(first);
        binding.bind(connectivityManager, first);
        assertEquals(first, binding.getBoundNetwork());

        assertTrue(binding.unbindIfMatches(connectivityManager, null));
        assertEquals(1, connectivityManager.unbindCalls);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_returnsFalseWhenConnectivityManagerRejectsBind() {
        connectivityManager.bindSucceeds = false;
        String pluginNetwork = "net-4";

        assertEquals(PluginProcessNetworkBinding.BindResult.RETURNED_FALSE, binding.bind(connectivityManager, pluginNetwork));

        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_failureShouldRejectConnectAttempt() {
        connectivityManager.bindSucceeds = false;
        String pluginNetwork = "net-8";

        PluginProcessNetworkBinding.BindResult result = binding.bind(connectivityManager, pluginNetwork);

        assertEquals(PluginProcessNetworkBinding.BindResult.RETURNED_FALSE, result);
        assertNull(binding.getBoundNetwork());
        assertEquals(0, connectivityManager.unbindCalls);
    }

    @Test
    public void bind_returnsThrewWhenConnectivityManagerThrows() {
        connectivityManager.throwOnBind = true;
        String pluginNetwork = "net-5";

        assertEquals(PluginProcessNetworkBinding.BindResult.THREW, binding.bind(connectivityManager, pluginNetwork));

        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_rollsBackNativeBindingWhenBindThrowsAfterInstall() {
        String pluginNetwork = "net-10";
        connectivityManager.throwAfterInstallingBind = true;

        assertEquals(PluginProcessNetworkBinding.BindResult.THREW, binding.bind(connectivityManager, pluginNetwork));

        assertNull(binding.getBoundNetwork());
        assertNull(connectivityManager.processBound);
        assertEquals(1, connectivityManager.unbindCalls);
    }

    @Test
    public void bind_replacesPreviousBindingBeforeAttachingNewNetwork() {
        String first = "net-6";
        String second = "net-7";
        connectivityManager.setProcessBound(first);
        binding.bind(connectivityManager, first);
        assertEquals(first, binding.getBoundNetwork());

        connectivityManager.setProcessBound(first);
        assertEquals(PluginProcessNetworkBinding.BindResult.SUCCESS, binding.bind(connectivityManager, second));
        assertEquals(second, binding.getBoundNetwork());

        assertEquals(1, connectivityManager.unbindCalls);
        assertEquals(second, connectivityManager.processBound);
    }

    @Test
    public void unbindIfMatches_keepsOwnershipWhenNativeUnbindFails() {
        String pluginNetwork = "net-11";
        binding.bind(connectivityManager, pluginNetwork);
        connectivityManager.unbindSucceeds = false;

        assertFalse(binding.unbindIfMatches(connectivityManager, null));
        assertEquals(pluginNetwork, binding.getBoundNetwork());
        assertEquals(pluginNetwork, connectivityManager.processBound);

        connectivityManager.unbindSucceeds = true;
        assertTrue(binding.unbindIfMatches(connectivityManager, null));
        assertNull(binding.getBoundNetwork());
        assertNull(connectivityManager.processBound);
    }

    @Test
    public void bind_keepsOwnershipWhenRollbackUnbindFails() {
        String pluginNetwork = "net-12";
        connectivityManager.throwAfterInstallingBind = true;
        connectivityManager.unbindSucceeds = false;

        assertEquals(PluginProcessNetworkBinding.BindResult.THREW, binding.bind(connectivityManager, pluginNetwork));
        assertEquals(pluginNetwork, binding.getBoundNetwork());

        connectivityManager.unbindSucceeds = true;
        assertTrue(binding.unbindIfMatches(connectivityManager, null));
        assertNull(connectivityManager.processBound);
    }

    @Test
    public void bind_skipsNativeWriteWhenOwnerRetired() {
        String appNetwork = "app-net";
        connectivityManager.setProcessBound(appNetwork);

        assertEquals(PluginProcessNetworkBinding.BindResult.NOT_CURRENT, binding.bind(connectivityManager, "stale-net", () -> false));

        assertEquals(appNetwork, connectivityManager.processBound);
        assertNull(binding.getBoundNetwork());
        assertEquals(0, connectivityManager.unbindCalls);
    }

    @Test
    public void retire_serializesWithBindOwnershipCheck() {
        final boolean[] current = { true };
        binding.retire(() -> current[0] = false);

        assertEquals(PluginProcessNetworkBinding.BindResult.NOT_CURRENT, binding.bind(connectivityManager, "net-13", () -> current[0]));
        assertNull(connectivityManager.processBound);
    }

    private static final class RecordingConnectivity implements PluginProcessNetworkBinding.ConnectivityBindingGateway {

        @Nullable
        Object processBound;

        boolean bindSucceeds = true;
        boolean unbindSucceeds = true;
        boolean throwOnBind = false;
        boolean throwAfterInstallingBind = false;
        int unbindCalls = 0;

        void setProcessBound(@Nullable Object network) {
            processBound = network;
        }

        @Override
        public boolean bindProcessToNetwork(@Nullable Object network) {
            if (throwOnBind) {
                throw new RuntimeException("bind failed");
            }
            if (throwAfterInstallingBind && network != null) {
                processBound = network;
                throw new RuntimeException("bind failed after native install");
            }
            if (network == null) {
                unbindCalls++;
                if (!unbindSucceeds) {
                    return false;
                }
                processBound = null;
                return true;
            }
            if (!bindSucceeds) {
                return false;
            }
            processBound = network;
            return true;
        }

        @Override
        public Object getBoundNetworkForProcess() {
            return processBound;
        }
    }
}
