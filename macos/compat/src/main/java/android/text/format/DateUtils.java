package android.text.format;

import app.anizero.mac.MacTime;

public class DateUtils {
    public static final long SECOND_IN_MILLIS = 1000;
    public static final long MINUTE_IN_MILLIS = SECOND_IN_MILLIS * 60;
    public static final long HOUR_IN_MILLIS = MINUTE_IN_MILLIS * 60;
    public static final long DAY_IN_MILLIS = HOUR_IN_MILLIS * 24;
    public static final long WEEK_IN_MILLIS = DAY_IN_MILLIS * 7;

    /** Like 5:03 or 1:05:03. */
    public static String formatElapsedTime(long seconds) {
        long hours = seconds / 3600;
        long minutes = seconds / 60 % 60;
        return hours > 0
            ? String.format("%d:%02d:%02d", hours, minutes, seconds % 60)
            : String.format("%02d:%02d", minutes, seconds % 60);
    }

    public static CharSequence getRelativeTimeSpanString(long time, long now, long minResolution) {
        return MacTime.INSTANCE.relative(time, now);
    }
}
