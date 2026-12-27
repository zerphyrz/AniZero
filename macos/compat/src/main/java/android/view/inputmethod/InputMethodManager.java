package android.view.inputmethod;

/** A Mac has a real keyboard. */
public class InputMethodManager {
    public static final int SHOW_IMPLICIT = 1;
    public static final int SHOW_FORCED = 2;

    public boolean isActive() { return false; }

    public void toggleSoftInput(int showFlags, int hideFlags) {}
}
