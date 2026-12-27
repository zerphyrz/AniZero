package android.text;

import android.graphics.Paint;

public class TextPaint extends Paint {
    public int bgColor;
    public int linkColor;
    public float density = 1;
    public int baselineShift;

    public TextPaint() {}

    public TextPaint(int flags) {
        super(flags);
    }

    public TextPaint(Paint paint) {
        super(paint);
    }

    public void set(TextPaint paint) {
        super.set(paint);
    }
}
