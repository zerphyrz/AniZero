package eu.kanade.tachiyomi.ui.reader.viewer.pager

import eu.kanade.tachiyomi.ui.reader.ReaderActivity

class L2RPagerViewer(activity: ReaderActivity) : PagerViewer(activity)

class R2LPagerViewer(activity: ReaderActivity) : PagerViewer(activity) {
    override val isReversed = true

    /** The pages are in the other order, so the next one is on the left. */
    override fun moveToNext() = moveLeft()

    override fun moveToPrevious() = moveRight()
}

class VerticalPagerViewer(activity: ReaderActivity) : PagerViewer(activity) {
    override val isVertical = true
}
