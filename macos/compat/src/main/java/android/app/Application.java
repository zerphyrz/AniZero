package android.app;

import android.content.Context;
import android.content.ContextWrapper;

public class Application extends ContextWrapper {
    public Application() {
        super(null);
    }

    public final void attach(Context context) {
        attachBaseContext(context);
    }

    @Override
    public Context getApplicationContext() {
        return this;
    }

    public void onCreate() {}
}
