package eu.kanade.tachiyomi.ui.player

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import aniyomi.core.common.torrent.TorrentServerApi
import aniyomi.core.common.torrent.TorrentServerUtils
import app.anizero.mac.MacActivity
import app.anizero.mac.MacBridge
import app.anizero.mac.MacCertificates
import app.anizero.mac.MacPower
import app.anizero.mac.MacWindow
import com.hippo.unifile.UniFile
import eu.kanade.domain.custominfo.displayName
import eu.kanade.domain.custominfo.displayTitle
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.tachiyomi.animesource.model.ChapterType
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.SerializableHoster.Companion.serialize
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.data.stream.StreamNetwork
import eu.kanade.tachiyomi.data.stream.StreamSource
import eu.kanade.tachiyomi.data.torrent.service.TorrentServerService
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.ui.player.controls.PlayerControls
import eu.kanade.tachiyomi.ui.player.settings.AdvancedPlayerPreferences
import eu.kanade.tachiyomi.ui.player.settings.AudioPreferences
import eu.kanade.tachiyomi.ui.player.settings.PlayerPreferences
import eu.kanade.tachiyomi.ui.player.utils.ChapterUtils
import eu.kanade.tachiyomi.ui.player.utils.ChapterUtils.Companion.getStringRes
import eu.kanade.tachiyomi.util.system.toast
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.launchNonCancellable
import tachiyomi.core.common.util.lang.launchUI
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.custombuttons.model.CustomButton
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.function.IntConsumer
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The player. The controls, and what they do, are the ones of the Android app; this file is its
 * PlayerActivity without what only a phone has.
 */
class PlayerActivity(intent: Intent) : MacActivity(intent) {
    private lateinit var viewModel: PlayerViewModel
    private val playerObserver = PlayerObserver(this)
    val player = AniyomiMPVView(this)
    val audioManager = AudioManager()

    private val playerPreferences: PlayerPreferences = Injekt.get()
    private val audioPreferences: AudioPreferences = Injekt.get()
    private val advancedPlayerPreferences: AdvancedPlayerPreferences = Injekt.get()
    private val networkPreferences: NetworkPreferences = Injekt.get()
    private val storageManager: StorageManager = Injekt.get()
    private val torrentServerApi: TorrentServerApi = Injekt.get()
    private val torrentServerUtils: TorrentServerUtils = Injekt.get()

    /** A small window above the others. */
    val isPipSupportedAndEnabled = playerPreferences.enablePip().get()

    private var httpServer: HttpServer? = null
    private var usesTorrentServer = false

    companion object {
        private var closing: Thread? = null

        fun newIntent(
            context: Context,
            animeId: Long?,
            episodeId: Long?,
            hostList: List<Hoster>? = null,
            hostIndex: Int? = null,
            vidIndex: Int? = null,
        ): Intent {
            return Intent(context, PlayerActivity::class.java).apply {
                putExtra("animeId", animeId)
                putExtra("episodeId", episodeId)
                hostIndex?.let { putExtra("hostIndex", it) }
                vidIndex?.let { putExtra("vidIndex", it) }
                hostList?.let { putExtra("hostList", it.serialize()) }
            }
        }

        internal const val MPV_DIR = "mpv"
        private const val MPV_FONTS_DIR = "fonts"
        private const val MPV_SCRIPTS_DIR = "scripts"
        private const val MPV_SCRIPTS_OPTS_DIR = "script-opts"
        private const val MPV_SHADERS_DIR = "shaders"
    }

    override fun getSystemService(name: String): Any? =
        if (name == INPUT_METHOD_SERVICE) InputMethodManager() else super.getSystemService(name)

    override fun onCreate() {
        setupPlayerMPV()
        MPVLib.setPropertyString(
            audioPreferences.audioChannels().get().property,
            audioPreferences.audioChannels().get().value,
        )
        AudioManager.onVolume = IntConsumer { applyVolume() }
        viewModel = PlayerViewModel(this, SavedStateHandle())
        viewModelStore.put("player", viewModel)
        MacPower.hold(this)

        viewModel.eventFlow
            .onEach { event ->
                when (event) {
                    is PlayerViewModel.Event.SavedImage -> onSaveImageResult(event.result)
                    is PlayerViewModel.Event.ShareImage -> onShareImageResult(event.uri)
                    is PlayerViewModel.Event.SetArtResult -> onSetAsArtResult(event.result, event.artType)
                }
            }
            .launchIn(lifecycleScope)

        load()
    }

