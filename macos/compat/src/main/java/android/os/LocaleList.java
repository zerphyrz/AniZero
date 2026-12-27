package android.os;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** The languages of the user, the first one is the one of the app. */
public final class LocaleList {
    private static final LocaleList EMPTY = new LocaleList();
    private final Locale[] locales;

    public LocaleList(Locale... locales) {
        this.locales = locales.clone();
    }

    public static LocaleList getDefault() {
        return new LocaleList(Locale.getDefault());
    }

    public static LocaleList getAdjustedDefault() {
        return getDefault();
    }

    public static void setDefault(LocaleList locales) {
        if (!locales.isEmpty()) Locale.setDefault(locales.get(0));
    }

    public static LocaleList getEmptyLocaleList() {
        return EMPTY;
    }

    public static LocaleList forLanguageTags(String tags) {
        if (tags == null || tags.isEmpty()) return EMPTY;
        return new LocaleList(Arrays.stream(tags.split(",")).map(Locale::forLanguageTag).toArray(Locale[]::new));
    }

    public Locale get(int index) {
        return index >= 0 && index < locales.length ? locales[index] : null;
    }

    public int size() {
        return locales.length;
    }

    public boolean isEmpty() {
        return locales.length == 0;
    }

    public int indexOf(Locale locale) {
        return Arrays.asList(locales).indexOf(locale);
    }

    public Locale getFirstMatch(String[] supported) {
        for (Locale locale : locales) {
            for (String tag : supported) {
                if (Locale.forLanguageTag(tag).getLanguage().equals(locale.getLanguage())) return locale;
            }
        }
        return get(0);
    }

    public String toLanguageTags() {
        return Arrays.stream(locales).map(Locale::toLanguageTag).collect(Collectors.joining(","));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LocaleList list && Arrays.equals(locales, list.locales);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(locales);
    }

    @Override
    public String toString() {
        return Arrays.toString(locales);
    }
}
