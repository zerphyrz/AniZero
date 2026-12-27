package android.os;

import app.anizero.mac.MacPower;

/** Keeps the Mac awake while a wake lock is held; nothing else here costs anything. */
public final class PowerManager {
    public static final int PARTIAL_WAKE_LOCK = 1;

    public final class WakeLock {
        private boolean held;

        public void setReferenceCounted(boolean value) {}

        public synchronized void acquire() {
            if (!held) MacPower.INSTANCE.hold(this);
            held = true;
        }

        public void acquire(long timeout) {
            acquire();
        }

        public synchronized void release() {
            if (held) MacPower.INSTANCE.release(this);
            held = false;
        }

        public synchronized boolean isHeld() {
            return held;
        }
    }

    public WakeLock newWakeLock(int level, String tag) {
        return new WakeLock();
    }

    public boolean isPowerSaveMode() {
        return MacPower.INSTANCE.isLowPowerMode();
    }

    public boolean isInteractive() {
        return true;
    }

    public boolean isIgnoringBatteryOptimizations(String packageName) {
        return true;
    }
}
