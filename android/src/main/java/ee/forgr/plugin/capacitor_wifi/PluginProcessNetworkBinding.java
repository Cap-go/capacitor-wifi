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
        Object getBoundNetworkForProcess();

        boolean bindProcessToNetwork(@Nullable Object network);
    }

    enum BindResult {
        SUCCESS,
        RETURNED_FALSE,
        THREW,
        /** The owning connect attempt was retired before the native bind; nothing was written. */
        NOT_CURRENT
    }

    interface OwnerCheck {
        boolean isCurrent();
    }

    @Nullable
    private Object boundNetwork;

    private final Object lock = new Object();

    static ConnectivityBindingGateway asGateway(final ConnectivityManager connectivityManager) {
        return new ConnectivityBindingGateway() {
            @Override
            public Object getBoundNetworkForProcess() {
                return connectivityManager.getBoundNetworkForProcess();
            }

            @Override
            public boolean bindProcessToNetwork(@Nullable Object network) {
                return connectivityManager.bindProcessToNetwork((Network) network);
            }
        };
    }

    @Nullable
    Object getBoundNetwork() {
        synchronized (lock) {
            return boundNetwork;
        }
    }

    BindResult bind(ConnectivityBindingGateway connectivityManager, Object network) {
        return bind(connectivityManager, network, null);
    }

    /**
     * Binds only while {@code owner} is still current. Retirement must go through {@link #retire(Runnable)}
     * so the ownership check and the native bind cannot interleave with teardown.
     */
    BindResult bind(ConnectivityBindingGateway connectivityManager, Object network, @Nullable OwnerCheck owner) {
        synchronized (lock) {
            if (owner != null && !owner.isCurrent()) {
                return BindResult.NOT_CURRENT;
            }
            try {
                unbindIfMatchesLocked(connectivityManager, null);
                boolean bound = connectivityManager.bindProcessToNetwork(network);
                if (bound) {
                    boundNetwork = network;
                    return BindResult.SUCCESS;
                }
                return BindResult.RETURNED_FALSE;
            } catch (RuntimeException e) {
                Object processBound = connectivityManager.getBoundNetworkForProcess();
                if (network != null && processBound != null && network.equals(processBound)) {
                    // The native bind landed before throwing: own it, then try to roll it back.
                    boundNetwork = network;
                    try {
                        unbindIfMatchesLocked(connectivityManager, network);
                    } catch (RuntimeException ignored) {
                        // rollback failed; keep ownership so a later unbind can retry
                    }
                }
                return BindResult.THREW;
            }
        }
    }

    BindResult bind(ConnectivityManager connectivityManager, Network network, @Nullable OwnerCheck owner) {
        return bind(asGateway(connectivityManager), network, owner);
    }

    /** Runs a retirement step (e.g. generation invalidation) serialized with {@link #bind}. */
    void retire(Runnable retirement) {
        synchronized (lock) {
            retirement.run();
        }
    }

    /**
     * Unbinds only when the process is still bound to the plugin-owned network.
     *
     * @param expected when non-null, unbind only if the plugin bound that network
     * @return true when {@link ConnectivityManager#bindProcessToNetwork(null)} was called
     */
    boolean unbindIfMatches(ConnectivityBindingGateway connectivityManager, @Nullable Object expected) {
        synchronized (lock) {
            return unbindIfMatchesLocked(connectivityManager, expected);
        }
    }

    boolean unbindIfMatches(ConnectivityManager connectivityManager, @Nullable Network expected) {
        return unbindIfMatches(asGateway(connectivityManager), expected);
    }

    private boolean unbindIfMatchesLocked(ConnectivityBindingGateway connectivityManager, @Nullable Object expected) {
        if (boundNetwork == null) {
            return false;
        }
        if (expected != null && !boundNetwork.equals(expected)) {
            return false;
        }
        Object processBound = connectivityManager.getBoundNetworkForProcess();
        if (processBound == null || !boundNetwork.equals(processBound)) {
            boundNetwork = null;
            return false;
        }
        boolean cleared;
        try {
            cleared = connectivityManager.bindProcessToNetwork(null);
        } catch (RuntimeException e) {
            cleared = false;
        }
        if (!cleared) {
            Object stillBound = connectivityManager.getBoundNetworkForProcess();
            if (stillBound != null && boundNetwork.equals(stillBound)) {
                // Keep ownership so a later disconnect/onLost can retry the unbind.
                return false;
            }
        }
        boundNetwork = null;
        return true;
    }
}
