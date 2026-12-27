package app.anizero.mac

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandlers
import androidx.activity.compose.LocalBackScreen
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.core.common.Constants
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.delay
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.i18n.stringResource
import java.awt.Desktop
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.desktop.AppReopenedListener
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import javax.swing.JOptionPane
import kotlin.concurrent.thread
import kotlin.system.exitProcess

fun main() {
    // Before anything of the window system is used
    System.setProperty("apple.laf.useScreenMenuBar", "true")
    System.setProperty("apple.awt.application.name", "AniZero")
    System.setProperty("apple.awt.application.appearance", "system")
    // The video is below the controls of the player
    System.setProperty("compose.interop.blending", "true")
    Thread.setDefaultUncaughtExceptionHandler { thread, e -> Main.onCrash(thread, e) }
    try {
        AppCompatDelegate.applyLocale()
        App.create()
        Main.run()
    } catch (e: Throwable) {
        // Without a window nobody would know why
        Main.stop(e)
    }
}

object Main {
    private val TITLE_BAR = 28.dp
    private val activity by lazy { MainActivity() }
    private val preferences by lazy { MacPreferences("window") }

    fun onCrash(thread: Thread, e: Throwable) {
        Log.e("AniZero", "Failed in ${thread.name}", e)
        runCatching {
            val text = "AniZero ${BuildConfig.VERSION_NAME}, ${thread.name}\n${e.stackTraceToString()}"
            File(MacDirs.data, "last-crash.txt").writeText(text)
        }
        if (EventQueue.isDispatchThread()) MacToasts.show(this, e.message ?: e.toString(), true)
    }

    /** After an error that nothing can be shown after. */
    fun stop(e: Throwable): Nothing {
        onCrash(Thread.currentThread(), e)
        JOptionPane.showMessageDialog(null, "$e", "AniZero", JOptionPane.ERROR_MESSAGE)
        exitProcess(1)
    }

    /** Opens a screen that isn't the player or the reader. */
    fun open(intent: Intent) = EventQueue.invokeLater {
        MacActivities.open.toList().forEach { it.finish() }
        show()
        activity.open(intent)
    }

    private fun show() {
        MacWindow.isClosed = false
        MacWindow.state.isMinimized = false
        MacWindow.window?.toFront()
    }

    private fun close() {
        val wasPlaying = MacActivities.open.isNotEmpty()
        MacActivities.open.toList().forEach { it.finish() }
        // Downloads and sharing go on without the window, a click on the icon in the Dock shows it again
        if (MacPower.isBusy || MacServices.hasRunning) MacWindow.isClosed = true else quit(wasPlaying)
    }

    private fun quit(wasPlaying: Boolean = MacActivities.open.isNotEmpty()) {
        saveWindow()
        MacWindow.isClosed = true
        MacActivities.open.toList().forEach { it.finish() }
        thread {
            // How far the episode was watched is still being saved
            if (wasPlaying) Thread.sleep(700)
            exitProcess(0)
        }
    }

    private fun goBack() {
        val screen = MacActivities.open.lastOrNull()
        if (BackHandlers.goBack(screen)) return
        if (screen != null) screen.onBack() else activity.onBack()
    }

    private fun setUpDesktop() {
        if (!Desktop.isDesktopSupported()) return
        val desktop = Desktop.getDesktop()
        fun use(action: Desktop.Action, block: Desktop.() -> Unit) {
            if (desktop.isSupported(action)) desktop.block()
        }
        use(Desktop.Action.APP_QUIT_HANDLER) { setQuitHandler { _, _ -> quit() } }
        use(Desktop.Action.APP_PREFERENCES) {
            setPreferencesHandler {
                MacActivities.open.toList().forEach { it.finish() }
                show()
                activity.openSettings()
            }
        }
        use(Desktop.Action.APP_EVENT_REOPENED) { addAppEventListener(AppReopenedListener { show() }) }
        // Backups, and links that add the repository of an extension
        use(Desktop.Action.APP_OPEN_FILE) {
            setOpenFileHandler { event ->
                event.files.forEach { open(Intent(Intent.ACTION_VIEW).setData(Uri.fromFile(it))) }
            }
        }
        use(Desktop.Action.APP_OPEN_URI) {
            setOpenURIHandler { event -> open(Intent(Intent.ACTION_VIEW).setData(Uri.parse(event.uri.toString()))) }
        }
    }

