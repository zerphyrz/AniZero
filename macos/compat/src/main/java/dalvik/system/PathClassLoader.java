package dalvik.system;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.function.Function;

/** Loads the classes of an Android package, which the app converts to ones of Java. */
public class PathClassLoader extends URLClassLoader {
    /** Set by the app: the jar for a package. */
    public static Function<File, File> convert = file -> file;

    public PathClassLoader(String path, ClassLoader parent) {
        this(path, null, parent);
    }

    public PathClassLoader(String path, String libraries, ClassLoader parent) {
        super(new URL[] {url(path)}, parent);
    }

    private static URL url(String path) {
        try {
            return convert.apply(new File(path)).toURI().toURL();
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
    }
}
