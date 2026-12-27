package android.widget;

import android.content.Context;
import app.anizero.mac.MacToasts;

public class Toast {
    public static final int LENGTH_SHORT = 0;
    public static final int LENGTH_LONG = 1;

    private CharSequence text;
    private final int duration;

    private Toast(CharSequence text, int duration) {
        this.text = text;
        this.duration = duration;
    }

    public static Toast makeText(Context context, CharSequence text, int duration) {
        return new Toast(text, duration);
    }

    public void setText(CharSequence text) {
        this.text = text;
    }

    public void show() {
        MacToasts.INSTANCE.show(this, text == null ? "" : text.toString(), duration == LENGTH_LONG);
    }

    public void cancel() {
        MacToasts.INSTANCE.cancel(this);
    }
}
