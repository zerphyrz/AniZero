package eu.kanade.tachiyomi.ui.download.manga

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import eu.kanade.domain.custominfo.displayName
import eu.kanade.domain.custominfo.displayTitle
import eu.kanade.tachiyomi.data.download.manga.model.MangaDownload
import eu.kanade.tachiyomi.ui.download.DownloadInfo
import eu.kanade.tachiyomi.ui.download.DownloadQueue
import eu.kanade.tachiyomi.ui.download.DownloadSection
import kotlinx.coroutines.CoroutineScope

@Suppress("UNUSED_PARAMETER")
@Composable
fun MangaDownloadQueueScreen(
    contentPadding: PaddingValues,
    scope: CoroutineScope,
    screenModel: MangaDownloadQueueScreenModel,
    downloadList: List<MangaDownloadHeaderItem>,
    nestedScrollConnection: NestedScrollConnection,
) {
    DownloadQueue(
        sections = downloadList.map { header ->
            DownloadSection(header.id, header.name, header.subItems.map { it.download })
        },
        id = { it.chapter.id },
        series = { it.manga.id },
        info = { info(it) },
        onReorder = screenModel::reorder,
        onCancel = screenModel::cancel,
        contentPadding = contentPadding,
        nestedScrollConnection = nestedScrollConnection,
    )
}

@Composable
private fun info(download: MangaDownload): DownloadInfo {
    val status by download.statusFlow.collectAsState()
    // Waiting for the pages takes power, only the ones being downloaded have any
    val progress = if (status == MangaDownload.State.DOWNLOADING) {
        download.progressFlow.collectAsState(0).value
    } else {
        download.progress
    }
    val pages = download.pages.takeIf { status != MangaDownload.State.NOT_DOWNLOADED }
    return DownloadInfo(
        title = download.manga.displayTitle,
        subtitle = download.chapter.displayName,
        progress = if (pages.isNullOrEmpty()) 0f else progress / 100f,
        text = pages?.let { "${download.downloadedImages}/${it.size}" }.orEmpty(),
    )
}
