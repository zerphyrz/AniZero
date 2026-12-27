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
    private boolean isEnabled = true;
    private ViewGroup.LayoutParams layoutParams;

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

    public boolean postDelayed(Runnable action, long delay) {
        return new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(action, delay);
    }

    public <T extends View> T findViewById(int id) {
        return null;
    }

    public View getRootView() {
        return this;
    }

    public final ViewParent getParent() {
        return null;
    }

    public android.content.res.Resources getResources() {
        return context.getResources();
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public void setEnabled(boolean enabled) {
        isEnabled = enabled;
    }

    public ViewGroup.LayoutParams getLayoutParams() {
        return layoutParams;
    }

    public void setLayoutParams(ViewGroup.LayoutParams params) {
        layoutParams = params;
    }

    public void setOnClickListener(OnClickListener listener) {}

    public void setBackgroundColor(int color) {}

    public void setContentDescription(CharSequence text) {}

    public void setImportantForAccessibility(int mode) {}

    public void setHorizontalScrollBarEnabled(boolean value) {}

    public void setVerticalScrollBarEnabled(boolean value) {}

    public void setTranslationX(float x) {}

    public void setTranslationY(float y) {}

    public void setAlpha(float alpha) {}

    public void setPadding(int left, int top, int right, int bottom) {}

    public void setPaddingRelative(int start, int top, int end, int bottom) {}

    public int getPaddingStart() {
        return 0;
    }

    public int getPaddingEnd() {
        return 0;
    }

    public int getPaddingTop() {
        return 0;
    }

    public int getPaddingBottom() {
        return 0;
    }

    public boolean dispatchTouchEvent(MotionEvent event) {
        return false;
    }

    public void invalidate() {}

    public void requestLayout() {}

    public final boolean requestFocus() {
        return false;
    }

    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0;
        public static final int EXACTLY = 1 << 30;
        public static final int AT_MOST = 2 << 30;

        public static int makeMeasureSpec(int size, int mode) {
            return (size & 0x3fffffff) | mode;
        }

        public static int getMode(int spec) {
            return spec & 0xc0000000;
        }

        public static int getSize(int spec) {
            return spec & 0x3fffffff;
        }
    }
}
