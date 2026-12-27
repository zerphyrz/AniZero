package android.content;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    public static final int MODE_APPEND = 0x8000;
    public static final int BIND_AUTO_CREATE = 1;
    public static final int RECEIVER_EXPORTED = 2;
    public static final int RECEIVER_NOT_EXPORTED = 4;
    public static final String ACTIVITY_SERVICE = "activity";
    public static final String AUDIO_SERVICE = "audio";
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public static final String CONNECTIVITY_SERVICE = "connectivity";
    public static final String INPUT_METHOD_SERVICE = "input_method";
    public static final String NOTIFICATION_SERVICE = "notification";
    public static final String POWER_SERVICE = "power";
    public static final String WIFI_SERVICE = "wifi";
    public static final String NSD_SERVICE = "servicediscovery";
    public static final String WINDOW_SERVICE = "window";
    public static final String UI_MODE_SERVICE = "uimode";

    public abstract Context getApplicationContext();
    public abstract PackageManager getPackageManager();
    public abstract ContentResolver getContentResolver();
    public abstract Resources getResources();
    public abstract String getPackageName();
    public abstract ApplicationInfo getApplicationInfo();
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
    public abstract boolean deleteSharedPreferences(String name);
    public abstract File getDataDir();
    public abstract File getFilesDir();
    public abstract File getExternalFilesDir(String type);
    public abstract File getCacheDir();
    public abstract File getDatabasePath(String name);
    public abstract Object getSystemService(String name);
    public abstract String getSystemServiceName(Class<?> cls);
    public abstract void startActivity(Intent intent);
    public abstract void sendBroadcast(Intent intent);
    public abstract ComponentName startService(Intent intent);
    public abstract boolean stopService(Intent intent);

    public AssetManager getAssets() {
        return getResources().getAssets();
    }

    public Resources.Theme getTheme() {
        return getResources().newTheme();
    }

    public void setTheme(int id) {}

    public Looper getMainLooper() {
        return Looper.getMainLooper();
    }

    public java.util.concurrent.Executor getMainExecutor() {
        return java.awt.EventQueue::invokeLater;
    }

    public ClassLoader getClassLoader() {
        return getClass().getClassLoader();
    }

    @SuppressWarnings("unchecked")
    public final <T> T getSystemService(Class<T> cls) {
        String name = getSystemServiceName(cls);
        return name == null ? null : (T) getSystemService(name);
    }

    public final String getString(int id) {
        return getResources().getString(id);
    }

    public final String getString(int id, Object... args) {
        return getResources().getString(id, args);
    }

    public final CharSequence getText(int id) {
        return getString(id);
    }

    public final int getColor(int id) {
        return getResources().getColor(id);
    }

    public final Drawable getDrawable(int id) {
        return getResources().getDrawable(id);
    }

    public File getNoBackupFilesDir() {
        return getFilesDir();
    }

    public File getExternalCacheDir() {
        return getCacheDir();
    }

    public File[] getExternalCacheDirs() {
        return new File[] {getExternalCacheDir()};
    }

    public File getCodeCacheDir() {
        return getCacheDir();
    }

    public File getObbDir() {
        return getFilesDir();
    }

    public File[] getExternalFilesDirs(String type) {
        return new File[] {getExternalFilesDir(type)};
    }

    public File getDir(String name, int mode) {
        File dir = new File(getFilesDir(), name);
        dir.mkdirs();
        return dir;
    }

    public File getFileStreamPath(String name) {
        return new File(getFilesDir(), name);
    }

    public FileInputStream openFileInput(String name) throws FileNotFoundException {
        return new FileInputStream(getFileStreamPath(name));
    }

    public FileOutputStream openFileOutput(String name, int mode) throws FileNotFoundException {
        return new FileOutputStream(getFileStreamPath(name), (mode & MODE_APPEND) != 0);
    }

    public boolean deleteFile(String name) {
        return getFileStreamPath(name).delete();
    }

    public boolean deleteDatabase(String name) {
        return getDatabasePath(name).delete();
    }

    public void startActivity(Intent intent, Bundle options) {
        startActivity(intent);
    }

    public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        app.anizero.mac.MacServices.INSTANCE.register(receiver, filter);
        return null;
    }

    public void unregisterReceiver(BroadcastReceiver receiver) {
        app.anizero.mac.MacServices.INSTANCE.unregister(receiver);
    }

    public int checkSelfPermission(String permission) {
        return PackageManager.PERMISSION_GRANTED;
    }

    public int checkCallingOrSelfPermission(String permission) {
        return PackageManager.PERMISSION_GRANTED;
    }

    public void grantUriPermission(String pkg, android.net.Uri uri, int flags) {}

    public Context createPackageContext(String name, int flags) throws PackageManager.NameNotFoundException {
        if (name.equals(getPackageName())) return this;
        throw new PackageManager.NameNotFoundException(name);
    }

    public Context createConfigurationContext(android.content.res.Configuration configuration) {
        return this;
    }
}
