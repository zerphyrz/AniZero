package android.text;

/** Only the text: nothing here shows spans. */
public class SpannableStringBuilder implements CharSequence, GetChars, Spannable, Editable, Appendable {
    private final StringBuilder text;

    public SpannableStringBuilder() { this(""); }
    public SpannableStringBuilder(CharSequence text) { this.text = new StringBuilder(text); }
    public SpannableStringBuilder(CharSequence text, int start, int end) { this(text.subSequence(start, end)); }

    @Override public int length() { return text.length(); }
    @Override public char charAt(int index) { return text.charAt(index); }
    @Override public CharSequence subSequence(int start, int end) { return new SpannableStringBuilder(text, start, end); }
    @Override public String toString() { return text.toString(); }
    @Override public void getChars(int start, int end, char[] to, int offset) { text.getChars(start, end, to, offset); }

    @Override public SpannableStringBuilder append(CharSequence more) { text.append(more); return this; }
    @Override public SpannableStringBuilder append(char more) { text.append(more); return this; }
    @Override public SpannableStringBuilder append(CharSequence more, int start, int end) {
        text.append(more, start, end);
        return this;
    }
    public SpannableStringBuilder append(CharSequence more, Object what, int flags) { return append(more); }
    @Override public SpannableStringBuilder insert(int where, CharSequence more) { text.insert(where, more); return this; }
    @Override public SpannableStringBuilder insert(int where, CharSequence more, int start, int end) {
        text.insert(where, more, start, end);
        return this;
    }
    @Override public SpannableStringBuilder replace(int start, int end, CharSequence with) {
        text.replace(start, end, with.toString());
        return this;
    }
    @Override public SpannableStringBuilder replace(int start, int end, CharSequence with, int from, int to) {
        return replace(start, end, with.subSequence(from, to));
    }
    @Override public SpannableStringBuilder delete(int start, int end) { text.delete(start, end); return this; }
    @Override public void clear() { text.setLength(0); }
    @Override public void clearSpans() {}
    @Override public void setFilters(InputFilter[] filters) {}
    @Override public InputFilter[] getFilters() { return new InputFilter[0]; }

    @Override public void setSpan(Object what, int start, int end, int flags) {}
    @Override public void removeSpan(Object what) {}
    @SuppressWarnings("unchecked")
    @Override public <T> T[] getSpans(int start, int end, Class<T> type) { return (T[]) java.lang.reflect.Array.newInstance(type, 0); }
    @Override public int getSpanStart(Object what) { return -1; }
    @Override public int getSpanEnd(Object what) { return -1; }
    @Override public int getSpanFlags(Object what) { return 0; }
    @Override public int nextSpanTransition(int start, int limit, Class type) { return limit; }
}
