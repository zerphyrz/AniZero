package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.viewer.PageError
import eu.kanade.tachiyomi.ui.reader.viewer.PageImage
import eu.kanade.tachiyomi.ui.reader.viewer.PageProgress
import eu.kanade.tachiyomi.ui.reader.viewer.PageState
import eu.kanade.tachiyomi.ui.reader.viewer.PageTransition
import eu.kanade.tachiyomi.ui.reader.viewer.Viewer
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import eu.kanade.tachiyomi.ui.reader.viewer.animated
import eu.kanade.tachiyomi.ui.reader.viewer.drawPage
import eu.kanade.tachiyomi.ui.reader.viewer.pageClicks
import eu.kanade.tachiyomi.ui.reader.viewer.readerItems
import eu.kanade.tachiyomi.ui.reader.viewer.rememberPage
import eu.kanade.tachiyomi.ui.reader.viewer.zooms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import tachiyomi.core.common.util.system.ImageUtil
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Shows the pages below each other. */
class WebtoonViewer(val activity: ReaderActivity, val isContinuous: Boolean = true) : Viewer {
    private val scope = MainScope()

    val config = WebtoonConfig(scope)

    private var items by mutableStateOf(emptyList<Any>())
    private val list = LazyListState()
    private var currentChapter: ReaderChapter? = null
    private var currentPage: Any? = null

    /** Raised when the settings of the images change. */
    private var version by mutableIntStateOf(0)

    /** Width by height of the pages that were loaded, so that they have their size before they're loaded again. */
    private val ratios = mutableMapOf<ReaderPage, Float>()

    private var scale by mutableFloatStateOf(1f)

    /** How far the pages are moved to the side when they're wider than the window. */
    private var side by mutableFloatStateOf(0f)
    private var size by mutableStateOf(IntSize.Zero)

    private var animations: CoroutineScope? = null

    private val threshold = Injekt.get<ReaderPreferences>().readerHideThreshold().get().threshold

    init {
        config.imagePropertyChangedListener = {
            ratios.clear()
            version++
        }
        config.zoomPropertyChangedListener = { if (scale < 1) zoomTo(1f) }
        config.navigationModeChangedListener = {
            activity.showNavigation(config.navigator, config.navigationOverlayOnStart || config.forceNavigationOverlay)
        }
    }

    override fun destroy() = scope.cancel()

    override fun setChapters(chapters: ViewerChapters) {
        val isFirst = items.isEmpty()
        currentChapter = chapters.currChapter
        val new = readerItems(chapters, config.alwaysShowChapterTransition || currentPage is ChapterTransition)
        val first = items.getOrNull(list.firstVisibleItemIndex)
        val offset = list.firstVisibleItemScrollOffset
        items = new
        val index = new.indexOf(first)
        if (index != -1) list.requestScrollToItem(index, offset)
        if (isFirst) {
            val pages = chapters.currChapter.pages ?: return
            moveToPage(pages[min(chapters.currChapter.requestedPage, pages.lastIndex)])
        }
    }

    override fun moveToPage(page: ReaderPage) {
        val index = items.indexOf(page)
        if (index == -1) return
        list.requestScrollToItem(index)
        select(page)
    }

    private fun select(item: Any) {
        if (item == currentPage) return
        val allowPreload = checkAllowPreload(item as? ReaderPage)
        currentPage = item
        when (item) {
            is ReaderPage -> {
                val pages = item.chapter.pages ?: return
                activity.onPageSelected(item)
                // Preload next chapter once we're within the last 5 pages of the current chapter
                if (pages.size - item.number < 5 && allowPreload && item.chapter == currentChapter) {
                    lastChapter()?.let(activity::requestPreloadChapter)
                }
            }
            is ChapterTransition -> item.to?.let(activity::requestPreloadChapter)
        }
    }

    private fun lastChapter() = when (val last = items.lastOrNull()) {
        is ChapterTransition.Next -> last.to
        is ReaderPage -> last.chapter
        else -> null
    }

    private fun checkAllowPreload(page: ReaderPage?): Boolean {
        // From a transition, or the first page that's opened
        page ?: return true
        val current = currentPage ?: return true
        return page.chapter == (current as? ReaderPage)?.chapter || page.chapter == lastChapter()
    }

    private fun onScrolled() {
        val info = list.layoutInfo
        if (info.visibleItemsInfo.isEmpty()) return
        // The last one whose end can be seen, or the one that fills the window
        val index = (
            info.visibleItemsInfo.lastOrNull { it.offset + it.size <= info.viewportEndOffset }
                ?: info.visibleItemsInfo.first()
            ).index
        val item = items.getOrNull(index) ?: return
        select(item)
        if (item is ChapterTransition.Next && item.to == null) activity.showMenu()
        (items.getOrNull(list.firstVisibleItemIndex) as? ChapterTransition.Prev)?.to
            ?.let(activity::requestPreloadChapter)
    }

    private fun scroll(direction: Int) {
        val distance = size.height * 3f / 4 * direction
        animations?.launch {
            if (config.usePageTransitions) list.animateScrollBy(distance) else list.scrollBy(distance)
        }
    }

    override fun handleKeyEvent(event: KeyEvent): Boolean {
        val action: () -> Unit = when (event.key) {
            Key.DirectionLeft, Key.DirectionUp, Key.PageUp -> {
                { scroll(-1) }
            }
            Key.DirectionRight, Key.DirectionDown, Key.PageDown -> {
                { scroll(1) }
            }
            Key.Spacebar -> {
                { scroll(if (event.isShiftPressed) -1 else 1) }
            }
            Key.Menu, Key.M, Key.Enter -> activity::toggleMenu
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) action()
        return true
    }

