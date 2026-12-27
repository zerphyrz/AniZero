package eu.kanade.tachiyomi.util.system

import android.content.Context
import androidx.fragment.app.FragmentActivity
import app.anizero.mac.MacHelper
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/** Asks for Touch ID, the Apple Watch or the password of the Mac. */
object AuthenticatorUtil {
    var isAuthenticating = false

    suspend fun FragmentActivity.authenticate(
        title: String,
        @Suppress("UNUSED_PARAMETER") subtitle: String? = stringResource(MR.strings.confirm_lock_change),
    ): Boolean {
        if (!isAuthenticationSupported()) return true
        isAuthenticating = true
        return try {
            MacHelper.authenticate(title)
        } finally {
            isAuthenticating = false
        }
    }

    @Suppress("UnusedReceiverParameter")
    fun Context.isAuthenticationSupported(): Boolean = MacHelper.isAvailable
}
