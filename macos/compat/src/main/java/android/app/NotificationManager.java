package android.app;

import android.service.notification.StatusBarNotification;

public class NotificationManager {
    public void cancel(int id) {
        cancel(null, id);
    }

    public void cancel(String tag, int id) {
        app.anizero.mac.MacNotifications.INSTANCE.cancel(tag + "/" + id);
    }

    public static final int IMPORTANCE_DEFAULT = 3;

    /** The Mac does not tell which ones are still there. */
    public StatusBarNotification[] getActiveNotifications() { return new StatusBarNotification[0]; }

    public void cancelAll() {}
}