    private fun restoreWindow() {
        val state = MacWindow.state
        val width = preferences.getInt("width", 0)
        val height = preferences.getInt("height", 0)
        if (width < MIN_WIDTH || height < MIN_HEIGHT) return
        state.size = DpSize(width.dp, height.dp)
        val x = preferences.getInt("x", 0)
        val y = preferences.getInt("y", 0)
        // The screen it was on can be gone
        val isOnScreen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any {
            it.defaultConfiguration.bounds.contains(x + width / 2, y + 10)
        }
        if (isOnScreen) state.position = WindowPosition(x.dp, y.dp)
        if (preferences.getBoolean("maximized", false)) state.placement = WindowPlacement.Maximized
    }

    private fun saveWindow() {
        val state = MacWindow.state
        if (MacWindow.isSmall || state.placement == WindowPlacement.Fullscreen) return
        preferences.edit().apply {
            putBoolean("maximized", state.placement == WindowPlacement.Maximized)
            if (state.placement == WindowPlacement.Floating && state.position.isSpecified) {
                putInt("width", state.size.width.value.toInt())
                putInt("height", state.size.height.value.toInt())
                putInt("x", state.position.x.value.toInt())
                putInt("y", state.position.y.value.toInt())
            }
        }.commit()
    }

    fun run() {
        setUpDesktop()
        restoreWindow()
        application(exitProcessOnExit = false) {
            CompositionLocalProvider(
                LocalWindowExceptionHandlerFactory provides
                    WindowExceptionHandlerFactory { WindowExceptionHandler(::stop) },
            ) {
                AppWindow()
            }
        }
    }

    /** The one of Compose crashes with a link that isn't right. */
    private val links = object : UriHandler {
        override fun openUri(uri: String) = MacBridge.open(uri)
    }

    @Composable
    private fun AppWindow() {
        Window(
            onCloseRequest = ::close,
            state = MacWindow.state,
            visible = !MacWindow.isClosed,
            title = "AniZero",
            alwaysOnTop = MacWindow.isSmall,
            onPreviewKeyEvent = ::onPreviewKey,
        ) {
            LaunchedEffect(Unit) { setUpWindow() }
            Menus()
            Content()
        }
    }

    private fun onPreviewKey(event: KeyEvent): Boolean {
        val screen = MacActivities.open.lastOrNull()?.takeIf { it.ownsKeys && !MacLock.isLocked } ?: return false
        return event.key != Key.Escape && screen.onKey(event)
    }

