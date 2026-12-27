package android.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.IBinder;
import app.anizero.mac.MacContext;
import app.anizero.mac.MacServices;

/** Runs in the app itself, until it stops itself. MacServices starts it. */
public abstract class Service extends ContextWrapper {
    public static final int START_STICKY = 1;
    public static final int START_NOT_STICKY = 2;
    public static final int STOP_FOREGROUND_REMOVE = 1;

    private int foregroundId;

    public Service() {
        super(MacContext.INSTANCE);
    }

    public void onCreate() {}

    public abstract IBinder onBind(Intent intent);

    public int onStartCommand(Intent intent, int flags, int startId) { return START_NOT_STICKY; }

    public void onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    public final void stopSelf() { MacServices.INSTANCE.stop(this); }

    public final void startForeground(int id, Notification notification) { foregroundId = id; }

    public final void startForeground(int id, Notification notification, int type) { startForeground(id, notification); }

    public final void stopForeground(int flags) { foregroundId = 0; }

    public final Application getApplication() { return MacContext.application; }
}
