package android.content;

import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Files are files on a Mac, so this only has to open them. */
public class ContentResolver {
    public static final String SCHEME_CONTENT = "content";
    public static final String SCHEME_FILE = "file";
    public static final String SCHEME_ANDROID_RESOURCE = "android.resource";

    private static File file(Uri uri) throws FileNotFoundException {
        String path = uri.getPath();
        if (path == null) throw new FileNotFoundException(uri.toString());
        return new File(path);
    }

    public final InputStream openInputStream(Uri uri) throws FileNotFoundException {
        return new FileInputStream(file(uri));
    }

    public final OutputStream openOutputStream(Uri uri) throws FileNotFoundException {
        return openOutputStream(uri, "w");
    }

    public final OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException {
        return new FileOutputStream(file(uri), mode.contains("a"));
    }

    public final android.os.ParcelFileDescriptor openFileDescriptor(Uri uri, String mode)
            throws FileNotFoundException {
        return android.os.ParcelFileDescriptor.open(file(uri), 0);
    }

    public String getType(Uri uri) {
        String extension = android.webkit.MimeTypeMap.getFileExtensionFromUrl(uri.toString());
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
    }

    public void takePersistableUriPermission(Uri uri, int flags) {}

    public void releasePersistableUriPermission(Uri uri, int flags) {}

    public final int delete(Uri uri, String where, String[] args) {
        try {
            return file(uri).delete() ? 1 : 0;
        } catch (FileNotFoundException e) {
            return 0;
        }
    }
}
