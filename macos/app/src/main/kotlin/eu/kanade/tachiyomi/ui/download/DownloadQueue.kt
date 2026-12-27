package eu.kanade.tachiyomi.ui.download

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.DropdownMenu
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen

/** The downloads of one source. */
class DownloadSection<T>(val id: Long, val name: String, val downloads: List<T>)

/** What a row shows. [progress] is null while it isn't known yet. */
class DownloadInfo(val title: String, val subtitle: String, val progress: Float?, val text: String)

/** The queue of the downloader, in which everything can be moved. */
@Composable
fun <T : Any> DownloadQueue(
    sections: List<DownloadSection<T>>,
    id: (T) -> Long,
    series: (T) -> Long,
    info: @Composable (T) -> DownloadInfo,
    onReorder: (List<T>) -> Unit,
    onCancel: (List<T>) -> Unit,
    contentPadding: PaddingValues,
    nestedScrollConnection: NestedScrollConnection,
) {
    Scaffold {
        if (sections.isEmpty()) {
            EmptyScreen(MR.strings.information_no_downloads, modifier = Modifier.padding(contentPadding))
            return@Scaffold
        }

        // Changed while something is dragged, and only then given to the downloader
        val shown = remember { mutableStateListOf<DownloadSection<T>>() }
        var draggedSection by remember { mutableStateOf(false) }
        val list = rememberLazyListState()
        val reorderable = rememberReorderableLazyListState(list) { from, to ->
            val fromKey = from.key as String
            val toKey = to.key as String
            if (fromKey.startsWith(SECTION) && toKey.startsWith(SECTION)) {
                val start = shown.indexOfFirst { SECTION + it.id == fromKey }
                val end = shown.indexOfFirst { SECTION + it.id == toKey }
                if (start != -1 && end != -1) shown.add(end, shown.removeAt(start))
            } else if (!fromKey.startsWith(SECTION) && !toKey.startsWith(SECTION)) {
                val index = shown.indexOfFirst { section -> section.downloads.any { ITEM + id(it) == fromKey } }
                val section = shown.getOrNull(index) ?: return@rememberReorderableLazyListState
                val start = section.downloads.indexOfFirst { ITEM + id(it) == fromKey }
                // Not into another source
                val end = section.downloads.indexOfFirst { ITEM + id(it) == toKey }
                if (end == -1) return@rememberReorderableLazyListState
                val moved = section.downloads.toMutableList().apply { add(end, removeAt(start)) }
                shown[index] = DownloadSection(section.id, section.name, moved)
            }
        }
        LaunchedEffect(sections, reorderable.isAnyItemDragging) {
            if (!reorderable.isAnyItemDragging && !draggedSection) {
                shown.clear()
                shown.addAll(sections)
            }
        }

        fun finish() {
            draggedSection = false
            onReorder(shown.flatMap { it.downloads })
        }

        val all = shown.flatMap { it.downloads }
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection),
            state = list,
            contentPadding = contentPadding,
        ) {
            shown.forEach { section ->
                item(key = SECTION + section.id, contentType = SECTION) {
                    ReorderableItem(reorderable, key = SECTION + section.id) { isDragged ->
                        Row(isDragged) {
                            Handle(
                                Modifier.draggableHandle(
                                    onDragStarted = { draggedSection = true },
                                    onDragStopped = ::finish,
                                ),
                            )
                            Text(
                                text = "${section.name} (${section.downloads.size})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f).padding(vertical = 16.dp),
                            )
                        }
                    }
                }
                // Only the sources while one of them is moved
                if (draggedSection) return@forEach
                items(section.downloads, key = { ITEM + id(it) }, contentType = { ITEM }) { download ->
                    ReorderableItem(reorderable, key = ITEM + id(download)) { isDragged ->
                        DownloadRow(
                            info = info(download),
                            isDragged = isDragged,
                            handle = { Handle(Modifier.draggableHandle(onDragStopped = ::finish)) },
                            actions = actions(download, section, all, series, onReorder, onCancel, shown),
                        )
                    }
                }
            }
        }
    }
}

private fun <T : Any> actions(
    download: T,
    section: DownloadSection<T>,
    all: List<T>,
    series: (T) -> Long,
    onReorder: (List<T>) -> Unit,
    onCancel: (List<T>) -> Unit,
    sections: List<DownloadSection<T>>,
): List<Pair<StringResource, () -> Unit>> = buildList {
    fun moveInSection(change: (List<T>) -> List<T>) = onReorder(
        sections.flatMap { if (it === section) change(it.downloads - download) else it.downloads },
    )
    val (same, others) = all.partition { series(it) == series(download) }
    if (download != all.first()) add(MR.strings.action_move_to_top to { moveInSection { listOf(download) + it } })
    add(MR.strings.action_move_to_top_all_for_series to { onReorder(same + others) })
    if (download != all.last()) add(MR.strings.action_move_to_bottom to { moveInSection { it + download } })
    add(MR.strings.action_move_to_bottom_all_for_series to { onReorder(others + same) })
    add(MR.strings.action_cancel to { onCancel(listOf(download)) })
    add(MR.strings.cancel_all_for_series to { onCancel(same) })
}

@Composable
private fun Row(isDragged: Boolean, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Surface(tonalElevation = if (isDragged) 6.dp else 0.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun Handle(modifier: Modifier) {
    Box(modifier.padding(16.dp)) { Icon(Icons.Outlined.DragHandle, contentDescription = null) }
}

@Composable
private fun DownloadRow(
    info: DownloadInfo,
    isDragged: Boolean,
    handle: @Composable () -> Unit,
    actions: List<Pair<StringResource, () -> Unit>>,
) {
    Row(isDragged) {
        handle()
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = info.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = info.text,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = info.subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val bar = Modifier.fillMaxWidth().padding(top = 8.dp)
            if (info.progress == null) {
                LinearProgressIndicator(bar)
            } else {
                LinearProgressIndicator(progress = { info.progress }, modifier = bar, drawStopIndicator = {})
            }
        }
        Box {
            var isOpen by remember { mutableStateOf(false) }
            IconButton(onClick = { isOpen = true }) {
                Icon(Icons.Outlined.MoreVert, stringResource(MR.strings.action_menu))
            }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                actions.forEach { (text, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(text)) },
                        onClick = {
                            isOpen = false
                            action()
                        },
                    )
                }
            }
        }
    }
}

private const val SECTION = "section-"
private const val ITEM = "item-"
