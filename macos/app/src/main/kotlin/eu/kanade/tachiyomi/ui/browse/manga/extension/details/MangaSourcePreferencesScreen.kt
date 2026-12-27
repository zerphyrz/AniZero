package eu.kanade.tachiyomi.ui.browse.manga.extension.details

import androidx.compose.runtime.Composable
import eu.kanade.core.util.ifMangaSourcesLoaded
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import eu.kanade.tachiyomi.ui.browse.preferences.SourcePreferences
import tachiyomi.domain.source.manga.service.MangaSourceManager
import tachiyomi.presentation.core.screens.LoadingScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaSourcePreferencesScreen(val sourceId: Long) : Screen() {

    @Composable
    override fun Content() {
        if (!ifMangaSourcesLoaded()) {
            LoadingScreen()
            return
        }

        val source = Injekt.get<MangaSourceManager>().getOrStub(sourceId)
        SourcePreferences(
            title = source.toString(),
            preferences = (source as? ConfigurableSource)?.sourcePreferences(),
            setUp = { (source as? ConfigurableSource)?.setupPreferenceScreen(it) },
        )
    }
}
