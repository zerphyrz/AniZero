package eu.kanade.tachiyomi.ui.browse.anime.updateinfo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import eu.kanade.domain.custominfo.UpdateAnimeInfo
import eu.kanade.presentation.entries.components.UpdateInfoDialog
import tachiyomi.domain.entries.anime.model.Anime
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun UpdateAnimeInfoDialog(
    anime: Anime,
    from: Anime,
    onDismissRequest: () -> Unit,
    onClickTitle: () -> Unit,
    onUpdated: () -> Unit,
) {
    val updateAnimeInfo = remember { Injekt.get<UpdateAnimeInfo>() }
    UpdateInfoDialog(
        isManga = false,
        onDismissRequest = onDismissRequest,
        onClickTitle = onClickTitle,
        onUpdate = { updateAnimeInfo.await(anime, from, it) },
        onUpdated = onUpdated,
    )
}
