package androidx.paging.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/** The part of Android's paging-compose that connects the pages to a list. */
@Stable
class LazyPagingItems<T : Any> internal constructor(private val flow: Flow<PagingData<T>>) {
    private val presenter = object : PagingDataPresenter<T>(
        mainContext = Dispatchers.Main,
        cachedPagingData = (flow as? SharedFlow<PagingData<T>>)?.replayCache?.firstOrNull(),
    ) {
        override suspend fun presentPagingDataEvent(event: PagingDataEvent<T>) = update()
    }

    var itemSnapshotList by mutableStateOf(presenter.snapshot())
        private set

    val itemCount: Int get() = itemSnapshotList.size

    private fun update() {
        itemSnapshotList = presenter.snapshot()
    }

    /** Also loads more, when this is near the end. */
    operator fun get(index: Int): T? {
        presenter[index]
        return itemSnapshotList[index]
    }

    fun peek(index: Int): T? = itemSnapshotList[index]

    fun retry() = presenter.retry()

    fun refresh() = presenter.refresh()

    var loadState: CombinedLoadStates by mutableStateOf(presenter.loadStateFlow.value ?: LOADING)
        private set

    internal suspend fun collectLoadState() = presenter.loadStateFlow.filterNotNull().collect { loadState = it }

    internal suspend fun collectPagingData() = flow.collectLatest(presenter::collectFrom)

    private companion object {
        val IDLE = LoadState.NotLoading(false)
        val LOADING = CombinedLoadStates(LoadState.Loading, IDLE, IDLE, LoadStates(LoadState.Loading, IDLE, IDLE))
    }
}

@Composable
fun <T : Any> Flow<PagingData<T>>.collectAsLazyPagingItems(): LazyPagingItems<T> {
    val items = remember(this) { LazyPagingItems(this) }
    LaunchedEffect(items) { items.collectPagingData() }
    LaunchedEffect(items) { items.collectLoadState() }
    return items
}
