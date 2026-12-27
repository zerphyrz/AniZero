package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.ChapterTransition
import eu.kanade.tachiyomi.data.download.manga.MangaDownloadManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.entries.manga.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

sealed interface PageState {
    data class Loading(val progress: Int) : PageState
    data class Ready(val image: PageImage) : PageState
    data object Failed : PageState
}

/**
 * Loads the page and keeps it while it's shown.
 *
 * @param version raised when the settings of the page change
 */
@Composable
fun rememberPage(page: ReaderPage, version: Int, options: (isDouble: Boolean) -> PageImage.Options): PageState {
    var state by remember(page) { mutableStateOf<PageState>(PageState.Loading(0)) }
    DisposableEffect(page) { onDispose { (state as? PageState.Ready)?.image?.close() } }
    LaunchedEffect(page, version) {
        val loader = page.chapter.pageLoader ?: return@LaunchedEffect
        fun change(new: PageState) {
            val old = state
            state = new
            if (old is PageState.Ready) old.image.close()
        }
        supervisorScope {
            launch(Dispatchers.IO) { loader.loadPage(page) }
            page.statusFlow.collectLatest { status ->
                when (status) {
                    Page.State.QUEUE, Page.State.LOAD_PAGE -> change(PageState.Loading(0))
                    Page.State.DOWNLOAD_IMAGE -> page.progressFlow.collect { change(PageState.Loading(it)) }
                    Page.State.READY -> {
                        val stream = page.stream ?: return@collectLatest
                        try {
                            var image: PageImage? = null
                            try {
                                withContext(Dispatchers.IO) {
                                    image = PageImage.decode(stream().use { it.readBytes() }, options)
                                }
                                change(PageState.Ready(image!!))
                                image = null
                            } finally {
                                // It's no longer needed when it was too slow
                                image?.close()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            logcat(LogPriority.ERROR, e) { "Failed to show page ${page.number}" }
                            change(PageState.Failed)
                        }
                    }
                    Page.State.ERROR -> change(PageState.Failed)
                }
            }
        }
    }
    return state
}

@Composable
fun PageProgress(progress: Int, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (progress > 0) {
            CircularProgressIndicator(progress = { progress / 100f })
        } else {
            CircularProgressIndicator()
        }
    }
}

@Composable
fun PageError(page: ReaderPage, activity: ReaderActivity, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialPadding, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(MR.strings.decode_image_error))
        Button(onClick = { page.chapter.pageLoader?.retryPage(page) }) {
            Text(stringResource(MR.strings.action_retry))
        }
        page.imageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
            TextButton(onClick = { activity.startActivity(WebViewActivity.newIntent(activity, url)) }) {
                Text(stringResource(MR.strings.action_open_in_web_view))
            }
        }
    }
}

private val MaterialPadding = 8.dp

/** What's shown between two chapters. */
@Composable
fun PageTransition(transition: ChapterTransition, activity: ReaderActivity, modifier: Modifier = Modifier) {
    val manga = activity.viewModel.manga ?: return
    val isDownloaded = remember(transition, manga) {
        manga.isLocal() ||
            transition.to?.chapter?.let {
                Injekt.get<MangaDownloadManager>().isChapterDownloaded(
                    chapterName = it.name,
                    chapterScanlator = it.scanlator,
                    mangaTitle = manga.title,
                    sourceId = manga.source,
                    skipCache = true,
                )
            } == true
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 128.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = 640.dp)) {
            ChapterTransition(
                transition = transition,
                currChapterDownloaded = transition.from.pageLoader?.isLocal == true,
                goingToChapterDownloaded = isDownloaded,
            )
        }
        val chapter = transition.to ?: return@Column
        val state by chapter.stateFlow.collectAsState()
        when (val current = state) {
            is ReaderChapter.State.Loading -> {
                CircularProgressIndicator()
                Text(stringResource(MR.strings.transition_pages_loading))
            }
            is ReaderChapter.State.Error -> {
                Text(stringResource(MR.strings.transition_pages_error, current.error.message ?: ""))
                Button(onClick = { activity.requestPreloadChapter(chapter) }) {
                    Text(stringResource(MR.strings.action_retry))
                }
            }
            else -> Unit
        }
    }
}
