package eu.kanade.tachiyomi.ui.download.manga

import eu.kanade.tachiyomi.data.download.manga.model.MangaDownload

data class MangaDownloadItem(val download: MangaDownload)

/** The downloads of one source. */
data class MangaDownloadHeaderItem(val id: Long, val name: String, val subItems: List<MangaDownloadItem>)
