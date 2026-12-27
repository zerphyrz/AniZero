package eu.kanade.tachiyomi.ui.reader.viewer.pager

import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.viewer.PageError
import eu.kanade.tachiyomi.ui.reader.viewer.PageImage
import eu.kanade.tachiyomi.ui.reader.viewer.PageProgress
import eu.kanade.tachiyomi.ui.reader.viewer.PageState
import eu.kanade.tachiyomi.ui.reader.viewer.PageTransition
import eu.kanade.tachiyomi.ui.reader.viewer.PageZoom
import eu.kanade.tachiyomi.ui.reader.viewer.Viewer
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import eu.kanade.tachiyomi.ui.reader.viewer.animated
import eu.kanade.tachiyomi.ui.reader.viewer.drawPage
import eu.kanade.tachiyomi.ui.reader.viewer.pageClicks
import eu.kanade.tachiyomi.ui.reader.viewer.readerItems
import eu.kanade.tachiyomi.ui.reader.viewer.rememberPage
import eu.kanade.tachiyomi.ui.reader.viewer.turnsPages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import tachiyomi.core.common.util.system.ImageUtil
import kotlin.math.min

/** Shows one page after another. */
abstract class PagerViewer(val activity: ReaderActivity) : Viewer {
    open val isReversed = false
    open val isVertical = false

    private val scope = MainScope()

    val config = PagerConfig(this, scope)

    private var items by mutableStateOf(emptyList<Any>())
    private val pager = PagerState { items.size }
    private var chapters: ViewerChapters? = null

    /** The second halves of double pages by the index of the page, and the chapter they belong to. */
    private val inserted = mutableMapOf<ReaderChapter, MutableMap<Int, InsertPage>>()

    private var currentPage: Any? = null
    private var nextTransition: ChapterTransition.Next? = null

    /** Set while the pages move, changing them then would make them jump. */
    private var awaitingIdle: ViewerChapters? = null

    /** Raised when the settings of the images change. */
    private var version by mutableIntStateOf(0)

    private val zooms = mutableMapOf<Any, PageZoom>()
    private val zoom get() = currentPage?.let(zooms::get)

    /** In the composition, only there things can move. */
    private var animations: CoroutineScope? = null
    private var moving: Job? = null
    private var target = 0

    init {
        config.imagePropertyChangedListener = { version++ }
        config.dualPageSplitChangedListener = { enabled ->
            if (!enabled) {
                inserted.clear()
                chapters?.let(::show)
            }
        }
        config.navigationModeChangedListener = {
            activity.showNavigation(config.navigator, config.navigationOverlayOnStart || config.forceNavigationOverlay)
        }
    }

    override fun destroy() = scope.cancel()

    override fun setChapters(chapters: ViewerChapters) {
        if (pager.isScrollInProgress) awaitingIdle = chapters else show(chapters)
    }

    private fun show(chapters: ViewerChapters) {
        val isFirst = items.isEmpty()
        this.chapters = chapters
        inserted.keys.retainAll(setOfNotNull(chapters.prevChapter, chapters.currChapter, chapters.nextChapter))
        val new = readerItems(
            chapters = chapters,
            forceTransition = config.alwaysShowChapterTransition || currentPage is ChapterTransition,
            inserted = inserted[chapters.currChapter].orEmpty(),
        )
        nextTransition = ChapterTransition.Next(chapters.currChapter, chapters.nextChapter)
        change(if (isReversed) new.asReversed().toList() else new)
        if (isFirst) {
            val pages = chapters.currChapter.pages ?: return
            moveToPage(pages[min(chapters.currChapter.requestedPage, pages.lastIndex)])
        }
    }

    /** Uses the [new] pages, the one that's shown stays. */
    private fun change(new: List<Any>) {
        val current = items.getOrNull(pager.currentPage)
        items = new
        val index = new.indexOf(current)
        if (index != -1 && index != pager.currentPage) jumpTo(index)
    }

    private fun jumpTo(index: Int) {
        moving?.cancel()
        target = index
        pager.requestScrollToPage(index)
    }

    override fun moveToPage(page: ReaderPage) {
        val index = items.indexOf(page)
        if (index == -1) return
        jumpTo(index)
        select(index)
    }

    private fun select(index: Int) {
        val page = items.getOrNull(index) ?: return
        if (page == currentPage) return
        val previous = currentPage
        val allowPreload = checkAllowPreload(page as? ReaderPage)
        val forward = when {
            previous is ReaderPage && page is ReaderPage ->
                if (page.number == previous.number) page is InsertPage else page.number > previous.number
            previous is ChapterTransition.Prev && page is ReaderPage -> false
            else -> true
        }
        currentPage = page
        when (page) {
            is ReaderPage -> onReaderPageSelected(page, allowPreload, forward)
            is ChapterTransition -> onTransitionSelected(page)
        }
    }

