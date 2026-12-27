package android.os;

public class HandlerThread extends Thread {
    private final Looper looper;

    public HandlerThread(String name) {
        super(name);
        looper = Looper.create(name);
    }

    public HandlerThread(String name, int priority) {
        this(name);
    }

    @Override
    public void run() {}

    public Looper getLooper() {
        return looper;
    }

    public boolean quit() {
        looper.quit();
        return true;
    }

    public boolean quitSafely() {
        looper.quitSafely();
        return true;
    }
}
