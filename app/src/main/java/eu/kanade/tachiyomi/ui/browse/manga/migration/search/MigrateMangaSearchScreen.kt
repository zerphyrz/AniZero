package eu.kanade.tachiyomi.ui.browse.manga.migration.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.manga.MigrateMangaSearchScreen
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.browse.manga.updateinfo.UpdateMangaInfoDialog
import eu.kanade.tachiyomi.ui.entries.manga.MangaScreen

/**
 * @param updateInfo whether to copy the info of the chosen manga to show it on this one, instead of migrating to it.
 */
class MigrateMangaSearchScreen(
    private val mangaId: Long,
    private val updateInfo: Boolean = false,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow

        val screenModel =
            rememberScreenModel { MigrateMangaSearchScreenModel(mangaId = mangaId, updateInfo = updateInfo) }
        val state by screenModel.state.collectAsState()

        val dialogScreenModel = rememberScreenModel {
            MangaMigrateSearchScreenDialogScreenModel(
                mangaId = mangaId,
            )
        }
        val dialogState by dialogScreenModel.state.collectAsState()

        MigrateMangaSearchScreen(
            state = state,
            fromSourceId = dialogState.manga?.source,
            navigateUp = navigator::pop,
            onChangeSearchQuery = screenModel::updateSearchQuery,
            onSearch = { screenModel.search() },
            getManga = { screenModel.getManga(it) },
            onChangeSearchFilter = screenModel::setSourceFilter,
            onToggleResults = screenModel::toggleFilterResults,
            onClickSource = {
                navigator.push(
                    MangaSourceSearchScreen(dialogState.manga!!, it.id, state.searchQuery, updateInfo),
                )
            },
            onClickItem = {
                dialogScreenModel.setDialog(
                    MangaMigrateSearchScreenDialogScreenModel.Dialog.Migrate(it),
                )
            },
            onLongClickItem = { navigator.push(MangaScreen(it.id, true)) },
        )

        when (val dialog = dialogState.dialog) {
            is MangaMigrateSearchScreenDialogScreenModel.Dialog.Migrate -> {
                if (updateInfo) {
                    UpdateMangaInfoDialog(
                        manga = dialogState.manga!!,
                        from = dialog.manga,
                        onDismissRequest = { dialogScreenModel.setDialog(null) },
                        onClickTitle = { navigator.push(MangaScreen(dialog.manga.id, true)) },
                        onUpdated = { navigator.popUntil { it is MangaScreen } },
                    )
                    return
                }
                MigrateMangaDialog(
                    oldManga = dialogState.manga!!,
                    newManga = dialog.manga,
                    screenModel = rememberScreenModel { MigrateMangaDialogScreenModel() },
                    onDismissRequest = { dialogScreenModel.setDialog(null) },
                    onClickTitle = {
                        navigator.push(MangaScreen(dialog.manga.id, true))
                    },
                    onPopScreen = {
                        if (navigator.lastItem is MangaScreen) {
                            val lastItem = navigator.lastItem
                            navigator.popUntil { navigator.items.contains(lastItem) }
                            navigator.push(MangaScreen(dialog.manga.id))
                        } else {
                            navigator.replace(MangaScreen(dialog.manga.id))
                        }
                    },
                )
            }
            else -> {}
        }
    }
}
