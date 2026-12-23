@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.data.database.models.manga

import eu.kanade.tachiyomi.source.model.SChapterImpl

class ChapterImpl : SChapterImpl(), Chapter {

    override var id: Long? = null

    override var manga_id: Long? = null

    override var read: Boolean = false

    override var bookmark: Boolean = false

    override var last_page_read: Int = 0

    override var date_fetch: Long = 0

    override var source_order: Int = 0

    override var last_modified: Long = 0

    override var version: Long = 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false

        val chapter = other as Chapter
        if (url != chapter.url) return false
        return id == chapter.id
    }

    override fun hashCode(): Int {
        return url.hashCode() + id.hashCode()
    }
}
