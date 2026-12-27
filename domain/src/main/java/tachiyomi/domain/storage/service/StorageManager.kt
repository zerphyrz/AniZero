package tachiyomi.domain.storage.service

import android.content.Context
import android.os.SystemClock
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import tachiyomi.core.common.storage.displayablePath

class StorageManager(
    private val context: Context,
    private val storagePreferences: StoragePreferences,
) {

    private val scope = CoroutineScope(Dispatchers.IO)

    // Not looked up until it's needed, it's slow and this is created while the app is opened
    @Volatile
    private var currentBaseDir = lazy { getBaseDir(storagePreferences.baseStorageDirectory().get()) }
    private val baseDir: UniFile?
        get() = currentBaseDir.value

    private val _changes: Channel<Unit> = Channel(Channel.UNLIMITED)
    val changes = _changes.receiveAsFlow()
        .shareIn(scope, SharingStarted.Lazily, 1)

    init {
        storagePreferences.baseStorageDirectory().changes()
            .drop(1)
            .distinctUntilChanged()
            .onEach { uri ->
                currentBaseDir = lazyOf(getBaseDir(uri))
                baseDir?.let { parent ->
                    parent.createDirectory(AUTOMATIC_BACKUPS_PATH)
                    parent.createDirectory(LOCAL_SOURCE_PATH)
                    parent.createDirectory(LOCAL_ANIMESOURCE_PATH)
                    parent.createDirectory(DOWNLOADS_PATH).also {
                        DiskUtil.createNoMediaFile(it, context)
                    }
                    parent.createDirectory(MPV_CONFIG_PATH)?.let { mpvDir ->
                        mpvDir.createDirectory(FONTS_PATH)
                        mpvDir.createDirectory(SCRIPTS_PATH)
                        mpvDir.createDirectory(SCRIPT_OPTS_PATH)
                        mpvDir.createDirectory(SHADERS_PATH)
                    }
                }
                _changes.send(Unit)
            }
            .launchIn(scope)

        storagePreferences.extraStorageDirectories().changes()
            .drop(1)
            .distinctUntilChanged()
            .onEach {
                extraFolders = null
                _changes.send(Unit)
            }
            .launchIn(scope)
    }

    private class ExtraFolders(val folders: List<ExtraStorageFolder>, val uris: Set<String>, val time: Long)

    /** Looking them up takes several requests to the system, and local sources need them for every entry. */
    @Volatile
    private var extraFolders: ExtraFolders? = null

    private fun getExtraFolders(): List<ExtraStorageFolder> {
        val uris = storagePreferences.extraStorageDirectories().get()
        if (uris.isEmpty()) return emptyList()

        val now = SystemClock.elapsedRealtime()
        extraFolders?.let { if (it.uris == uris && now - it.time < EXTRA_FOLDERS_TTL) return it.folders }
        // Those on an SD card or USB drive that isn't there now are skipped
        val folders = uris.sorted().mapNotNull(::getBaseDir).distinctBy(::pathOf).map(ExtraStorageFolder::of)
        extraFolders = ExtraFolders(folders, uris, now)
        return folders
    }

    /** The same folder has different URIs, depending on which folder above it the user chose. */
    private fun pathOf(folder: UniFile): String {
        // Fails for some folders that aren't normal storage
        return runCatching { folder.displayablePath }.getOrElse { folder.uri.toString() }.trimEnd('/')
    }

    private fun getBaseDir(uri: String): UniFile? {
        return UniFile.fromUri(context, uri.toUri())
            .takeIf { it?.exists() == true }
    }

    /** The storage location and the extra folders. */
    fun getBaseDirectories(): List<UniFile> {
        return (listOfNotNull(baseDir) + getExtraFolders().map { it.root }).distinctBy(::pathOf)
    }

    /** Every folder with downloads, starting with the one for new downloads. */
    fun getDownloadsDirectories(): List<UniFile> {
        return withExtra(getDownloadsDirectory()) { it.downloads }
    }

    /** Every folder with folders of local manga, starting with the main one. */
    fun getLocalMangaSourceDirectories(): List<UniFile> {
        return withExtra(getLocalMangaSourceDirectory()) { it.localManga }
    }

    /** Every folder with folders of local anime, starting with the main one. */
    fun getLocalAnimeSourceDirectories(): List<UniFile> {
        return withExtra(getLocalAnimeSourceDirectory()) { it.localAnime }
    }

    /** The extra folders that can have anime and manga in them, next to the ones in [DIRECTORIES]. */
    fun getEntryDirectories(): List<UniFile> {
        return getExtraFolders().filter { it.hasEntries }.map { it.root }
    }

    private fun withExtra(main: UniFile?, extra: (ExtraStorageFolder) -> UniFile?): List<UniFile> {
        return (listOfNotNull(main) + getExtraFolders().mapNotNull(extra)).distinctBy(::pathOf)
    }

    fun getAutomaticBackupsDirectory(): UniFile? {
        return baseDir?.createDirectory(AUTOMATIC_BACKUPS_PATH)
    }

    fun getDownloadsDirectory(): UniFile? {
        return baseDir?.createDirectory(DOWNLOADS_PATH)
    }

    fun getLocalMangaSourceDirectory(): UniFile? {
        return baseDir?.createDirectory(LOCAL_SOURCE_PATH)
    }

    fun getLocalAnimeSourceDirectory(): UniFile? {
        return baseDir?.createDirectory(LOCAL_ANIMESOURCE_PATH)
    }

    fun getFontsDirectory(): UniFile? {
        return getMPVConfigDirectory()?.createDirectory(FONTS_PATH)
    }

    fun getScriptsDirectory(): UniFile? {
        return getMPVConfigDirectory()?.createDirectory(SCRIPTS_PATH)
    }

    fun getScriptOptsDirectory(): UniFile? {
        return getMPVConfigDirectory()?.createDirectory(SCRIPT_OPTS_PATH)
    }

    fun getShadersDirectory(): UniFile? {
        return getMPVConfigDirectory()?.createDirectory(SHADERS_PATH)
    }

    fun getMPVConfigDirectory(): UniFile? {
        return baseDir?.createDirectory(MPV_CONFIG_PATH)
    }

    companion object {
        /** The ones in the base directory that only the app puts something in. */
        val APP_DIRECTORIES = setOf(AUTOMATIC_BACKUPS_PATH, DOWNLOADS_PATH, LOCAL_SOURCE_PATH, MPV_CONFIG_PATH)

        /** All that the app creates in the base directory. */
        val DIRECTORIES = APP_DIRECTORIES + LOCAL_ANIMESOURCE_PATH

        private const val EXTRA_FOLDERS_TTL = 30_000L
    }
}

private const val AUTOMATIC_BACKUPS_PATH = "autobackup"
internal const val DOWNLOADS_PATH = "downloads"
internal const val LOCAL_SOURCE_PATH = "local"
internal const val LOCAL_ANIMESOURCE_PATH = "localanime"
private const val MPV_CONFIG_PATH = "mpv-config"
private const val FONTS_PATH = "fonts"
const val SCRIPTS_PATH = "scripts"
const val SCRIPT_OPTS_PATH = "script-opts"
private const val SHADERS_PATH = "shaders"
