package androidx.compose.foundation.layout

import androidx.compose.runtime.Composable

/** There is no keyboard on the screen. */
val WindowInsets.Companion.isImeVisible: Boolean
    @Composable get() = false
