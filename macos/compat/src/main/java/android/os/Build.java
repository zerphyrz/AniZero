package android.os;

/** What the app and its extensions are told about the device they run on. */
public class Build {
    public static final String UNKNOWN = "unknown";
    public static final String ID = "macOS";
    public static final String DISPLAY = "macOS " + System.getProperty("os.version", "");
    public static final String PRODUCT = "mac";
    public static final String DEVICE = "mac";
    public static final String BOARD = "mac";
    public static final String MANUFACTURER = "Apple";
    public static final String BRAND = "Apple";
    public static final String MODEL = "Mac";
    public static final String HARDWARE = "mac";
    public static final String TAGS = "release-keys";
    public static final String TYPE = "user";
    public static final String FINGERPRINT = "Apple/mac/mac:" + System.getProperty("os.version", "");
    public static final String HOST = "mac";
    public static final String BOOTLOADER = UNKNOWN;
    public static final String[] SUPPORTED_ABIS = {
        "aarch64".equals(System.getProperty("os.arch")) ? "arm64-v8a" : "x86_64"
    };

    public static class VERSION {
        public static final String RELEASE = "14";
        public static final String INCREMENTAL = "0";
        public static final String CODENAME = "REL";
        public static final int SDK_INT = 34;
        public static final int PREVIEW_SDK_INT = 0;
    }

    public static class VERSION_CODES {
        public static final int LOLLIPOP = 21, LOLLIPOP_MR1 = 22, M = 23, N = 24, N_MR1 = 25, O = 26, O_MR1 = 27,
            P = 28, Q = 29, R = 30, S = 31, S_V2 = 32, TIRAMISU = 33, UPSIDE_DOWN_CAKE = 34, VANILLA_ICE_CREAM = 35,
            BAKLAVA = 36;
    }
}
