package android.text;

import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.ArrayList;
import java.util.List;

/** Text in lines, for the pages extensions make of the notes of an author. */
public abstract class Layout {
    public static final int BREAK_STRATEGY_SIMPLE = 0;
    public static final int BREAK_STRATEGY_HIGH_QUALITY = 1;
    public static final int BREAK_STRATEGY_BALANCED = 2;
    public static final int HYPHENATION_FREQUENCY_NONE = 0;
    public static final int HYPHENATION_FREQUENCY_NORMAL = 1;
    public static final int HYPHENATION_FREQUENCY_FULL = 2;

    public enum Alignment { ALIGN_NORMAL, ALIGN_OPPOSITE, ALIGN_CENTER }

    private record Line(int start, int end) {}

    private final CharSequence text;
    private final TextPaint paint;
    private final int width;
    private final Alignment alignment;
    private final float lineHeight;
    private final List<Line> lines = new ArrayList<>();

    protected Layout(CharSequence text, TextPaint paint, int width, Alignment align, float multiplier, float add) {
        this.text = text;
        this.paint = paint;
        this.width = width;
        alignment = align;
        lineHeight = (paint.descent() - paint.ascent()) * multiplier + add;
        int start = 0;
        String all = text.toString();
        while (true) {
            int end = all.indexOf('\n', start);
            split(all, start, end < 0 ? all.length() : end);
            if (end < 0) break;
            start = end + 1;
        }
    }

    /** Between words, or within one that is too long. */
    private void split(String all, int start, int end) {
        while (true) {
            int fits = start;
            int lastSpace = -1;
            float used = 0;
            while (fits < end) {
                int point = all.codePointAt(fits);
                int next = fits + Character.charCount(point);
                used += paint.measureText(all, fits, next);
                boolean isSpace = Character.isWhitespace(point);
                if (used > width && !isSpace && fits > start) break;
                if (isSpace || Character.isIdeographic(point)) lastSpace = next;
                fits = next;
            }
            if (fits >= end) {
                lines.add(new Line(start, end));
                return;
            }
            int cut = lastSpace > start ? lastSpace : fits;
            lines.add(new Line(start, cut));
            start = cut;
        }
    }

    public final CharSequence getText() {
        return text;
    }

    public final TextPaint getPaint() {
        return paint;
    }

    public final int getWidth() {
        return width;
    }

    public int getHeight() {
        return (int) Math.ceil(lines.size() * lineHeight);
    }

    public int getLineCount() {
        return lines.size();
    }

    public int getLineStart(int line) {
        return line < lines.size() ? lines.get(line).start : text.length();
    }

    public final int getLineEnd(int line) {
        return getLineStart(line + 1);
    }

    public int getLineTop(int line) {
        return Math.round(line * lineHeight);
    }

    public final int getLineBottom(int line) {
        return getLineTop(line + 1);
    }

    public float getLineWidth(int line) {
        return paint.measureText(line(line));
    }

    private String line(int index) {
        Line line = lines.get(index);
        return text.subSequence(line.start, line.end).toString().stripTrailing();
    }

    public void draw(Canvas canvas) {
        Paint.Align before = paint.getTextAlign();
        for (int i = 0; i < lines.size(); i++) {
            String line = line(i);
            if (line.isEmpty()) continue;
            float free = width - paint.measureText(line);
            float x = switch (alignment) {
                case ALIGN_NORMAL -> 0;
                case ALIGN_CENTER -> free / 2;
                case ALIGN_OPPOSITE -> free;
            };
            // The place is given for this alignment
            float anchor = switch (before) {
                case LEFT -> x;
                case CENTER -> x + (width - free) / 2;
                case RIGHT -> x + width - free;
            };
            canvas.drawText(line, anchor, i * lineHeight - paint.ascent(), paint);
        }
    }
}
