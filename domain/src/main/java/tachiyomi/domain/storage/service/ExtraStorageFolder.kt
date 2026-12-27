package tachiyomi.domain.storage.service

import com.hippo.unifile.UniFile

/**
 * A folder that's used next to the storage location. It can be one that was a storage location before,
 * one of the folders in there, or any other one with anime or manga in it. Nothing is created in it.
 */
class ExtraStorageFolder private constructor(
    val root: UniFile,
    val downloads: UniFile?,
    val localManga: UniFile?,
    val localAnime: UniFile?,
    /** Whether folders of anime and manga can be directly in it. */
    val hasEntries: Boolean,
) {
    companion object {
        fun of(root: UniFile): ExtraStorageFolder {
            val name = root.name
            // These have a fixed layout, there's nothing else to look for
            if (name in StorageManager.DIRECTORIES) {
                return ExtraStorageFolder(
                    root = root,
                    downloads = root.takeIf { name == DOWNLOADS_PATH },
                    localManga = root.takeIf { name == LOCAL_SOURCE_PATH },
                    localAnime = root.takeIf { name == LOCAL_ANIMESOURCE_PATH },
                    hasEntries = false,
                )
            }

            fun find(folder: String) = root.findFile(folder)?.takeIf { it.isDirectory }
            return ExtraStorageFolder(
                root = root,
                downloads = find(DOWNLOADS_PATH),
                localManga = find(LOCAL_SOURCE_PATH),
                localAnime = find(LOCAL_ANIMESOURCE_PATH),
                hasEntries = true,
            )
        }
    }
}
