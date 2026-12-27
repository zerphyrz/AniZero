package androidx.preference;

import android.content.Context;
import android.content.SharedPreferences;

public class PreferenceManager {
    private final Context context;
    private PreferenceDataStore store;

    public PreferenceManager(Context context) {
        this.context = context;
    }

    public static SharedPreferences getDefaultSharedPreferences(Context context) {
        return context.getSharedPreferences(context.getPackageName() + "_preferences", 0);
    }

    public PreferenceScreen createPreferenceScreen(Context context) {
        PreferenceScreen screen = new PreferenceScreen(context);
        screen.manager = this;
        return screen;
    }

    public PreferenceDataStore getPreferenceDataStore() {
        return store;
    }

    public void setPreferenceDataStore(PreferenceDataStore store) {
        this.store = store;
    }
}
