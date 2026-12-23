package eu.kanade.tachiyomi.data.backup.create.creators

import eu.kanade.tachiyomi.data.backup.models.BackupExtensionStore
import eu.kanade.tachiyomi.data.backup.models.backupMangaExtensionStoreMapper
import mihon.domain.extension.manga.interactor.GetMangaExtensionStores
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaExtensionStoresBackupCreator(
    private val getExtensionStores: GetMangaExtensionStores = Injekt.get(),
) {

    suspend operator fun invoke(): List<BackupExtensionStore> {
        return getExtensionStores.get()
            .map(backupMangaExtensionStoreMapper)
    }
}