    private fun load() {
        val animeId = intent.extras?.getLong("animeId") ?: -1
        val episodeId = intent.extras?.getLong("episodeId") ?: -1
        val hostList = intent.extras?.getString("hostList") ?: ""
        val hostIndex = intent.extras?.getInt("hostIndex") ?: -1
        val vidIndex = intent.extras?.getInt("vidIndex") ?: -1
        require(animeId != -1L && episodeId != -1L)

        lifecycleScope.launchNonCancellable {
            viewModel.updateIsLoadingEpisode(true)
            viewModel.updateIsLoadingHosters(true)

            val initResult = viewModel.init(animeId, episodeId, hostList, hostIndex, vidIndex)
            if (!initResult.second.getOrDefault(false)) {
                val exception = initResult.second.exceptionOrNull() ?: IllegalStateException("Unknown error")
                withUIContext { setInitialEpisodeError(exception) }
                return@launchNonCancellable
            }

            viewModel.updateIsLoadingHosters(false)

            lifecycleScope.launch {
                viewModel.loadHosters(
                    source = viewModel.currentSource.value!!,
                    hosterList = initResult.first.hosterList ?: emptyList(),
                    hosterIndex = initResult.first.videoIndex.first,
                    videoIndex = initResult.first.videoIndex.second,
                )
            }
        }
    }

    @Composable
    override fun Content() {
        CompositionLocalProvider(LocalContext provides this) {
            TachiyomiTheme {
                Box(Modifier.fillMaxSize()) {
                    player.Content()
                    if (MacWindow.isSmall) {
                        SmallControls()
                    } else {
                        PlayerControls(viewModel = viewModel, onBackPress = ::finish)
                    }
                }
            }
        }
    }

    /** The buttons Android shows for picture-in-picture. */
    @Composable
    private fun SmallControls() {
        val interactions = remember { MutableInteractionSource() }
        val isHovered by interactions.collectIsHoveredAsState()
        val paused by viewModel.paused.collectAsState()
        Box(
            modifier = Modifier.fillMaxSize().hoverable(interactions).background(
                if (isHovered) Color.Black.copy(alpha = 0.4f) else Color.Transparent,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (!isHovered) return@Box
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(
                    Icons.Outlined.OpenInFull to { MacWindow.makeNormal() },
                    (if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause) to { viewModel.pauseUnpause() },
                    Icons.Filled.SkipNext to { viewModel.changeEpisode(false) },
                ).forEach { (icon, action) ->
                    IconButton(onClick = action) { Icon(icon, null, tint = Color.White) }
                }
            }
        }
    }

    override fun onBack() {
        when {
            MacWindow.isSmall -> MacWindow.makeNormal()
            viewModel.sheetShown.value != Sheets.None -> viewModel.dismissSheet()
            viewModel.panelShown.value != Panels.None -> viewModel.showPanel(Panels.None)
            viewModel.dialogShown.value != Dialogs.None -> viewModel.showDialog(Dialogs.None)
            MacWindow.isFullscreen -> MacWindow.toggleFullscreen()
            else -> finish()
        }
    }

    override val ownsKeys: Boolean
        get() = viewModel.sheetShown.value == Sheets.None &&
            viewModel.panelShown.value == Panels.None &&
            viewModel.dialogShown.value == Dialogs.None

