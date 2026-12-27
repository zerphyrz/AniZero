package android.util;

/** Android's log, on the error output. Verbose and debug messages are not worth writing. */
public final class Log {
    public static final int VERBOSE = 2;
    public static final int DEBUG = 3;
    public static final int INFO = 4;
    public static final int WARN = 5;
    public static final int ERROR = 6;
    public static final int ASSERT = 7;

    private static volatile int level = System.getenv("ANIZERO_DEBUG") != null ? VERBOSE : WARN;

    public static void setLevel(int value) {
        level = value;
    }

    public static boolean isLoggable(String tag, int priority) {
        return priority >= level;
    }

    public static int println(int priority, String tag, String message) {
        if (priority >= level) System.err.println("VDIWEA".charAt(priority - 2) + "/" + tag + ": " + message);
        return 0;
    }

    public static String getStackTraceString(Throwable error) {
        if (error == null) return "";
        java.io.StringWriter writer = new java.io.StringWriter();
        error.printStackTrace(new java.io.PrintWriter(writer));
        return writer.toString();
    }

    private static int log(int priority, String tag, String message, Throwable error) {
        return println(priority, tag, message + '\n' + getStackTraceString(error));
    }

    public static int v(String tag, String message) { return println(VERBOSE, tag, message); }
    public static int v(String tag, String message, Throwable e) { return log(VERBOSE, tag, message, e); }
    public static int d(String tag, String message) { return println(DEBUG, tag, message); }
    public static int d(String tag, String message, Throwable e) { return log(DEBUG, tag, message, e); }
    public static int i(String tag, String message) { return println(INFO, tag, message); }
    public static int i(String tag, String message, Throwable e) { return log(INFO, tag, message, e); }
    public static int w(String tag, String message) { return println(WARN, tag, message); }
    public static int w(String tag, Throwable e) { return log(WARN, tag, "", e); }
    public static int w(String tag, String message, Throwable e) { return log(WARN, tag, message, e); }
    public static int e(String tag, String message) { return println(ERROR, tag, message); }
    public static int e(String tag, String message, Throwable e) { return log(ERROR, tag, message, e); }
    public static int wtf(String tag, String message) { return println(ASSERT, tag, message); }
}