    private fun FrameWindowScope.setUpWindow() {
        MacWindow.window = window
        window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT)
        window.rootPane.run {
            putClientProperty("apple.awt.fullWindowContent", true)
            putClientProperty("apple.awt.transparentTitleBar", true)
            putClientProperty("apple.awt.windowTitleVisible", false)
        }
        MacGestures.listen(window.rootPane) { MacActivities.open.lastOrNull()?.onZoom(it) }
        val listener = object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent) {
                // It takes a moment, and nothing waits for it
                thread(name = "appearance") { MacAppearance.refresh() }
            }
        }
        window.addWindowFocusListener(listener)
    }

    @OptIn(InternalComposeUiApi::class)
    @Composable
    private fun FrameWindowScope.Content() {
        val isDark = when (AppCompatDelegate.nightMode) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> MacAppearance.isDark
        }
        val state = MacWindow.state
        LaunchedEffect(state.isMinimized, MacWindow.isClosed) {
            val isShown = !state.isMinimized && !MacWindow.isClosed
            MacWindow.isVisible = isShown
            // There is no event for being completely behind other windows
            while (isShown) {
                delay(VISIBILITY_INTERVAL)
                MacWindow.isVisible = window.isFocused || MacWindow.isOnScreen()
            }
        }
        CompositionLocalProvider(
            LocalSystemTheme provides if (isDark) SystemTheme.Dark else SystemTheme.Light,
            LocalUriHandler provides links,
        ) {
            Redrawn(AppCompatDelegate.language) {
                val screen = MacActivities.open.lastOrNull()
                // The Esc key, when there isn't a menu or a dialog that it closes. Those come after this one.
                BackHandler(enabled = !MacLock.isLocked) { goBack() }
                TachiyomiTheme {
                    val top = if (MacDirs.isMac && !MacWindow.isFullscreen) TITLE_BAR else 0.dp
                    // The video is behind the window, so nothing may be drawn over it here
                    val background = if (screen != null) Color.Black else MaterialTheme.colorScheme.surface
                    Box(
                        Modifier.fillMaxSize()
                            .titleBar(background, top)
                            .padding(top = top)
                            .onPointerEvent(PointerEventType.Press) { if (it.button == PointerButton.Back) goBack() },
                    ) {
                        MacLock.Guard {
                            // The screen before the player stays as it was, but isn't drawn
                            Box(Modifier.fillMaxSize().hidden(screen != null)) { activity.Content() }
                            screen?.let {
                                key(it) { CompositionLocalProvider(LocalBackScreen provides it) { it.Content() } }
                            }
                        }
                        Toast(Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }

    @Composable
    private fun Toast(modifier: Modifier) {
        val toast by MacToasts.current.collectAsState()
        toast?.let { (_, text) ->
            Surface(
                modifier = modifier.padding(bottom = 48.dp, start = 32.dp, end = 32.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }

    @Composable
    private fun FrameWindowScope.Menus() = MenuBar {
        fun go(action: String) {
            MacActivities.open.toList().forEach { it.finish() }
            open(Intent(action))
        }
        val tabs = listOf(
            stringResource(AYMR.strings.label_anime) to Constants.SHORTCUT_ANIMELIB,
            stringResource(AYMR.strings.label_manga) to Constants.SHORTCUT_LIBRARY,
            stringResource(AYMR.strings.label_streaming) to MainActivity.SHOW_STREAMING,
            stringResource(MR.strings.browse) to Constants.SHORTCUT_SOURCES,
            stringResource(MR.strings.label_more) to MainActivity.SHOW_MORE,
        )
        val others = listOf(
            stringResource(MR.strings.label_recent_updates) to Constants.SHORTCUT_UPDATES,
            stringResource(MR.strings.label_recent_manga) to Constants.SHORTCUT_HISTORY,
            stringResource(MR.strings.label_download_queue) to Constants.SHORTCUT_DOWNLOADS,
        )
        Menu("Go") {
            Item("Back", shortcut = KeyShortcut(Key.LeftBracket, meta = true), onClick = ::goBack)
            Separator()
            (tabs + others).forEachIndexed { index, (name, action) ->
                if (index == tabs.size) Separator()
                Item(name, shortcut = KeyShortcut(DIGITS[index], meta = true), onClick = { go(action) })
            }
        }
        Menu("Window") {
            Item("Close", shortcut = KeyShortcut(Key.W, meta = true), onClick = ::close)
            Item("Minimize", shortcut = KeyShortcut(Key.M, meta = true)) { MacWindow.state.isMinimized = true }
            Item("Full Screen", shortcut = KeyShortcut(Key.F, meta = true, ctrl = true)) {
                MacWindow.toggleFullscreen()
            }
        }
    }

    private val DIGITS = listOf(
        Key.One,
        Key.Two,
        Key.Three,
        Key.Four,
        Key.Five,
        Key.Six,
        Key.Seven,
        Key.Eight,
    )
    private const val MIN_WIDTH = 800
    private const val MIN_HEIGHT = 560
    private const val VISIBILITY_INTERVAL = 10_000L
}
