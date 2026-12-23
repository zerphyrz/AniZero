package mihon.domain.extension.manga.interactor

import mihon.domain.extension.manga.repository.MangaExtensionStoreRepository

class GetMangaExtensionStoreCountAsFlow(
    private val repository: MangaExtensionStoreRepository,
) {
    operator fun invoke() = repository.getCountAsFlow()
}
