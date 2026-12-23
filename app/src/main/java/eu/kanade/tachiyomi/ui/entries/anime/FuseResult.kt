package eu.kanade.tachiyomi.ui.entries.anime

import android.app.Application
import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.entries.anime.interactor.FuseAnime
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Runs [block] of [FuseAnime] and shows whether it worked. */
internal suspend fun showFuseResult(doneMessage: StringResource, block: suspend () -> Unit) {
    val context = Injekt.get<Application>()
    val message = try {
        block()
        context.stringResource(doneMessage)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        context.logcat(LogPriority.ERROR, e) { "Failed to fuse or unfuse anime" }
        when ((e as? FuseAnime.FuseException)?.error) {
            FuseAnime.Error.Unsupported -> context.stringResource(AYMR.strings.fuse_error_unsupported)
            FuseAnime.Error.Downloading -> context.stringResource(AYMR.strings.fuse_error_downloading)
            FuseAnime.Error.MoveFailed -> context.stringResource(AYMR.strings.fuse_error_move)
            null -> with(context) { e.formattedMessage }
        }
    }
    withUIContext { context.toast(message) }
}
