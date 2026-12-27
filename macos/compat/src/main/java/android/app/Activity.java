package android.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.view.Window;

/** What takes the whole window: the app itself, the player and the reader. */
public class Activity extends ContextWrapper {
    public static final int RESULT_OK = -1;
    public static final int RESULT_CANCELED = 0;

    private final Window window = new Window();
    private Intent intent = new Intent();

    public Activity(Context base) {
        super(base);
    }

    public Window getWindow() {
        return window;
    }

    public Intent getIntent() {
        return intent;
    }

    public void setIntent(Intent intent) {
        this.intent = intent;
    }

    protected void onCreate(android.os.Bundle state) {}

    public final Application getApplication() {
        return app.anizero.mac.MacContext.application;
    }

    public boolean isDestroyed() {
        return false;
    }

    /** Draws everything again, after another theme or language was chosen. */
    public void recreate() {}

    public void finish() {}

    public boolean isFinishing() {
        return false;
    }

    public void runOnUiThread(Runnable action) {
        if (java.awt.EventQueue.isDispatchThread()) {
            action.run();
        } else {
            java.awt.EventQueue.invokeLater(action);
        }
    }
}
