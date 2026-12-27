package android.os;

public final class SystemClock {
    private static final long START = System.nanoTime();

    public static long uptimeMillis() {
        return elapsedRealtime();
    }

    public static long elapsedRealtime() {
        return elapsedRealtimeNanos() / 1_000_000;
    }

    public static long elapsedRealtimeNanos() {
        return System.nanoTime() - START + 1_000_000_000L;
    }

    public static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
