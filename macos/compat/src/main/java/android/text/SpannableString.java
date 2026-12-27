package android.text;

/** Only the text, see {@link SpannableStringBuilder}. */
public class SpannableString implements CharSequence, GetChars, Spannable {
    private final String text;

    public SpannableString(CharSequence text) { this.text = text.toString(); }

    public static SpannableString valueOf(CharSequence text) {
        return text instanceof SpannableString same ? same : new SpannableString(text);
    }

    @Override public int length() { return text.length(); }
    @Override public char charAt(int index) { return text.charAt(index); }
    @Override public CharSequence subSequence(int start, int end) { return new SpannableString(text.substring(start, end)); }
    @Override public String toString() { return text; }
    @Override public void getChars(int start, int end, char[] to, int offset) { text.getChars(start, end, to, offset); }
    @Override public boolean equals(Object other) { return other instanceof SpannableString same && text.equals(same.text); }
    @Override public int hashCode() { return text.hashCode(); }

    @Override public void setSpan(Object what, int start, int end, int flags) {}
    @Override public void removeSpan(Object what) {}
    @SuppressWarnings("unchecked")
    @Override public <T> T[] getSpans(int start, int end, Class<T> type) { return (T[]) java.lang.reflect.Array.newInstance(type, 0); }
    @Override public int getSpanStart(Object what) { return -1; }
    @Override public int getSpanEnd(Object what) { return -1; }
    @Override public int getSpanFlags(Object what) { return 0; }
    @Override public int nextSpanTransition(int start, int limit, Class type) { return limit; }
}
