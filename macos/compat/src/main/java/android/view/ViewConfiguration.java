package android.view;

import android.content.Context;

/** Android's values, in pixels of a normal screen. */
public class ViewConfiguration {
    private static final ViewConfiguration INSTANCE = new ViewConfiguration();

    public static ViewConfiguration get(Context context) { return INSTANCE; }
    public static int getScrollBarFadeDuration() { return 250; }
    public static int getScrollDefaultDelay() { return 300; }
    public static int getLongPressTimeout() { return 400; }
    public static int getDoubleTapTimeout() { return 300; }
    public static int getTapTimeout() { return 100; }
    public int getScaledScrollBarSize() { return 4; }
    public int getScaledTouchSlop() { return 8; }
}
