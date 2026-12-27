package android.content.res;

import java.util.Locale;

public final class Configuration implements Comparable<Configuration> {
    public static final int ORIENTATION_UNDEFINED = 0;
    public static final int ORIENTATION_PORTRAIT = 1;
    public static final int ORIENTATION_LANDSCAPE = 2;
    public static final int UI_MODE_NIGHT_MASK = 0x30;
    public static final int UI_MODE_NIGHT_NO = 0x10;
    public static final int UI_MODE_NIGHT_YES = 0x20;
    public static final int UI_MODE_TYPE_TELEVISION = 4;
    public static final int UI_MODE_TYPE_NORMAL = 1;
    public static final int KEYBOARD_QWERTY = 2;

    public int orientation = ORIENTATION_LANDSCAPE;
    public int screenWidthDp;
    public int screenHeightDp;
    public int smallestScreenWidthDp;
    public int densityDpi = 160;
    public int uiMode = UI_MODE_TYPE_NORMAL;
    public int keyboard = KEYBOARD_QWERTY;
    public float fontScale = 1f;
    public Locale locale = Locale.getDefault();

    public Configuration() {}

    public Configuration(Configuration other) {
        setTo(other);
    }

    public void setTo(Configuration other) {
        orientation = other.orientation;
        screenWidthDp = other.screenWidthDp;
        screenHeightDp = other.screenHeightDp;
        smallestScreenWidthDp = other.smallestScreenWidthDp;
        densityDpi = other.densityDpi;
        uiMode = other.uiMode;
        fontScale = other.fontScale;
        locale = other.locale;
    }

    public void setToDefaults() {}

    public void setLocale(Locale locale) {
        this.locale = locale;
    }

    @Override
    public int compareTo(Configuration other) {
        return Integer.compare(screenWidthDp, other.screenWidthDp);
    }
}
