package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.net.Network;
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
        Network pluginNetwork = network(1);
        connectivityManager.setProcessBound(pluginNetwork);
        assertEquals(PluginProcessNetworkBinding.BindResult.SUCCESS, binding.bind(connectivityManager, pluginNetwork));

        assertTrue(binding.unbindIfMatches(connectivityManager, pluginNetwork));

        assertEquals(1, connectivityManager.unbindCalls);
        assertNull(connectivityManager.processBound);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void unbindOnLost_skipsWhenExpectedNetworkDoesNotMatch() {
        Network pluginNetwork = network(1);
        Network otherNetwork = network(2);
        connectivityManager.setProcessBound(pluginNetwork);
        binding.bind(connectivityManager, pluginNetwork);

        assertFalse(binding.unbindIfMatches(connectivityManager, otherNetwork));

        assertEquals(0, connectivityManager.unbindCalls);
        assertEquals(pluginNetwork, binding.getBoundNetwork());
    }

    @Test
    public void unbindIfMatches_doesNotClobberUnrelatedProcessBinding() {
        Network pluginNetwork = network(1);
        Network foreignNetwork = network(9);
        connectivityManager.setProcessBound(pluginNetwork);
        binding.bind(connectivityManager, pluginNetwork);

        connectivityManager.setProcessBound(foreignNetwork);

        assertFalse(binding.unbindIfMatches(connectivityManager, pluginNetwork));

        assertEquals(0, connectivityManager.unbindCalls);
        assertEquals(foreignNetwork, connectivityManager.processBound);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void invalidateReplacementConnect_unbindsPreviousBinding() {
        Network first = network(3);
        connectivityManager.setProcessBound(first);
        binding.bind(connectivityManager, first);

        assertTrue(binding.unbindIfMatches(connectivityManager, null));
        assertEquals(1, connectivityManager.unbindCalls);
        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_returnsFalseWhenConnectivityManagerRejectsBind() {
        connectivityManager.bindSucceeds = false;
        Network pluginNetwork = network(4);

        assertEquals(PluginProcessNetworkBinding.BindResult.RETURNED_FALSE, binding.bind(connectivityManager, pluginNetwork));

        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_failureShouldRejectConnectAttempt() {
        connectivityManager.bindSucceeds = false;
        Network pluginNetwork = network(8);

        PluginProcessNetworkBinding.BindResult result = binding.bind(connectivityManager, pluginNetwork);

        assertEquals(PluginProcessNetworkBinding.BindResult.RETURNED_FALSE, result);
        assertNull(binding.getBoundNetwork());
        assertEquals(0, connectivityManager.unbindCalls);
    }

    @Test
    public void bind_returnsThrewWhenConnectivityManagerThrows() {
        connectivityManager.throwOnBind = true;
        Network pluginNetwork = network(5);

        assertEquals(PluginProcessNetworkBinding.BindResult.THREW, binding.bind(connectivityManager, pluginNetwork));

        assertNull(binding.getBoundNetwork());
    }

    @Test
    public void bind_replacesPreviousBindingBeforeAttachingNewNetwork() {
        Network first = network(6);
        Network second = network(7);
        connectivityManager.setProcessBound(first);
        binding.bind(connectivityManager, first);

        connectivityManager.setProcessBound(first);
        assertEquals(PluginProcessNetworkBinding.BindResult.SUCCESS, binding.bind(connectivityManager, second));

        assertEquals(1, connectivityManager.unbindCalls);
        assertEquals(second, connectivityManager.processBound);
        assertEquals(second, binding.getBoundNetwork());
    }

    private static Network network(long netHandle) {
        return Network.fromNetworkHandle(netHandle);
    }

    private static final class RecordingConnectivity implements PluginProcessNetworkBinding.ConnectivityBindingGateway {

        @Nullable
        Network processBound;

        boolean bindSucceeds = true;
        boolean throwOnBind = false;
        int unbindCalls = 0;

        void setProcessBound(@Nullable Network network) {
            processBound = network;
        }

        @Override
        public boolean bindProcessToNetwork(@Nullable Network network) {
            if (throwOnBind) {
                throw new RuntimeException("bind failed");
            }
            if (network == null) {
                unbindCalls++;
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
        public Network getBoundNetworkForProcess() {
            return processBound;
        }
    }
}
