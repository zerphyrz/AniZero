@file:JvmName("MacPlatformKt")

package androidx.compose.ui.platform

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.anizero.mac.MacContext
import app.anizero.mac.MacResources

val LocalContext = staticCompositionLocalOf<Context> { MacContext }

/** The window provides the real size. */
val LocalConfiguration = compositionLocalOf<Configuration> { MacResources.configuration }

val LocalView = staticCompositionLocalOf<View> { View(MacContext) }
