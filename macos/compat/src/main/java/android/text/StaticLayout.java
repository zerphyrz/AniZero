package android.text;

public class StaticLayout extends Layout {
    public StaticLayout(CharSequence text, TextPaint paint, int width, Alignment align,
            float multiplier, float add, boolean includePadding) {
        super(text, paint, width, align, multiplier, add);
    }

    public StaticLayout(CharSequence text, int start, int end, TextPaint paint, int width, Alignment align,
            float multiplier, float add, boolean includePadding) {
        super(text.subSequence(start, end), paint, width, align, multiplier, add);
    }

    public static final class Builder {
        private final CharSequence text;
        private final TextPaint paint;
        private final int width;
        private Alignment alignment = Alignment.ALIGN_NORMAL;
        private float multiplier = 1;
        private float add;

        private Builder(CharSequence text, TextPaint paint, int width) {
            this.text = text;
            this.paint = paint;
            this.width = width;
        }

        public static Builder obtain(CharSequence text, int start, int end, TextPaint paint, int width) {
            return new Builder(text.subSequence(start, end), paint, width);
        }

        public Builder setAlignment(Alignment value) {
            alignment = value;
            return this;
        }

        public Builder setLineSpacing(float add, float multiplier) {
            this.add = add;
            this.multiplier = multiplier;
            return this;
        }

        public Builder setIncludePad(boolean value) {
            return this;
        }

        public Builder setBreakStrategy(int strategy) {
            return this;
        }

        public Builder setHyphenationFrequency(int frequency) {
            return this;
        }

        public Builder setMaxLines(int lines) {
            return this;
        }

        public StaticLayout build() {
            return new StaticLayout(text, paint, width, alignment, multiplier, add, true);
        }
    }
}
