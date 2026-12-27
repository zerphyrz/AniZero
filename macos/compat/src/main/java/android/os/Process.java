package android.os;

public class Process {
    public static final int THREAD_PRIORITY_DEFAULT = 0;
    public static final int THREAD_PRIORITY_BACKGROUND = 10;
    public static final int THREAD_PRIORITY_LOWEST = 19;

    public static int myPid() {
        return (int) ProcessHandle.current().pid();
    }

    public static int myUid() {
        return 501;
    }

    public static long getStartElapsedRealtime() {
        long age = java.time.Duration.between(
            ProcessHandle.current().info().startInstant().orElseGet(java.time.Instant::now),
            java.time.Instant.now()
        ).toMillis();
        return SystemClock.elapsedRealtime() - age;
    }

    public static void setThreadPriority(int priority) {}

    public static void killProcess(int pid) {
        if (pid == myPid()) System.exit(0);
    }
}
