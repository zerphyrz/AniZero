package eu.kanade.tachiyomi.ui.browse.anime.extension.details

import androidx.compose.runtime.Composable
import eu.kanade.core.util.ifAnimeSourcesLoaded
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.sourcePreferences
import eu.kanade.tachiyomi.ui.browse.preferences.SourcePreferences
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import tachiyomi.presentation.core.screens.LoadingScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeSourcePreferencesScreen(val sourceId: Long) : Screen() {

    @Composable
    override fun Content() {
        if (!ifAnimeSourcesLoaded()) {
            LoadingScreen()
            return
        }

        val source = Injekt.get<AnimeSourceManager>().getOrStub(sourceId)
        SourcePreferences(
            title = source.toString(),
            preferences = (source as? ConfigurableAnimeSource)?.sourcePreferences(),
            setUp = { (source as? ConfigurableAnimeSource)?.setupPreferenceScreen(it) },
        )
    }
}
