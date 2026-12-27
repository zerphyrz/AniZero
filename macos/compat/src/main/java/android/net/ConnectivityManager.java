package android.net;

import app.anizero.mac.MacNetwork;

public class ConnectivityManager {
    public static final ConnectivityManager INSTANCE = new ConnectivityManager();
    public static final int TYPE_MOBILE = 0;
    public static final int TYPE_WIFI = 1;

    public static class NetworkCallback {
        public void onAvailable(Network network) {}

        public void onLost(Network network) {}

        public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {}
    }

    public Network getActiveNetwork() {
        return MacNetwork.INSTANCE.isOnline() ? Network.DEFAULT : null;
    }

    public NetworkInfo getActiveNetworkInfo() {
        return new NetworkInfo();
    }

    public NetworkCapabilities getNetworkCapabilities(Network network) {
        return network == null ? null : new NetworkCapabilities();
    }

    public boolean isActiveNetworkMetered() {
        return false;
    }

    public void registerNetworkCallback(NetworkRequest request, NetworkCallback callback) {
        MacNetwork.INSTANCE.watch(callback, online -> {
            if (online) {
                callback.onAvailable(Network.DEFAULT);
                callback.onCapabilitiesChanged(Network.DEFAULT, new NetworkCapabilities());
            } else {
                callback.onLost(Network.DEFAULT);
            }
            return kotlin.Unit.INSTANCE;
        });
    }

    public void registerDefaultNetworkCallback(NetworkCallback callback) {
        registerNetworkCallback(null, callback);
    }

    public void unregisterNetworkCallback(NetworkCallback callback) {
        MacNetwork.INSTANCE.unwatch(callback);
    }
}
