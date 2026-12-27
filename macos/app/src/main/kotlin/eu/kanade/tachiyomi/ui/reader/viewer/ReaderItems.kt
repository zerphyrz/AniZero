package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters

/**
 * What can be scrolled through: the pages of the chapter, the ones next to it of the chapters before and
 * after, and what's shown between chapters.
 *
 * @param inserted the second halves of pages that were split, by the page before them
 */
fun readerItems(
    chapters: ViewerChapters,
    forceTransition: Boolean,
    inserted: Map<Int, InsertPage> = emptyMap(),
): List<Any> = buildList {
    // Forces chapter transition if there is missing chapters
    val prevHasMissingChapters = calculateChapterGap(chapters.currChapter, chapters.prevChapter) > 0
    val nextHasMissingChapters = calculateChapterGap(chapters.nextChapter, chapters.currChapter) > 0

    // Only the last few pages, because it'll be the current chapter when one of them is selected
    chapters.prevChapter?.pages?.let { addAll(it.takeLast(2)) }
    if (prevHasMissingChapters || forceTransition || chapters.prevChapter?.state !is ReaderChapter.State.Loaded) {
        add(ChapterTransition.Prev(chapters.currChapter, chapters.prevChapter))
    }
    chapters.currChapter.pages?.forEach { page ->
        add(page)
        inserted[page.index]?.let(::add)
    }
    if (nextHasMissingChapters || forceTransition || chapters.nextChapter?.state !is ReaderChapter.State.Loaded) {
        add(ChapterTransition.Next(chapters.currChapter, chapters.nextChapter))
    }
    chapters.nextChapter?.pages?.let { addAll(it.take(2)) }
}
