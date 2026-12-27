package android.net.wifi;

/** The Mac decides itself how fast its network is, and lets every message through. */
public class WifiManager {
    public static final int WIFI_MODE_FULL = 1;
    public static final int WIFI_MODE_FULL_HIGH_PERF = 3;
    public static final int WIFI_MODE_FULL_LOW_LATENCY = 4;

    public boolean isWifiEnabled() { return true; }
    public WifiInfo getConnectionInfo() { return null; }
    public WifiLock createWifiLock(int mode, String tag) { return new WifiLock(); }
    public MulticastLock createMulticastLock(String tag) { return new MulticastLock(); }

    public class WifiLock {
        private boolean held;
        public void acquire() { held = true; }
        public void release() { held = false; }
        public boolean isHeld() { return held; }
        public void setReferenceCounted(boolean counted) {}
    }

    public class MulticastLock {
        private boolean held;
        public void acquire() { held = true; }
        public void release() { held = false; }
        public boolean isHeld() { return held; }
        public void setReferenceCounted(boolean counted) {}
    }
}
