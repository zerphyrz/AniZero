package mihon.data.extension.manga.model

import mihon.domain.extension.manga.model.MangaExtensionStore

interface BaseNetworkMangaExtensionStore {
    fun toExtensionStore(indexUrl: String): MangaExtensionStore
}
