package android.app;

/** Only the texts: a Mac shows nothing else of it. */
public class Notification {
    public static final int FLAG_ONGOING_EVENT = 2;

    public CharSequence title;
    public CharSequence text;
    public boolean ongoing;
    public boolean silent;
    public String group;
    public boolean groupSummary;
    public PendingIntent contentIntent;
}
