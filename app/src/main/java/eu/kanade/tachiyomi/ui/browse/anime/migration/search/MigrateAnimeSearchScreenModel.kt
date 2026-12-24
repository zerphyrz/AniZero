package eu.kanade.tachiyomi.ui.browse.anime.migration.search

import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.ui.browse.anime.source.globalsearch.AnimeSearchScreenModel
import eu.kanade.tachiyomi.ui.browse.anime.source.globalsearch.AnimeSourceFilter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.custominfo.service.ReleaseName
import tachiyomi.domain.entries.anime.interactor.GetAnime
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MigrateAnimeSearchScreenModel(
    val animeId: Long,
    private val updateInfo: Boolean = false,
    initialExtensionFilter: String = "",
    getAnime: GetAnime = Injekt.get(),
) : AnimeSearchScreenModel() {

    init {
        extensionFilter = initialExtensionFilter
        if (updateInfo && pinnedSources.isEmpty()) {
            mutableState.update { it.copy(sourceFilter = AnimeSourceFilter.All) }
        }
        screenModelScope.launch {
            val anime = getAnime.await(animeId)!!
            mutableState.update {
                it.copy(
                    fromSourceId = anime.source,
                    // Torrents have the names of releases, which aren't found in other sources
                    searchQuery = if (updateInfo) ReleaseName.parseTitle(anime.title) else anime.title,
                )
            }

            search()
        }
    }

    override fun getEnabledSources(): List<AnimeSource> {
        return super.getEnabledSources()
            .filter { state.value.sourceFilter != AnimeSourceFilter.PinnedOnly || "${it.id}" in pinnedSources }
            .sortedWith(
                compareBy(
                    // The info is wanted from another source
                    { (it.id == state.value.fromSourceId) == updateInfo },
                    { "${it.id}" !in pinnedSources },
                    { "${it.name.lowercase()} (${it.lang})" },
                ),
            )
    }
}
