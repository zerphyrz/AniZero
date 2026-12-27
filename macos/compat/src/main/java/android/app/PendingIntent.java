package android.app;

import android.content.Context;
import android.content.Intent;

public final class PendingIntent {
    public static final int FLAG_IMMUTABLE = 1 << 26;
    public static final int FLAG_MUTABLE = 1 << 25;
    public static final int FLAG_UPDATE_CURRENT = 1 << 27;
    public static final int FLAG_CANCEL_CURRENT = 1 << 28;
    public static final int FLAG_ONE_SHOT = 1 << 30;

    private final Context context;
    private final Intent intent;
    private final int kind;

    private PendingIntent(Context context, Intent intent, int kind) {
        this.context = context;
        this.intent = intent;
        this.kind = kind;
    }

    public static PendingIntent getActivity(Context context, int code, Intent intent, int flags) {
        return new PendingIntent(context, intent, 0);
    }

    public static PendingIntent getBroadcast(Context context, int code, Intent intent, int flags) {
        return new PendingIntent(context, intent, 1);
    }

    public static PendingIntent getService(Context context, int code, Intent intent, int flags) {
        return new PendingIntent(context, intent, 2);
    }

    public void send() {
        if (kind == 0) context.startActivity(intent);
        else if (kind == 1) context.sendBroadcast(intent);
        else context.startService(intent);
    }
}
