package eu.kanade.tachiyomi.ui.browse.manga.updateinfo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import eu.kanade.domain.custominfo.UpdateMangaInfo
import eu.kanade.presentation.entries.components.UpdateInfoDialog
import tachiyomi.domain.entries.manga.model.Manga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun UpdateMangaInfoDialog(
    manga: Manga,
    from: Manga,
    onDismissRequest: () -> Unit,
    onClickTitle: () -> Unit,
    onUpdated: () -> Unit,
) {
    val updateMangaInfo = remember { Injekt.get<UpdateMangaInfo>() }
    UpdateInfoDialog(
        isManga = true,
        onDismissRequest = onDismissRequest,
        onClickTitle = onClickTitle,
        onUpdate = { updateMangaInfo.await(manga, from, it) },
        onUpdated = onUpdated,
    )
}
