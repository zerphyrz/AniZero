package eu.kanade.tachiyomi.ui.browse.manga.migration.search

import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.browse.manga.source.globalsearch.MangaSearchScreenModel
import eu.kanade.tachiyomi.ui.browse.manga.source.globalsearch.MangaSourceFilter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.custominfo.service.ReleaseName
import tachiyomi.domain.entries.manga.interactor.GetManga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MigrateMangaSearchScreenModel(
    val mangaId: Long,
    private val updateInfo: Boolean = false,
    initialExtensionFilter: String = "",
    getManga: GetManga = Injekt.get(),
) : MangaSearchScreenModel() {

    init {
        extensionFilter = initialExtensionFilter
        if (updateInfo && pinnedSources.isEmpty()) {
            mutableState.update { it.copy(sourceFilter = MangaSourceFilter.All) }
        }
        screenModelScope.launch {
            val manga = getManga.await(mangaId)!!
            mutableState.update {
                it.copy(
                    fromSourceId = manga.source,
                    // Torrents have the names of releases, which aren't found in other sources
                    searchQuery = if (updateInfo) ReleaseName.parseTitle(manga.title) else manga.title,
                )
            }

            search()
        }
    }

    override fun getEnabledSources(): List<CatalogueSource> {
        return super.getEnabledSources()
            .filter { state.value.sourceFilter != MangaSourceFilter.PinnedOnly || "${it.id}" in pinnedSources }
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
