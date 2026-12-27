package android.content;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import java.io.File;

public class ContextWrapper extends Context {
    Context base;

    public ContextWrapper(Context base) {
        this.base = base;
    }

    protected void attachBaseContext(Context base) {
        if (this.base != null) throw new IllegalStateException("Base context already set");
        this.base = base;
    }

    public Context getBaseContext() {
        return base;
    }

    @Override public Context getApplicationContext() { return base.getApplicationContext(); }
    @Override public PackageManager getPackageManager() { return base.getPackageManager(); }
    @Override public ContentResolver getContentResolver() { return base.getContentResolver(); }
    @Override public Resources getResources() { return base.getResources(); }
    @Override public String getPackageName() { return base.getPackageName(); }
    @Override public ApplicationInfo getApplicationInfo() { return base.getApplicationInfo(); }
    @Override public SharedPreferences getSharedPreferences(String name, int mode) {
        return base.getSharedPreferences(name, mode);
    }
    @Override public boolean deleteSharedPreferences(String name) { return base.deleteSharedPreferences(name); }
    @Override public File getDataDir() { return base.getDataDir(); }
    @Override public File getFilesDir() { return base.getFilesDir(); }
    @Override public File getExternalFilesDir(String type) { return base.getExternalFilesDir(type); }
    @Override public File getCacheDir() { return base.getCacheDir(); }
    @Override public File getDatabasePath(String name) { return base.getDatabasePath(name); }
    @Override public Object getSystemService(String name) { return base.getSystemService(name); }
    @Override public String getSystemServiceName(Class<?> cls) { return base.getSystemServiceName(cls); }
    @Override public void startActivity(Intent intent) { base.startActivity(intent); }
    @Override public void sendBroadcast(Intent intent) { base.sendBroadcast(intent); }
    @Override public ComponentName startService(Intent intent) { return base.startService(intent); }
    @Override public boolean stopService(Intent intent) { return base.stopService(intent); }
}
