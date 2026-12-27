package android.net;

import app.anizero.mac.MacNetwork;

public class NetworkInfo {
    public boolean isConnected() {
        return MacNetwork.INSTANCE.isOnline();
    }

    public boolean isConnectedOrConnecting() {
        return isConnected();
    }

    public boolean isAvailable() {
        return isConnected();
    }

    public int getType() {
        return 1;
    }
}