    private fun checkAllowPreload(page: ReaderPage?): Boolean {
        // From a transition, or the first page that's opened
        page ?: return true
        val current = currentPage ?: return true
        return when (page.chapter) {
            (current as? ChapterTransition.Next)?.to -> true
            (current as? ReaderPage)?.chapter -> true
            nextTransition?.to -> true
            else -> false
        }
    }

    private fun onReaderPageSelected(page: ReaderPage, allowPreload: Boolean, forward: Boolean) {
        val pages = page.chapter.pages ?: return
        activity.onPageSelected(page)
        if (config.landscapeZoom) {
            animations?.launch {
                delay(LANDSCAPE_ZOOM_DELAY)
                if (currentPage == page) zooms[page]?.zoomLandscape(config.imageZoomType, forward)
            }
        }
        // It would make the pages jump
        if (page is InsertPage) return
        // Preload next chapter once we're within the last 5 pages of the current chapter
        if (pages.size - page.number < 5 && allowPreload && page.chapter == chapters?.currChapter) {
            nextTransition?.to?.let(activity::requestPreloadChapter)
        }
    }

    private fun onTransitionSelected(transition: ChapterTransition) {
        val to = transition.to
        if (to != null) {
            activity.requestPreloadChapter(to)
        } else if (transition is ChapterTransition.Next) {
            // No more chapters, show menu because the user is probably going to close the reader
            activity.showMenu()
        }
    }

    open fun moveToNext() = moveRight()

    open fun moveToPrevious() = moveLeft()

    protected fun moveRight() = move(1)

    protected fun moveLeft() = move(-1)

    private fun move(change: Int) {
        val scope = animations ?: return
        val zoom = zoom
        val canPan = zoom != null && if (change > 0) zoom.canPanRight() else zoom.canPanLeft()
        if (canPan && config.navigateToPan && !isVertical) {
            moving?.cancel()
            moving = scope.launch { zoom!!.panPage(right = change > 0) }
            return
        }
        // Several fast clicks go several pages, not to the next one of where the animation is
        val from = if (moving?.isActive == true) target else pager.currentPage
        val to = (from + change).coerceIn(items.indices)
        if (to == pager.currentPage && moving?.isActive != true) return
        moving?.cancel()
        target = to
        moving = scope.launch {
            if (config.usePageTransitions) pager.animateScrollToPage(to) else pager.scrollToPage(to)
        }
    }

    override fun handleKeyEvent(event: KeyEvent): Boolean {
        val action: () -> Unit = when (event.key) {
            Key.DirectionRight -> if (event.isCtrlPressed) ::moveToNext else ::moveRight
            Key.DirectionLeft -> if (event.isCtrlPressed) ::moveToPrevious else ::moveLeft
            Key.DirectionDown, Key.PageDown -> ::moveToNext
            Key.DirectionUp, Key.PageUp -> ::moveToPrevious
            Key.Spacebar -> if (event.isShiftPressed) ::moveToPrevious else ::moveToNext
            Key.Menu, Key.M, Key.Enter -> activity::toggleMenu
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) action()
        return true
    }

    override fun zoom(factor: Float) {
        zoom?.zoomBy(factor)
        activity.hideMenu()
    }

    private fun onClick(position: Offset, size: IntSize) {
        when (config.navigator.getAction(PointF(position.x / size.width, position.y / size.height))) {
            NavigationRegion.MENU -> activity.toggleMenu()
            NavigationRegion.NEXT -> moveToNext()
            NavigationRegion.PREV -> moveToPrevious()
            NavigationRegion.RIGHT -> moveRight()
            NavigationRegion.LEFT -> moveLeft()
        }
    }

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        DisposableEffect(scope) {
            animations = scope
            onDispose { animations = null }
        }
        LaunchedEffect(Unit) {
            // The page is there before the animation to it ends
            snapshotFlow { pager.currentPage to items }.distinctUntilChanged().collect { (page, items) ->
                if (items.isEmpty()) return@collect
                if (items[page.coerceIn(items.indices)] != currentPage) {
                    if (!activity.isScrollingThroughPages) activity.hideMenu()
                    select(page)
                }
            }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { pager.isScrollInProgress }.collect { isMoving ->
                if (isMoving) return@collect
                awaitingIdle?.let(::show)
                awaitingIdle = null
            }
        }

