package is.xyz.mpv;

/** The functions of mpv for Android, on the libmpv of the Mac. Returns null for what isn't known. */
public final class MPVLib {
    private MPVLib() {}

    public static void create() { Mpv.INSTANCE.create(); }
    public static void init() { Mpv.INSTANCE.init(); }
    public static void destroy() { Mpv.INSTANCE.destroy(); }
    public static void command(String[] command) { Mpv.INSTANCE.command(command); }
    public static int setOptionString(String name, String value) { return Mpv.INSTANCE.setOption(name, value); }
    public static Integer getPropertyInt(String name) { return Mpv.INSTANCE.getInt(name); }
    public static void setPropertyInt(String name, Integer value) { Mpv.INSTANCE.set(name, value.toString()); }
    public static Double getPropertyDouble(String name) { return Mpv.INSTANCE.getDouble(name); }
    public static void setPropertyDouble(String name, Double value) { Mpv.INSTANCE.set(name, value.toString()); }
    public static Boolean getPropertyBoolean(String name) { return Mpv.INSTANCE.getBoolean(name); }
    public static void setPropertyBoolean(String name, Boolean value) { Mpv.INSTANCE.set(name, value ? "yes" : "no"); }
    public static String getPropertyString(String name) { return Mpv.INSTANCE.getString(name); }
    public static void setPropertyString(String name, String value) { Mpv.INSTANCE.set(name, value); }
    public static void observeProperty(String name, int format) { Mpv.INSTANCE.observe(name, format); }
    public static void addObserver(EventObserver observer) { Mpv.INSTANCE.getObservers().add(observer); }
    public static void removeObserver(EventObserver observer) { Mpv.INSTANCE.getObservers().remove(observer); }
    public static void addLogObserver(LogObserver observer) { Mpv.INSTANCE.getLogObservers().add(observer); }
    public static void removeLogObserver(LogObserver observer) { Mpv.INSTANCE.getLogObservers().remove(observer); }

    public interface EventObserver {
        void eventProperty(String property);
        void eventProperty(String property, long value);
        void eventProperty(String property, boolean value);
        void eventProperty(String property, String value);
        void eventProperty(String property, double value);
        void event(int eventId);
        void efEvent(String err);
    }

    public interface LogObserver {
        void logMessage(String prefix, int level, String text);
    }

    public static final class mpvFormat {
        public static final int MPV_FORMAT_NONE = 0;
        public static final int MPV_FORMAT_STRING = 1;
        public static final int MPV_FORMAT_OSD_STRING = 2;
        public static final int MPV_FORMAT_FLAG = 3;
        public static final int MPV_FORMAT_INT64 = 4;
        public static final int MPV_FORMAT_DOUBLE = 5;
    }

    public static final class mpvEventId {
        public static final int MPV_EVENT_SHUTDOWN = 1;
        public static final int MPV_EVENT_LOG_MESSAGE = 2;
        public static final int MPV_EVENT_START_FILE = 6;
        public static final int MPV_EVENT_END_FILE = 7;
        public static final int MPV_EVENT_FILE_LOADED = 8;
        public static final int MPV_EVENT_CLIENT_MESSAGE = 16;
        public static final int MPV_EVENT_VIDEO_RECONFIG = 17;
        public static final int MPV_EVENT_SEEK = 20;
        public static final int MPV_EVENT_PLAYBACK_RESTART = 21;
        public static final int MPV_EVENT_PROPERTY_CHANGE = 22;
    }

    public static final class mpvLogLevel {
        public static final int MPV_LOG_LEVEL_FATAL = 10;
        public static final int MPV_LOG_LEVEL_ERROR = 20;
        public static final int MPV_LOG_LEVEL_WARN = 30;
        public static final int MPV_LOG_LEVEL_INFO = 40;
    }
}
