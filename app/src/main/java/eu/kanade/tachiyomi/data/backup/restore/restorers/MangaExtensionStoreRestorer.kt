package eu.kanade.tachiyomi.data.backup.restore.restorers

import eu.kanade.tachiyomi.data.backup.models.BackupExtensionStore
import tachiyomi.data.Database
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaExtensionStoreRestorer(
    private val database: Database = Injekt.get(),
) {
    suspend operator fun invoke(
        backupStore: BackupExtensionStore,
    ) {
        // Backups made before extension stores only have the base url of the repo
        val indexUrl = if (backupStore.isLegacy == null && !backupStore.indexUrl.endsWith("/repo.json")) {
            "${backupStore.indexUrl}/repo.json"
        } else {
            backupStore.indexUrl
        }

        database.extension_storeQueries.upsert(
            indexUrl = indexUrl,
            name = backupStore.name,
            badgeLabel = backupStore.badgeLabel ?: backupStore.name,
            signingKey = backupStore.signingKey,
            contactWebsite = backupStore.contactWebsite,
            contactDiscord = backupStore.contactDiscord,
            isLegacy = backupStore.isLegacy ?: true,
            extensionListUrl = backupStore.extensionListUrl,
        )
    }
}
