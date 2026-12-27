package eu.kanade.tachiyomi.ui.download.anime

import eu.kanade.tachiyomi.data.download.anime.model.AnimeDownload

data class AnimeDownloadItem(val download: AnimeDownload)

/** The downloads of one source. */
data class AnimeDownloadHeaderItem(val id: Long, val name: String, val subItems: List<AnimeDownloadItem>)
