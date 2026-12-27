package tachiyomi.domain.storage.service

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.storage.FolderProvider

class StoragePreferences(
    private val folderProvider: FolderProvider,
    private val preferenceStore: PreferenceStore,
) {

    fun baseStorageDirectory() = preferenceStore.getString(Preference.appStateKey("storage_dir"), folderProvider.path())

    /** Folders that are used as well, but nothing new is saved there. */
    fun extraStorageDirectories() = preferenceStore.getStringSet(
        Preference.appStateKey("storage_dirs_extra"),
        emptySet(),
    )
}
