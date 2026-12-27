package android.os;

import java.io.File;

public class StatFs {
    private final File file;

    public StatFs(String path) {
        file = new File(path);
        if (!file.exists()) throw new IllegalArgumentException("Invalid path: " + path);
    }

    public long getBlockSizeLong() { return 1; }
    public long getBlockCountLong() { return file.getTotalSpace(); }
    public long getAvailableBlocksLong() { return file.getUsableSpace(); }
    public long getFreeBlocksLong() { return file.getFreeSpace(); }
    public long getAvailableBytes() { return file.getUsableSpace(); }
    public long getFreeBytes() { return file.getFreeSpace(); }
    public long getTotalBytes() { return file.getTotalSpace(); }
}
