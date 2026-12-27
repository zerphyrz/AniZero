package android.view;

import app.anizero.mac.MacPower;

/** The window as the player and the reader know it. */
public class Window {
    private WindowManager.LayoutParams attributes = new WindowManager.LayoutParams();

    /** Called with a new brightness, between 0 and 1. */
    public java.util.function.Consumer<WindowManager.LayoutParams> onAttributes;

    public WindowManager.LayoutParams getAttributes() {
        return attributes;
    }

    public void setAttributes(WindowManager.LayoutParams attributes) {
        this.attributes = attributes;
        if (onAttributes != null) onAttributes.accept(attributes);
    }

    public View getDecorView() {
        return new View(app.anizero.mac.MacContext.INSTANCE);
    }

    public void addFlags(int flags) {
        if ((flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0) MacPower.INSTANCE.keepScreenOn(this, true);
    }

    public void clearFlags(int flags) {
        if ((flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0) MacPower.INSTANCE.keepScreenOn(this, false);
    }

    public void setFlags(int flags, int mask) {
        clearFlags(mask & ~flags);
        addFlags(flags & mask);
    }

    public void setLayout(int width, int height) {}

    public void setGravity(int gravity) {}

    public void setBackgroundDrawable(android.graphics.drawable.Drawable drawable) {}

    public void setDimAmount(float amount) {}
}
