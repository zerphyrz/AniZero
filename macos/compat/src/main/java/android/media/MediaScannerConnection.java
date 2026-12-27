package android.media;

import android.content.Context;
import android.net.Uri;

/** Other apps find new pictures by themselves on a Mac. */
public class MediaScannerConnection {
    public interface OnScanCompletedListener {
        void onScanCompleted(String path, Uri uri);
    }

    public static void scanFile(Context context, String[] paths, String[] types, OnScanCompletedListener listener) {}
}
