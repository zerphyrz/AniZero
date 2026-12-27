package android.content.res;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/** The assets folder of the Android app, or of an extension. */
public class AssetManager {
    private final ClassLoader loader;

    public AssetManager(ClassLoader loader) {
        this.loader = loader;
    }

    public InputStream open(String name) throws IOException {
        InputStream stream = loader.getResourceAsStream("assets/" + name);
        if (stream == null) throw new FileNotFoundException(name);
        return stream;
    }
}
