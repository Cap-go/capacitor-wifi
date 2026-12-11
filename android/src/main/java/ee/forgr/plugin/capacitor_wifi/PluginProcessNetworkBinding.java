package ee.forgr.plugin.capacitor_wifi;

import android.net.ConnectivityManager;
import android.net.Network;
import androidx.annotation.Nullable;

/**
 * Tracks {@link ConnectivityManager#bindProcessToNetwork(Network)} for plugin connect flows and unbinds safely.
 */
final class PluginProcessNetworkBinding {

    interface ConnectivityBindingGateway {
        @Nullable
        Network getBoundNetworkForProcess();

        boolean bindProcessToNetwork(@Nullable Network network);
    }

    enum BindResult {
        SUCCESS,
        RETURNED_FALSE,
        THREW
    }

    @Nullable
    private Network boundNetwork;

    private final Object lock = new Object();

    static ConnectivityBindingGateway asGateway(final ConnectivityManager connectivityManager) {
        return new ConnectivityBindingGateway() {
            @Override
            public Network getBoundNetworkForProcess() {
                return connectivityManager.getBoundNetworkForProcess();
            }

            @Override
            public boolean bindProcessToNetwork(@Nullable Network network) {
                return connectivityManager.bindProcessToNetwork(network);
            }
        };
    }

    @Nullable
    Network getBoundNetwork() {
        synchronized (lock) {
            return boundNetwork;
        }
    }

    BindResult bind(ConnectivityBindingGateway connectivityManager, Network network) {
        synchronized (lock) {
            unbindIfMatchesLocked(connectivityManager, null);
            try {
                boolean bound = connectivityManager.bindProcessToNetwork(network);
                if (bound) {
                    boundNetwork = network;
                    return BindResult.SUCCESS;
                }
                return BindResult.RETURNED_FALSE;
            } catch (RuntimeException e) {
                return BindResult.THREW;
            }
        }
    }

    BindResult bind(ConnectivityManager connectivityManager, Network network) {
        return bind(asGateway(connectivityManager), network);
    }

    /**
     * Unbinds only when the process is still bound to the plugin-owned network.
     *
     * @param expected when non-null, unbind only if the plugin bound that network
     * @return true when {@link ConnectivityManager#bindProcessToNetwork(null)} was called
     */
    boolean unbindIfMatches(ConnectivityBindingGateway connectivityManager, @Nullable Network expected) {
        synchronized (lock) {
            return unbindIfMatchesLocked(connectivityManager, expected);
        }
    }

    boolean unbindIfMatches(ConnectivityManager connectivityManager, @Nullable Network expected) {
        return unbindIfMatches(asGateway(connectivityManager), expected);
    }

    private boolean unbindIfMatchesLocked(ConnectivityBindingGateway connectivityManager, @Nullable Network expected) {
        if (boundNetwork == null) {
            return false;
        }
        if (expected != null && !boundNetwork.equals(expected)) {
            return false;
        }
        Network processBound = connectivityManager.getBoundNetworkForProcess();
        if (processBound == null || !boundNetwork.equals(processBound)) {
            boundNetwork = null;
            return false;
        }
        connectivityManager.bindProcessToNetwork(null);
        boundNetwork = null;
        return true;
    }
}
