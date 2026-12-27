package android.os;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/** A thread that runs what is posted to it. The main one is the thread that draws the window. */
public class Looper {
    private static final Looper MAIN = new Looper(null);

    /** Null on the main looper. */
    final ScheduledExecutorService executor;
    volatile Thread thread;

    Looper(ScheduledExecutorService executor) {
        this.executor = executor;
    }

    static Looper create(String name) {
        Looper[] looper = new Looper[1];
        ScheduledExecutorService service = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, name);
            thread.setDaemon(true);
            looper[0].thread = thread;
            return thread;
        });
        looper[0] = new Looper(service);
        return looper[0];
    }

    public static Looper getMainLooper() {
        return MAIN;
    }

    public static Looper myLooper() {
        return MAIN.isCurrentThread() ? MAIN : null;
    }

    public static void prepare() {}

    public static void loop() {}

    public boolean isCurrentThread() {
        return executor == null ? java.awt.EventQueue.isDispatchThread() : Thread.currentThread() == thread;
    }

    public Thread getThread() {
        return executor == null && isCurrentThread() ? Thread.currentThread() : thread;
    }

    public void quit() {
        if (executor != null) executor.shutdownNow();
    }

    public void quitSafely() {
        if (executor != null) executor.shutdown();
    }
}
