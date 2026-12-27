package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters

/** Shows the pages in one of the reading modes. */
interface Viewer {
    @Composable
    fun Content()

    /** Called when leaving the reader or swapping viewers. */
    fun destroy() {}

    /** Sets the given [chapters] as active. */
    fun setChapters(chapters: ViewerChapters)

    fun moveToPage(page: ReaderPage)

    /** @return whether the key was used */
    fun handleKeyEvent(event: KeyEvent): Boolean

    /** Makes the page [factor] times as large as it is now, for the gesture of the trackpad. */
    fun zoom(factor: Float)
}
