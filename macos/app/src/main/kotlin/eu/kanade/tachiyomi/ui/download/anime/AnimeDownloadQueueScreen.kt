package eu.kanade.tachiyomi.ui.download.anime

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalContext
import eu.kanade.domain.custominfo.displayName
import eu.kanade.domain.custominfo.displayTitle
import eu.kanade.tachiyomi.data.download.anime.model.AnimeDownload
import eu.kanade.tachiyomi.data.download.anime.transferDetails
import eu.kanade.tachiyomi.ui.download.DownloadInfo
import eu.kanade.tachiyomi.ui.download.DownloadQueue
import eu.kanade.tachiyomi.ui.download.DownloadSection
import kotlinx.coroutines.CoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR

@Suppress("UNUSED_PARAMETER")
@Composable
fun AnimeDownloadQueueScreen(
    contentPadding: PaddingValues,
    scope: CoroutineScope,
    screenModel: AnimeDownloadQueueScreenModel,
    downloadList: List<AnimeDownloadHeaderItem>,
    nestedScrollConnection: NestedScrollConnection,
) {
    DownloadQueue(
        sections = downloadList.map { header ->
            DownloadSection(header.id, header.name, header.subItems.map { it.download })
        },
        id = { it.episode.id },
        series = { it.anime.id },
        info = { info(it) },
        onReorder = screenModel::reorder,
        onCancel = screenModel::cancel,
        contentPadding = contentPadding,
        nestedScrollConnection = nestedScrollConnection,
    )
}

@Composable
private fun info(download: AnimeDownload): DownloadInfo {
    val context = LocalContext.current
    // Changes several times each second, the text is made anew each time
    val progress by download.progressFlow.collectAsState(download.progress)
    val status by download.statusFlow.collectAsState()
    val details = download.transferDetails(context)
    val text = when {
        download.error != null -> context.stringResource(AYMR.strings.download_error)
        download.video == null && status != AnimeDownload.State.DOWNLOADING -> ""
        progress > 0 -> listOfNotNull(
            context.stringResource(AYMR.strings.episode_download_progress, progress),
            details.firstOrNull(),
        ).joinToString(" • ")
        details.isNotEmpty() -> details.first()
        download.isTorrent -> context.stringResource(AYMR.strings.torrent_finding_peers)
        else -> context.stringResource(MR.strings.update_check_notification_download_in_progress)
    }
    return DownloadInfo(
        title = download.anime.displayTitle,
        subtitle = download.error ?: download.episode.displayName,
        progress = if (progress == 0 && status == AnimeDownload.State.DOWNLOADING) null else progress / 100f,
        text = text,
    )
}
