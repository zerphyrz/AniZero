package android.view;

/** Only the values the player and the reader set. */
public class WindowManager {
    public static class LayoutParams {
        public static final int FLAG_KEEP_SCREEN_ON = 0x80;
        public static final int FLAG_SECURE = 0x2000;
        public static final float BRIGHTNESS_OVERRIDE_NONE = -1f;
        public float screenBrightness = BRIGHTNESS_OVERRIDE_NONE;
    }
}
