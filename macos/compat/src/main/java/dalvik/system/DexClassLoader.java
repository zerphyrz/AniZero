package dalvik.system;

public class DexClassLoader extends PathClassLoader {
    public DexClassLoader(String path, String optimizedDirectory, String libraries, ClassLoader parent) {
        super(path, libraries, parent);
    }
}