        var size by remember { mutableStateOf(IntSize.Zero) }
        val modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .turnsPages(
                pan = { zoom?.panBy(it.x, it.y) == true },
                zoom = { factor, focus -> zoom?.run { zoomTo(scale * factor, focus) } },
                // In the direction of the swipe when it's sideways, or else the direction of reading
                turn = { change, isSideways ->
                    if (isSideways && !isVertical) {
                        move(change)
                    } else if (change > 0) {
                        moveToNext()
                    } else {
                        moveToPrevious()
                    }
                },
            )
            .pointerInput(Unit) { detectDragGestures { _, drag -> zoom?.panBy(drag.x, drag.y) } }
            .pageClicks(
                key = this,
                onClick = { onClick(it, size) },
                onDoubleClick = { position ->
                    zoom?.let { scope.launch { it.toggle(position, config.doubleTapAnimDuration) } }
                    activity.hideMenu()
                },
                onLongClick = {
                    val page = currentPage
                    if (page is ReaderPage && config.longTapEnabled) activity.onPageLongTap(page)
                },
            )
        val key: (Int) -> Any = { items[it] }
        if (isVertical) {
            VerticalPager(pager, modifier, beyondViewportPageCount = 1, userScrollEnabled = false, key = key) {
                Item(items[it])
            }
        } else {
            HorizontalPager(pager, modifier, beyondViewportPageCount = 1, userScrollEnabled = false, key = key) {
                Item(items[it])
            }
        }
    }

    @Composable
    private fun Item(item: Any) {
        when (item) {
            is ReaderPage -> PageItem(item)
            is ChapterTransition -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PageTransition(item, activity, Modifier.verticalScroll(rememberScrollState()))
            }
        }
    }

    @Composable
    private fun PageItem(page: ReaderPage) {
        when (val state = rememberPage(page, version) { isDouble -> options(page, isDouble) }) {
            is PageState.Loading -> PageProgress(state.progress, Modifier.fillMaxSize())
            is PageState.Failed -> PageError(page, activity, Modifier.fillMaxSize())
            is PageState.Ready -> Picture(page, state.image)
        }
    }

    private fun options(page: ReaderPage, isDouble: Boolean): PageImage.Options {
        val rotation = when {
            !config.dualPageRotateToFit -> 0
            config.dualPageRotateToFitInvert -> -1
            else -> 1
        }
        val isSplit = config.dualPageSplit && rotation == 0 && (page is InsertPage || isDouble)
        if (isSplit && page !is InsertPage) activity.runOnUiThread { insertHalf(page) }
        val isLeft = (this is L2RPagerViewer) != (page is InsertPage) != config.dualPageInvert
        return PageImage.Options(
            cropBorders = config.imageCropBorders,
            half = when {
                !isSplit -> null
                isLeft -> ImageUtil.Side.LEFT
                else -> ImageUtil.Side.RIGHT
            },
            rotation = rotation,
            findBackground = config.automaticBackground,
        )
    }

    /** Adds the second half of a double page behind it. */
    private fun insertHalf(page: ReaderPage) {
        val halves = inserted.getOrPut(page.chapter, ::mutableMapOf)
        if (page.index in halves) return
        val half = InsertPage(page)
        halves[page.index] = half
        // The one of the next chapter is used once that chapter is the current one
        if (page.chapter != chapters?.currChapter) return
        val index = items.indexOf(page)
        if (index == -1) return
        change(items.toMutableList().apply { add(if (isReversed) index else index + 1, half) })
    }

    @Composable
    private fun Picture(page: ReaderPage, image: PageImage) {
        val zoom = remember(image) { PageZoom() }
        DisposableEffect(zoom) {
            zooms[page] = zoom
            onDispose { if (zooms[page] === zoom) zooms.remove(page) }
        }
        val images by animated(image)
        val scaleType = remember(version) { config.imageScaleType }
        val start = remember(version) { config.imageZoomType }
        Canvas(
            Modifier.fillMaxSize().clipToBounds()
                .onSizeChanged { zoom.fit(it, image.width, image.height, scaleType, start) },
        ) {
            zoom.fit(IntSize(size.width.toInt(), size.height.toInt()), image.width, image.height, scaleType, start)
            image.background?.let { drawRect(Color(it)) }
            var y = zoom.y
            images.forEach {
                val height = it.height * zoom.scale
                drawPage(it, zoom.x, y, it.width * zoom.scale, height)
                y += height
            }
        }
    }

    private companion object {
        const val LANDSCAPE_ZOOM_DELAY = 500L
    }
}