    override fun zoom(factor: Float) = zoomTo(scale * factor)

    private fun zoomTo(target: Float, focus: Offset = Offset(size.width / 2f, size.height / 2f)) {
        val new = target.coerceIn(if (config.zoomOutDisabled) 1f else MIN_SCALE, MAX_SCALE)
        val change = new / scale
        if (change == 1f) return
        // What's below the focus stays there
        val item = list.layoutInfo.visibleItemsInfo.lastOrNull { it.offset <= focus.y }
        side = (focus.x - size.width / 2f) * (1 - change) + side * change
        scale = new
        limitSide()
        if (item != null) {
            list.requestScrollToItem(item.index, ((focus.y - item.offset) * change - focus.y).roundToInt())
        }
    }

    private fun limitSide() {
        val limit = (size.width * (scale - 1) / 2).coerceAtLeast(0f)
        side = side.coerceIn(-limit, limit)
    }

    private fun onClick(position: Offset) {
        when (config.navigator.getAction(PointF(position.x / size.width, position.y / size.height))) {
            NavigationRegion.MENU -> activity.toggleMenu()
            NavigationRegion.NEXT, NavigationRegion.RIGHT -> scroll(1)
            NavigationRegion.PREV, NavigationRegion.LEFT -> scroll(-1)
        }
    }

    private fun onLongClick(position: Offset) {
        if (!config.longTapEnabled) return
        val index = list.layoutInfo.visibleItemsInfo
            .find { position.y >= it.offset && position.y < it.offset + it.size }?.index
        (items.getOrNull(index ?: return) as? ReaderPage)?.let(activity::onPageLongTap)
    }

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        DisposableEffect(scope) {
            animations = scope
            onDispose { animations = null }
        }
        LaunchedEffect(Unit) {
            var before = 0 to 0
            var moved = 0
            snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { now ->
                moved += if (now.first == before.first) now.second - before.second else 0
                if (abs(moved) > threshold || now.first != before.first) {
                    moved = 0
                    if (list.isScrollInProgress) activity.hideMenu()
                }
                before = now
            }
        }
        LaunchedEffect(Unit) { snapshotFlow { list.layoutInfo.visibleItemsInfo to items }.collect { onScrolled() } }

        BoxWithConstraints(
            Modifier.fillMaxSize().clipToBounds()
                .onSizeChanged {
                    size = it
                    limitSide()
                }
                .zooms(
                    zoom = { factor, focus -> zoomTo(scale * factor, focus) },
                    pan = {
                        side += it
                        limitSide()
                    },
                )
                .pointerInput(Unit) {
                    detectDragGestures { _, drag ->
                        side += drag.x
                        limitSide()
                        list.dispatchRawDelta(-drag.y)
                    }
                }
                .pageClicks(
                    key = this,
                    onClick = ::onClick,
                    onDoubleClick = { position: Offset -> zoomTo(if (scale == 1f) 2f else 1f, position) }
                        .takeIf { config.doubleTapZoom },
                    onLongClick = ::onLongClick,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            val windowHeight = maxHeight
            LazyColumn(
                state = list,
                modifier = Modifier.requiredWidth(maxWidth * scale).fillMaxSize()
                    .graphicsLayer { translationX = side },
            ) {
                items(items, key = { it }, contentType = { it is ReaderPage }) {
                    when (it) {
                        is ReaderPage -> PageItem(it, windowHeight)
                        is ChapterTransition -> PageTransition(it, activity)
                    }
                }
            }
        }
    }

    @Composable
    private fun PageItem(page: ReaderPage, windowHeight: Dp) {
        val sidePadding = remember(version) { config.sidePadding }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .padding(horizontal = maxWidth * (sidePadding / 100f))
                    .padding(bottom = if (isContinuous) 0.dp else 15.dp),
            ) {
                val size = ratios[page]?.let { Modifier.fillMaxWidth().aspectRatio(it) }
                    ?: Modifier.fillMaxWidth().height(windowHeight)
                when (val state = rememberPage(page, version) { options() }) {
                    is PageState.Loading -> PageProgress(state.progress, size)
                    is PageState.Failed -> PageError(page, activity, size)
                    is PageState.Ready -> Picture(page, state.image)
                }
            }
        }
    }

    private fun options(): PageImage.Options {
        val rotation = when {
            !config.dualPageRotateToFit -> 0
            config.dualPageRotateToFitInvert -> -1
            else -> 1
        }
        return PageImage.Options(
            cropBorders = config.imageCropBorders,
            stack = when {
                !config.dualPageSplit || rotation != 0 -> null
                config.dualPageInvert -> ImageUtil.Side.LEFT
                else -> ImageUtil.Side.RIGHT
            },
            rotation = rotation,
        )
    }

    @Composable
    private fun Picture(page: ReaderPage, image: PageImage) {
        val ratio = image.width.toFloat() / image.height
        ratios[page] = ratio
        val images by animated(image)
        Canvas(Modifier.fillMaxWidth().aspectRatio(ratio)) {
            val factor = size.width / image.width
            var y = 0f
            images.forEach {
                drawPage(it, 0f, y, it.width * factor, it.height * factor)
                y += it.height * factor
            }
        }
    }

    private companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 3f
    }
}
