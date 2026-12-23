package mihon.domain.extension.manga.interactor

import kotlinx.coroutines.flow.Flow
import mihon.domain.extension.manga.model.MangaExtensionStore
import mihon.domain.extension.manga.repository.MangaExtensionStoreRepository

class GetMangaExtensionStores(
    private val repository: MangaExtensionStoreRepository,
) {
    suspend fun get(): List<MangaExtensionStore> = repository.getAll()

    fun subscribe(): Flow<List<MangaExtensionStore>> = repository.getAllAsFlow()
}
