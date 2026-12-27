package android.text;

public class Html {
    public static final int FROM_HTML_MODE_LEGACY = 0;
    public static final int FROM_HTML_MODE_COMPACT = 63;

    public static Spanned fromHtml(String source) {
        return fromHtml(source, 0);
    }

    public static Spanned fromHtml(String source, int flags) {
        return new PlainText(org.jsoup.Jsoup.parse(source.replaceAll("(?i)<br\\s*/?>|</p>", "\n")).wholeText());
    }

    public static String escapeHtml(CharSequence text) {
        return org.jsoup.nodes.Entities.escape(text.toString());
    }

    /** Text without its markup, which is all that extensions use. */
    private static final class PlainText implements Spanned {
        private final String text;

        PlainText(String text) {
            this.text = text;
        }

        @Override
        public <T> T[] getSpans(int start, int end, Class<T> type) {
            @SuppressWarnings("unchecked")
            T[] none = (T[]) java.lang.reflect.Array.newInstance(type, 0);
            return none;
        }

        @Override
        public int getSpanStart(Object tag) {
            return -1;
        }

        @Override
        public int getSpanEnd(Object tag) {
            return -1;
        }

        @Override
        public int getSpanFlags(Object tag) {
            return 0;
        }

        @Override
        public int nextSpanTransition(int start, int limit, Class type) {
            return limit;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.substring(start, end);
        }

        @Override
        public String toString() {
            return text;
        }
    }
}
