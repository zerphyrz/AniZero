package android.os;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

public class Handler {
    public interface Callback {
        boolean handleMessage(Message msg);
    }

    private static final Looper TIMER = Looper.create("Handler timer");

    private final Looper looper;
    private final Callback callback;
    private final ConcurrentLinkedQueue<Entry> pending = new ConcurrentLinkedQueue<>();

    private static final class Entry {
        final Runnable runnable;
        final Object token;
        final Message message;
        volatile boolean removed;

        Entry(Runnable runnable, Object token, Message message) {
            this.runnable = runnable;
            this.token = token;
            this.message = message;
        }
    }

    public Handler() {
        this(Looper.getMainLooper(), null);
    }

    public Handler(Callback callback) {
        this(Looper.getMainLooper(), callback);
    }

    public Handler(Looper looper) {
        this(looper, null);
    }

    public Handler(Looper looper, Callback callback) {
        this.looper = looper;
        this.callback = callback;
    }

    public static Handler createAsync(Looper looper) {
        return new Handler(looper);
    }

    public final Looper getLooper() {
        return looper;
    }

    public void handleMessage(Message msg) {}

    public void dispatchMessage(Message msg) {
        if (msg.callback != null) {
            msg.callback.run();
        } else if (callback == null || !callback.handleMessage(msg)) {
            handleMessage(msg);
        }
    }

    private boolean enqueue(Entry entry, long delayMillis) {
        pending.add(entry);
        Runnable run = () -> {
            if (pending.remove(entry) && !entry.removed) entry.runnable.run();
        };
        if (looper.executor != null) {
            if (looper.executor.isShutdown()) return false;
            looper.executor.schedule(run, Math.max(0, delayMillis), TimeUnit.MILLISECONDS);
        } else if (delayMillis <= 0) {
            java.awt.EventQueue.invokeLater(run);
        } else {
            TIMER.executor.schedule(() -> java.awt.EventQueue.invokeLater(run), delayMillis, TimeUnit.MILLISECONDS);
        }
        return true;
    }

    public final boolean post(Runnable r) {
        return enqueue(new Entry(r, null, null), 0);
    }

    public final boolean postDelayed(Runnable r, long delayMillis) {
        return enqueue(new Entry(r, null, null), delayMillis);
    }

    public final boolean postDelayed(Runnable r, Object token, long delayMillis) {
        return enqueue(new Entry(r, token, null), delayMillis);
    }

    public final boolean postAtTime(Runnable r, long uptimeMillis) {
        return postDelayed(r, uptimeMillis - SystemClock.uptimeMillis());
    }

    public final boolean postAtFrontOfQueue(Runnable r) {
        return post(r);
    }

    public final boolean sendMessage(Message msg) {
        return sendMessageDelayed(msg, 0);
    }

    public final boolean sendMessageDelayed(Message msg, long delayMillis) {
        msg.target = this;
        return enqueue(new Entry(() -> dispatchMessage(msg), msg.obj, msg), delayMillis);
    }

    public final boolean sendEmptyMessage(int what) {
        return sendEmptyMessageDelayed(what, 0);
    }

    public final boolean sendEmptyMessageDelayed(int what, long delayMillis) {
        return sendMessageDelayed(Message.obtain(this, what), delayMillis);
    }

    public final Message obtainMessage() {
        return Message.obtain(this);
    }

    public final Message obtainMessage(int what) {
        return Message.obtain(this, what);
    }

    public final Message obtainMessage(int what, Object obj) {
        return Message.obtain(this, what, obj);
    }

    public final void removeCallbacks(Runnable r) {
        for (Iterator<Entry> it = pending.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (entry.runnable == r) {
                entry.removed = true;
                it.remove();
            }
        }
    }

    public final void removeMessages(int what) {
        for (Iterator<Entry> it = pending.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (entry.message != null && entry.message.what == what) {
                entry.removed = true;
                it.remove();
            }
        }
    }

    public final void removeCallbacksAndMessages(Object token) {
        for (Iterator<Entry> it = pending.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (token == null || entry.token == token) {
                entry.removed = true;
                it.remove();
            }
        }
    }

    public final boolean hasMessages(int what) {
        return pending.stream().anyMatch(e -> e.message != null && e.message.what == what);
    }
}
