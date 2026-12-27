package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

/** A picture; on a Mac it is always one that is already decoded. */
public abstract class Drawable {
    private final Rect bounds = new Rect();

    public void draw(Canvas canvas) {}

    public int getIntrinsicWidth() {
        return -1;
    }

    public int getIntrinsicHeight() {
        return -1;
    }

    public void setBounds(int left, int top, int right, int bottom) {
        bounds.set(left, top, right, bottom);
    }

    public final Rect getBounds() {
        return bounds;
    }

    public void setTint(int color) {}

    public void setAlpha(int alpha) {}

    public void invalidateSelf() {}

    public Drawable mutate() {
        return this;
    }
}
