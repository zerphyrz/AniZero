package eu.kanade.tachiyomi.ui.main

import android.app.Activity
import android.os.Build
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.delegate.ThemingDelegate
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Makes the window Android shows while the app is opened the next time look like the empty app. The system
 * remembers this, as it can't ask the app for its theme before it runs.
 */
fun Activity.updateLaunchTheme(preferences: UiPreferences = Injekt.get()) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

    val isAmoled = preferences.themeDarkAmoled().get()
    val theme = when (preferences.themeMode().get()) {
        ThemeMode.LIGHT -> R.style.Theme_Tachiyomi_Launch_Light
        ThemeMode.DARK if isAmoled -> R.style.Theme_Tachiyomi_Launch_Black
        ThemeMode.DARK -> R.style.Theme_Tachiyomi_Launch_Dark
        ThemeMode.SYSTEM if isAmoled -> R.style.Theme_Tachiyomi_Launch_Amoled
        ThemeMode.SYSTEM -> ThemingDelegate.getThemeResIds(preferences.appTheme().get(), isAmoled = false).first()
    }
    splashScreen.setSplashScreenTheme(theme)
}
