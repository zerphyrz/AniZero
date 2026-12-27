package androidx.core.os

import android.os.Bundle
import java.util.Locale

fun bundleOf(vararg pairs: Pair<String, Any?>) = Bundle().apply {
    pairs.forEach { (key, value) ->
        when (value) {
            null -> putString(key, null)
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
            is Double -> putDouble(key, value)
            is android.os.Parcelable -> putParcelable(key, value)
            is java.io.Serializable -> putSerializable(key, value)
        }
    }
}

class LocaleListCompat private constructor(private val locales: List<Locale>) {
    operator fun get(index: Int): Locale? = locales.getOrNull(index)
    fun size() = locales.size
    fun isEmpty() = locales.isEmpty()
    fun toLanguageTags() = locales.joinToString(",") { it.toLanguageTag() }

    companion object {
        fun getDefault() = LocaleListCompat(listOf(Locale.getDefault()))
        fun getAdjustedDefault() = getDefault()
        fun getEmptyLocaleList() = LocaleListCompat(emptyList())
        fun forLanguageTags(tags: String?) =
            LocaleListCompat(tags.orEmpty().split(',').filter { it.isNotBlank() }.map(Locale::forLanguageTag))
    }
}
