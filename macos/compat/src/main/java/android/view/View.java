package android.view;

import android.content.Context;
import android.graphics.Canvas;

/** Extensions create views only to give them to a web page or a text field; none of them is shown. */
public class View {
    public static final int VISIBLE = 0;
    public static final int INVISIBLE = 4;
    public static final int GONE = 8;
    public static final int LAYER_TYPE_NONE = 0;
    public static final int LAYER_TYPE_SOFTWARE = 1;
    public static final int LAYER_TYPE_HARDWARE = 2;

    public interface OnClickListener {
        void onClick(View v);
    }

    private final Context context;
    private Object tag;

    public View(Context context) {
        this.context = context;
    }

    public final Context getContext() {
        return context;
    }

    public Object getTag() {
        return tag;
    }

    public void setTag(Object tag) {
        this.tag = tag;
    }

    public void setVisibility(int visibility) {}

    public void setLayerType(int type, android.graphics.Paint paint) {}

    public void measure(int width, int height) {}

    public void layout(int l, int t, int r, int b) {}

    public void draw(Canvas canvas) {}

    public WindowInsets getRootWindowInsets() {
        return new WindowInsets();
    }

    public int getWidth() {
        return 0;
    }

    public int getHeight() {
        return 0;
    }

    public boolean post(Runnable action) {
        java.awt.EventQueue.invokeLater(action);
        return true;
    }
}
