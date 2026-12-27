package app.anizero.mac

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Locks the app when the settings say so, and hides the window from screenshots. */
object MacLock {
    private val preferences by lazy { Injekt.get<SecurityPreferences>() }

    var isLocked by mutableStateOf(MacHelper.isAvailable && preferences.useAuthenticator().get())
        private set

    private var hiddenAt = 0L

    private fun onVisible(isVisible: Boolean) {
        if (!preferences.useAuthenticator().get() ||
            !MacHelper.isAvailable ||
            AuthenticatorUtil.isAuthenticating
        ) {
            return
        }
        if (!isVisible) {
            hiddenAt = System.currentTimeMillis()
        } else if (hiddenAt != 0L) {
            val delay = preferences.lockAppAfter().get()
            if (delay >= 0 && System.currentTimeMillis() - hiddenAt >= delay * 60_000L) isLocked = true
            hiddenAt = 0
        }
    }

    @Composable
    fun Guard(content: @Composable () -> Unit) {
        LaunchedEffect(MacWindow.isVisible) { onVisible(MacWindow.isVisible) }
        LaunchedEffect(Unit) {
            val incognito = Injekt.get<BasePreferences>().incognitoMode()
            combine(preferences.secureScreen().changes(), incognito.changes()) { mode, isIncognito ->
                mode == SecurityPreferences.SecureScreenMode.ALWAYS ||
                    (mode == SecurityPreferences.SecureScreenMode.INCOGNITO && isIncognito)
            }.collect(MacWindow::setSecret)
        }
        if (isLocked) Locked() else content()
    }

    @Composable
    private fun Locked() {
        val scope = rememberCoroutineScope()
        val reason = stringResource(MR.strings.unlock_app_title, "AniZero")
        suspend fun unlock() {
            if (AuthenticatorUtil.isAuthenticating) return
            AuthenticatorUtil.isAuthenticating = true
            try {
                if (MacHelper.authenticate(reason)) isLocked = false
            } finally {
                AuthenticatorUtil.isAuthenticating = false
            }
        }
        LaunchedEffect(Unit) { unlock() }
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            Button(onClick = { scope.launch { unlock() } }) { Text(reason) }
        }
    }
}
