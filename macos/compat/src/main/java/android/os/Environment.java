package android.os;

import app.anizero.mac.MacDirs;
import java.io.File;

public class Environment {
    public static final String DIRECTORY_PICTURES = "Pictures";
    public static final String DIRECTORY_DOWNLOADS = "Downloads";
    public static final String DIRECTORY_MOVIES = "Movies";
    public static final String DIRECTORY_DOCUMENTS = "Documents";
    public static final String MEDIA_MOUNTED = "mounted";

    public static final String MEDIA_MOUNTED_READ_ONLY = "mounted_ro";

    public static File getExternalStorageDirectory() {
        return MacDirs.INSTANCE.getHome();
    }

    public static File getExternalStoragePublicDirectory(String type) {
        return new File(MacDirs.INSTANCE.getHome(), type);
    }

    public static File getDataDirectory() {
        return MacDirs.INSTANCE.getData();
    }

    public static File getDownloadCacheDirectory() {
        return MacDirs.INSTANCE.getCache();
    }

    public static File getRootDirectory() {
        return new File("/");
    }

    public static String getExternalStorageState() {
        return MEDIA_MOUNTED;
    }

    public static String getExternalStorageState(File path) {
        return path.exists() ? MEDIA_MOUNTED : "removed";
    }

    public static boolean isExternalStorageManager() {
        return true;
    }
}
