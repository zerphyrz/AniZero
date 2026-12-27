package androidx.core.text

object HtmlCompat {
    const val FROM_HTML_MODE_COMPACT = 63
    const val FROM_HTML_MODE_LEGACY = 0
}

fun String.parseAsHtml(flags: Int = HtmlCompat.FROM_HTML_MODE_LEGACY): CharSequence =
    org.jsoup.Jsoup.parse(replace(Regex("<br\\s*/?>|</p>"), "\n")).wholeText()
