package android.app;

import java.lang.management.ManagementFactory;

public class ActivityManager {
    public static class MemoryInfo {
        public long availMem;
        public long totalMem;
        public long threshold;
        public boolean lowMemory;
    }

    public void getMemoryInfo(MemoryInfo info) {
        var system = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        info.totalMem = system.getTotalMemorySize();
        info.availMem = system.getFreeMemorySize();
    }

    public boolean isLowRamDevice() { return false; }
    public int getMemoryClass() { return 512; }
}