    override fun onKey(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
                Key.DirectionLeft -> viewModel.handleLeftDoubleTap()
                Key.DirectionRight -> viewModel.handleRightDoubleTap()
                Key.Spacebar, Key.MediaPlayPause -> viewModel.pauseUnpause()
                Key.DirectionUp -> changeVolume(1)
                Key.DirectionDown -> changeVolume(-1)
                Key.MediaNext -> viewModel.changeEpisode(false)
                Key.MediaPrevious -> viewModel.changeEpisode(true)
                Key.F -> if (event.hasModifier) return false else MacWindow.toggleFullscreen()
                // other keys should be bound by the user in input.conf
                else -> return player.onKey(event)
            }
            return true
        }
        return player.onKey(event)
    }

    private val KeyEvent.hasModifier get() = isMetaPressed || isCtrlPressed || isAltPressed

    private fun changeVolume(change: Int) {
        viewModel.changeVolumeBy(change)
        viewModel.displayVolumeSlider()
    }

    private fun applyVolume() {
        MPVLib.setPropertyString("ao-volume", audioManager.percent.toString())
    }

    fun createPipParams() = Unit

    fun enterPictureInPictureMode(@Suppress("UNUSED_PARAMETER") params: Unit = Unit) {
        MacWindow.makeSmall(player.getVideoOutAspect() ?: (16 / 9.0))
    }

    override fun onDestroy() {
        MacPower.release(this)
        MacWindow.makeNormal()
        if (::viewModel.isInitialized) {
            viewModel.saveCurrentEpisodeWatchingProgress()
            viewModel.deletePendingEpisodes()
        }
        player.isExiting = true
        if (usesTorrentServer) {
            usesTorrentServer = false
            TorrentServerService.players.decrementAndGet()
        }
        httpServer?.stop()
        httpServer = null
        if (::viewModel.isInitialized && viewModel.currentSource.value is StreamSource) {
            Injekt.get<StreamNetwork>().release()
        }
        AudioManager.onVolume = IntConsumer { }
        MPVLib.removeLogObserver(playerObserver)
        MPVLib.removeObserver(playerObserver)
        // The window must not wait until the player has closed the video
        thread(name = "close player") { player.destroy() }.also { closing = it }
    }

    private fun setupPlayerMPV() {
        closing?.join()
        val mpvDir = UniFile.fromFile(applicationContext.filesDir)!!.createDirectory(MPV_DIR)!!
        mpvDir.createFile("mpv.conf")!!.writeText(advancedPlayerPreferences.mpvConf().get())
        mpvDir.createFile("input.conf")!!.writeText(advancedPlayerPreferences.mpvInput().get())
        copyUserFiles(mpvDir)
        MacCertificates.write(File(mpvDir.filePath!!, "cacert.pem"))
        val fonts = File(mpvDir.filePath!!, MPV_FONTS_DIR).apply { mkdirs() }
        storageManager.getFontsDirectory()?.listFiles()?.forEach { font ->
            val copy = File(fonts, font.name!!)
            if (copy.length() != font.length()) {
                font.openInputStream().use { input -> copy.outputStream().use(input::copyTo) }
            }
        }

        player.initialize(
            configDir = mpvDir.filePath!!,
            cacheDir = applicationContext.cacheDir.path,
            window = MacWindow.handle,
            logLvl = if (networkPreferences.verboseLogging().get()) "info" else "warn",
        )
        MPVLib.setOptionString("sub-ass-force-margins", "yes")
        MPVLib.setOptionString("sub-use-margins", "yes")
        MPVLib.setPropertyString("sub-fonts-dir", fonts.path)
        MPVLib.setPropertyString("osd-fonts-dir", fonts.path)
        MPVLib.addLogObserver(playerObserver)
        MPVLib.addObserver(playerObserver)
    }

    /** Shows the picture in the Finder. */
    private fun onShareImageResult(uri: Uri) {
        uri.path?.let { MacBridge.reveal(File(it)) }
    }

    private fun executeMPVCommand(commands: Array<String>) {
        if (!player.isExiting) {
            MPVLib.command(commands)
        }
    }

    private fun UniFile.writeText(text: String) {
        this.openOutputStream().use {
            it.write(text.toByteArray())
        }
    }

    private fun copyUserFiles(mpvDir: UniFile) {
        // First, delete all present scripts
        val scriptsDir = { mpvDir.createDirectory(MPV_SCRIPTS_DIR) }
        val scriptOptsDir = { mpvDir.createDirectory(MPV_SCRIPTS_OPTS_DIR) }
        val shadersDir = { mpvDir.createDirectory(MPV_SHADERS_DIR) }

        scriptsDir()?.delete()
        scriptOptsDir()?.delete()
        shadersDir()?.delete()

        // Then, copy the user files from the Aniyomi directory
        if (advancedPlayerPreferences.mpvUserFiles().get()) {
            storageManager.getScriptsDirectory()?.listFiles()?.forEach { file ->
                val outFile = scriptsDir()?.createFile(file.name)
                outFile?.let {
                    file.openInputStream().copyTo(it.openOutputStream())
                }
            }
            storageManager.getScriptOptsDirectory()?.listFiles()?.forEach { file ->
                val outFile = scriptOptsDir()?.createFile(file.name)
                outFile?.let {
                    file.openInputStream().copyTo(it.openOutputStream())
                }
            }
            storageManager.getShadersDirectory()?.listFiles()?.forEach { file ->
                val outFile = shadersDir()?.createFile(file.name)
                outFile?.let {
                    file.openInputStream().copyTo(it.openOutputStream())
                }
            }
        }

        // Copy over the bridge file
        val luaFile = scriptsDir()?.createFile("aniyomi.lua")
        val luaBridge = assets.open("aniyomi.lua")
        luaFile?.openOutputStream()?.bufferedWriter()?.use { scriptLua ->
            luaBridge.bufferedReader().use { scriptLua.write(it.readText()) }
        }
    }

    fun setupCustomButtons(buttons: List<CustomButton>) {
        CoroutineScope(Dispatchers.IO).launchIO {
            val scriptsDir = {
                UniFile.fromFile(applicationContext.filesDir)
                    ?.createDirectory(MPV_DIR)
                    ?.createDirectory(MPV_SCRIPTS_DIR)
            }

            val primaryButtonId = viewModel.primaryButton.value?.id ?: 0L

            val customButtonsContent = buildString {
                append(
                    """
                        local lua_modules = mp.find_config_file('scripts')
                        if lua_modules then
                            package.path = package.path .. ';' .. lua_modules .. '/?.lua;' .. lua_modules .. '/?/init.lua;' .. '${scriptsDir()!!.filePath}' .. '/?.lua'
                        end
                        local aniyomi = require 'aniyomi'
                    """.trimIndent(),
                )

                buttons.forEach { button ->
                    append(
                        """
                            ${button.getButtonOnStartup(primaryButtonId)}
                            function button${button.id}()
                                ${button.getButtonContent(primaryButtonId)}
                            end
                            mp.register_script_message('call_button_${button.id}', button${button.id})
                            function button${button.id}long()
                                ${button.getButtonLongPressContent(primaryButtonId)}
                            end
                            mp.register_script_message('call_button_${button.id}_long', button${button.id}long)
                        """.trimIndent(),
                    )
                }
            }

            val file = scriptsDir()?.createFile("custombuttons.lua")
            file?.openOutputStream()?.bufferedWriter()?.use {
                it.write(customButtonsContent)
            }

            file?.let {
                MPVLib.command(arrayOf("load-script", it.filePath))
            }
        }
    }

    fun showToast(message: String) {
        runOnUiThread { toast(message) }
    }

    internal fun onObserverEvent(property: String, value: Long) {
        if (player.isExiting) return
        when (property) {
            "time-pos" -> {
                viewModel.updatePlayBackPos(value.toFloat())
                viewModel.setChapter(value.toFloat())
            }
            "demuxer-cache-time" -> viewModel.updateReadAhead(value = value)
            "volume" -> viewModel.setMPVVolume(value.toInt())
            "volume-max" -> viewModel.volumeBoostCap = value.toInt() - 100
            // "chapter" -> viewModel.updateChapter(value)
            "duration" -> viewModel.duration.update { value.toFloat() }
            "user-data/current-anime/intro-length" -> viewModel.setAnimeSkipIntroLength(value)
        }
    }

    internal fun onObserverEvent(property: String) {
        if (player.isExiting) return
        when (property) {
            "chapter-list" -> {
                viewModel.loadChapters()
                viewModel.updateChapter(0)
            }
            "track-list" -> viewModel.loadTracks()
        }
    }

    internal fun onObserverEvent(property: String, value: Boolean) {
        if (player.isExiting) return
        when (property) {
            "pause" -> {
                if (value && player.paused == true) {
                    viewModel.pause()
                    MacPower.release(this)
                } else if (!value && player.paused == false) {
                    viewModel.unpause()
                    MacPower.hold(this)
                }
            }

            "paused-for-cache" -> {
                viewModel.isLoading.update { value }
            }

            "seeking" -> {
                viewModel.isLoading.update { value }
            }

            "eof-reached" -> {
                endFile(value)
            }
        }
    }

    val trackId: (String) -> Int? = {
        when (it) {
            "auto" -> null
            "no" -> -1
            else -> it.toInt()
        }
    }

    internal fun onObserverEvent(property: String, value: String) {
        if (player.isExiting) return
        when (property.substringBeforeLast("/")) {
            "aid" -> trackId(value)?.let { viewModel.updateAudio(it) }
            "sid" -> trackId(value)?.let { viewModel.updateSubtitle(it, viewModel.selectedSubtitles.value.second) }
            "secondary-sid" -> trackId(value)?.let {
                viewModel.updateSubtitle(viewModel.selectedSubtitles.value.first, it)
            }
            "hwdec", "hwdec-current" -> viewModel.getDecoder()
            "user-data/aniyomi" -> viewModel.handleLuaInvocation(property, value)
        }
    }

    internal fun event(eventId: Int) {
        if (player.isExiting) return
        when (eventId) {
            MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED -> {
                viewModel.viewModelScope.launchIO { fileLoaded() }
            }
            MPVLib.mpvEventId.MPV_EVENT_SEEK -> viewModel.isLoading.update { true }
            MPVLib.mpvEventId.MPV_EVENT_PLAYBACK_RESTART -> applyVolume()
        }
    }

    internal fun changeEpisode(episodeId: Long?, autoPlay: Boolean = false) {
        viewModel.sheetShown.update { _ -> Sheets.None }
        viewModel.panelShown.update { _ -> Panels.None }
        viewModel.pause()
        viewModel.isLoading.update { _ -> true }
        viewModel.resetState()

        lifecycleScope.launch {
            viewModel.updateIsLoadingEpisode(true)
            viewModel.updateIsLoadingHosters(true)
            viewModel.cancelHosterVideoLinksJob()

            val pipEpisodeToasts = playerPreferences.pipEpisodeToasts().get()
            val switchMethod = viewModel.loadEpisode(episodeId)

            viewModel.updateIsLoadingHosters(false)

            when (switchMethod) {
                null -> {
                    if (viewModel.currentAnime.value != null && !autoPlay) {
                        launchUI { toast(AYMR.strings.no_next_episode) }
                    }
                    viewModel.isLoading.update { _ -> false }
                }

                else -> {
                    if (switchMethod.hosterList != null) {
                        when {
                            switchMethod.hosterList.isEmpty() -> setInitialEpisodeError(
                                PlayerViewModel.ExceptionWithStringResource(
                                    "Hoster list is empty",
                                    AYMR.strings.no_hosters,
                                ),
                            )
                            else -> {
                                viewModel.loadHosters(
                                    source = switchMethod.source,
                                    hosterList = switchMethod.hosterList,
                                    hosterIndex = -1,
                                    videoIndex = -1,
                                )
                            }
                        }
                    } else {
                        logcat(LogPriority.ERROR) { "Error getting links" }
                    }

                    if (MacWindow.isSmall && pipEpisodeToasts) {
                        launchUI { toast(switchMethod.episodeTitle) }
                    }
                }
            }
        }

        viewModel.updateHasPreviousEpisode(
            viewModel.getCurrentEpisodeIndex() != 0,
        )
        viewModel.updateHasNextEpisode(
            viewModel.getCurrentEpisodeIndex() != viewModel.currentPlaylist.value.size - 1,
        )
    }

    fun setVideo(video: Video?, position: Long? = null) {
        if (player.isExiting) return
        if (video == null) return
        httpServer?.stop()
        httpServer = null

        (viewModel.currentSource.value as? StreamSource)?.connectPlayer()
        setHttpOptions(video)

        if (viewModel.isLoadingEpisode.value) {
            viewModel.currentEpisode.value?.let { episode ->
                val preservePos = playerPreferences.preserveWatchingPosition().get()
                val resumePosition = position
                    ?: if (episode.seen && !preservePos) {
                        0L
                    } else {
                        episode.last_second_seen
                    }
                MPVLib.command(arrayOf("set", "start", "${resumePosition / 1000F}"))
            }
        } else {
            player.timePos?.let {
                MPVLib.command(arrayOf("set", "start", "${player.timePos}"))
            }
        }

        val videoOptions = video.mpvArgs.joinToString(",") { (option, value) ->
            "$option=\"$value\""
        }

        // The player can't open these itself, so they need the server even when it isn't turned on
        if (video.videoUrl.startsWith(torrentServerApi.hostUrl) ||
            video.videoUrl.startsWith("magnet") ||
            video.videoUrl.endsWith("torrent")
        ) {
            if (!usesTorrentServer) {
                usesTorrentServer = true
                TorrentServerService.players.incrementAndGet()
            }
            launchIO {
                try {
                    TorrentServerService.start()
                    torrentLinkHandler(video.videoUrl, video.videoTitle, videoOptions)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Failed to open the torrent" }
                    launchUI { toast(e.message) }
                }
            }
        } else {
            launchIO {
                val httpSource = viewModel.currentSource.value as? AnimeHttpSource
                var videoUrl: String = video.videoUrl
                if (video.usesHttpServer() && httpSource != null) {
                    val port = try {
                        httpServer = httpSource.createHttpServer()
                        httpServer?.start()
                        httpServer?.listeningPort ?: 0
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Failed to start http server" }
                        launchUI {
                            toast(AYMR.strings.http_server_start_failure)
                        }
                        return@launchIO
                    }

                    val newVideo = video.copyHttpServer(port)
                    videoUrl = newVideo.videoUrl
                    viewModel.updateVideo(newVideo)
                }

                MPVLib.command(
                    arrayOf(
                        "loadfile",
                        parseVideoUrl(videoUrl),
                        "replace",
                        "0",
                        videoOptions,
                    ),
                )
            }
        }
    }

    private fun setInitialEpisodeError(error: Throwable) {
        if (error is PlayerViewModel.ExceptionWithStringResource) {
            toast(error.stringResource)
        } else {
            toast(error.message)
        }
        logcat(LogPriority.ERROR, error)
        finish()
    }

    private suspend fun torrentLinkHandler(videoUrl: String, title: String, videoOptions: String) {
        var index = 0

        // check if link is from localSource
        if (videoUrl.startsWith("file:")) {
            val videoInputStream = applicationContext.contentResolver.openInputStream(videoUrl.toUri())
            val torrent = torrentServerApi.uploadTorrent(videoInputStream!!, title, false)
            val torrentUrl = torrentServerUtils.getTorrentPlayLink(torrent, 0)

            MPVLib.command(
                arrayOf(
                    "loadfile",
                    torrentUrl,
                    "replace",
                    "0",
                    videoOptions,
                ),
            )
            return
        }

        // check if link is from magnet, in that check if index is present
        if (videoUrl.startsWith("magnet")) {
            if (videoUrl.contains("index=")) {
                index = try {
                    videoUrl.substringAfter("index=").substringBefore("&").toInt()
                } catch (_: NumberFormatException) {
                    0
                }
            }
        }

        val currentTorrent = torrentServerApi.addTorrent(videoUrl, title, "", "", false)
        val videoTorrentUrl = torrentServerUtils.getTorrentPlayLink(currentTorrent, index)

        MPVLib.command(
            arrayOf(
                "loadfile",
                videoTorrentUrl,
                "replace",
                "0",
                videoOptions,
            ),
        )
    }

    fun parseVideoUrl(videoUrl: String?): String? {
        return videoUrl?.toUri()?.resolveUri(this)
            ?: videoUrl
    }

    fun setHttpOptions(video: Video) {
        if (viewModel.isEpisodeOnline() != true) return
        val source = viewModel.currentSource.value as? AnimeHttpSource ?: return

        val headers = (video.headers ?: source.headers)
            .toMultimap()
            .mapValues { it.value.firstOrNull() ?: "" }
            .toMutableMap()

        val httpHeaderString = headers.map {
            it.key + ": " + it.value.replace(",", "\\,")
        }.joinToString(",")

        MPVLib.setOptionString("http-header-fields", httpHeaderString)

        // need to fix the cache
        // MPVLib.setOptionString("cache-on-disk", "yes")
        // val cacheDir = File(applicationContext.filesDir, "media").path
        // MPVLib.setOptionString("cache-dir", cacheDir)
    }

    private fun onSaveImageResult(result: PlayerViewModel.SaveImageResult) {
        when (result) {
            is PlayerViewModel.SaveImageResult.Success -> {
                toast(MR.strings.picture_saved)
            }
            is PlayerViewModel.SaveImageResult.Error -> {
                logcat(LogPriority.ERROR, result.error)
            }
        }
    }

    private fun onSetAsArtResult(result: SetAsArt, artType: ArtType) {
        toast(
            when (result) {
                SetAsArt.Success ->
                    when (artType) {
                        ArtType.Cover -> MR.strings.cover_updated
                        ArtType.Background -> AYMR.strings.background_updated
                        ArtType.Thumbnail -> AYMR.strings.thumbnail_updated
                    }
                SetAsArt.AddToLibraryFirst -> MR.strings.notification_first_add_to_library
                SetAsArt.Error -> MR.strings.notification_cover_update_failed
            },
        )
    }

    private fun fileLoaded() {
        if (player.isExiting) return
        setMpvOptions()
        setMpvMediaTitle()
        setupChapters()
        setupTracks()

        // aniSkip stuff
        viewModel.waitingSkipIntro = playerPreferences.waitingTimeIntroSkip().get()
        runBlocking {
            if (
                viewModel.introSkipEnabled &&
                playerPreferences.aniSkipEnabled().get() &&
                !(playerPreferences.disableAniSkipOnChapters().get() && viewModel.chapters.value.isNotEmpty())
            ) {
                viewModel.aniSkipResponse(player.duration)?.let {
                    viewModel.updateChapters(
                        ChapterUtils.mergeChapters(
                            currentChapters = viewModel.chapters.value,
                            stamps = it,
                            duration = player.duration,
                        ),
                    )
                    viewModel.setChapter(viewModel.pos.value)
                }
            }
        }
    }

    private fun setMpvOptions() {
        if (player.isExiting) return
        val video = viewModel.currentVideo.value ?: return

        // Only check for `MPV_ARGS_TAG` on downloaded videos
        if (listOf("file", "content", "data").none { video.videoUrl.startsWith(it) }) {
            return
        }

        try {
            val metadata = Json.decodeFromString<Map<String, String>>(
                MPVLib.getPropertyString("metadata"),
            )

            val opts = metadata[Video.MPV_ARGS_TAG]
                ?.split(";")
                ?.map { it.split("=", limit = 2) }
                ?: return

            opts.forEach { (option, value) ->
                MPVLib.setPropertyString(option, value)
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read video metadata" }
        }
    }

    private fun setupTracks() {
        if (player.isExiting) return
        viewModel.isLoadingTracks.update { _ -> true }

        val audioTracks = viewModel.currentVideo.value?.audioTracks?.takeIf { it.isNotEmpty() }
        val subtitleTracks = viewModel.currentVideo.value?.subtitleTracks?.takeIf { it.isNotEmpty() }

        // If no external audio or subtitle tracks are present, loadTracks() won't be
        // called and we need to call onFinishLoadingTracks() manually
        if (audioTracks == null && subtitleTracks == null) {
            viewModel.onFinishLoadingTracks()
            return
        }

        audioTracks?.forEach { audio ->
            executeMPVCommand(arrayOf("audio-add", audio.url, "auto", audio.lang))
        }
        subtitleTracks?.forEach { sub ->
            executeMPVCommand(arrayOf("sub-add", sub.url, "auto", sub.lang))
        }

        viewModel.isLoadingTracks.update { _ -> false }
    }

    private fun setupChapters() {
        if (player.isExiting) return

        val timestamps = viewModel.currentVideo.value?.timestamps?.takeIf { it.isNotEmpty() }
            ?.map { timestamp ->
                if (timestamp.name.isEmpty() && timestamp.type != ChapterType.Other) {
                    timestamp.copy(
                        name = timestamp.type.getStringRes()?.let(::stringResource) ?: "",
                    )
                } else {
                    timestamp
                }
            }
            ?: return

        viewModel.updateChapters(
            ChapterUtils.mergeChapters(
                currentChapters = viewModel.chapters.value,
                stamps = timestamps,
                duration = player.duration,
            ),
        )
        viewModel.setChapter(viewModel.pos.value)
    }

    private fun setMpvMediaTitle() {
        if (player.isExiting) return
        val anime = viewModel.currentAnime.value ?: return
        val episode = viewModel.currentEpisode.value ?: return

        // Write to mpv table
        MPVLib.setPropertyString("user-data/current-anime/episode-title", episode.displayName)

        val epNumber = episode.episode_number.let { number ->
            if (ceil(number) == floor(number)) number.toInt() else number
        }.toString().padStart(2, '0')

        val title = stringResource(
            AYMR.strings.mpv_media_title,
            anime.displayTitle,
            epNumber,
            episode.displayName,
        )

        MPVLib.setPropertyString("force-media-title", title)
    }

    private fun endFile(eofReached: Boolean) {
        if (eofReached && playerPreferences.autoplayEnabled().get()) {
            viewModel.changeEpisode(previous = false, autoPlay = true)
        }
    }

    internal fun onObserverEvent(property: String, value: Double) {
        if (player.isExiting) return
        if (property == "speed") viewModel.playbackSpeed.update { value.toFloat() }
    }
}
