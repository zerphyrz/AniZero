package androidx.appcompat.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import app.anizero.mac.MacPreferences
import java.util.Locale

object AppCompatDelegate {
    const val MODE_NIGHT_FOLLOW_SYSTEM = -1
    const val MODE_NIGHT_NO = 1
    const val MODE_NIGHT_YES = 2

    private val preferences by lazy { MacPreferences("window") }
    private val system = Locale.getDefault()

    var nightMode by mutableStateOf(MODE_NIGHT_FOLLOW_SYSTEM)
        private set

    /** Changes with the language, so that the window can draw all texts again. */
    var language by mutableStateOf("")
        private set

    fun setDefaultNightMode(mode: Int) {
        nightMode = mode
    }

    fun getApplicationLocales() = LocaleListCompat.forLanguageTags(preferences.getString("language", ""))

    fun setApplicationLocales(locales: LocaleListCompat) {
        preferences.edit().putString("language", locales.toLanguageTags()).commit()
        applyLocale()
    }

    fun applyLocale() {
        Locale.setDefault(getApplicationLocales()[0] ?: system)
        language = Locale.getDefault().toLanguageTag()
    }
}
