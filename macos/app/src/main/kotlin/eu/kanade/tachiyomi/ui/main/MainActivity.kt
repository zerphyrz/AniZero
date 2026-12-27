package eu.kanade.tachiyomi.ui.main

import android.app.Application
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import app.anizero.mac.MacContext
import app.anizero.mac.MacPlayers
import app.anizero.mac.Redrawn
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.anime.interactor.GetAnimeIncognitoState
import eu.kanade.domain.source.manga.interactor.GetMangaIncognitoState
import eu.kanade.presentation.components.AppStateBanners
import eu.kanade.presentation.more.settings.screen.browse.AnimeExtensionStoresScreen
import eu.kanade.presentation.more.settings.screen.browse.MangaExtensionStoresScreen
import eu.kanade.presentation.more.settings.screen.data.RestoreBackupScreen
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.presentation.util.DefaultNavigatorScreenTransition
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.core.common.Constants
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.anime.AnimeDownloadCache
import eu.kanade.tachiyomi.data.download.manga.MangaDownloadCache
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.player.service.HttpServerService
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.data.updater.RELEASE_URL
import eu.kanade.tachiyomi.extension.anime.api.AnimeExtensionApi
import eu.kanade.tachiyomi.extension.manga.api.MangaExtensionApi
import eu.kanade.tachiyomi.ui.browse.anime.source.browse.BrowseAnimeSourceScreen
import eu.kanade.tachiyomi.ui.browse.anime.source.globalsearch.GlobalAnimeSearchScreen
import eu.kanade.tachiyomi.ui.browse.manga.source.browse.BrowseMangaSourceScreen
import eu.kanade.tachiyomi.ui.browse.manga.source.globalsearch.GlobalMangaSearchScreen
import eu.kanade.tachiyomi.ui.deeplink.DeepLinkScreenType
import eu.kanade.tachiyomi.ui.deeplink.anime.DeepLinkAnimeScreen
import eu.kanade.tachiyomi.ui.deeplink.manga.DeepLinkMangaScreen
import eu.kanade.tachiyomi.ui.entries.anime.AnimeScreen
import eu.kanade.tachiyomi.ui.entries.manga.MangaScreen
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.more.NewUpdateScreen
import eu.kanade.tachiyomi.ui.more.OnboardingScreen
import eu.kanade.tachiyomi.ui.player.ExternalIntents
import eu.kanade.tachiyomi.ui.player.PlayerActivity
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.updaterEnabled
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.core.migration.Migrator
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.entries.anime.interactor.GetAnime
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The app itself: everything that isn't the player or the reader. */
class MainActivity : FragmentActivity(MacContext.applicationContext) {

    private val libraryPreferences: LibraryPreferences by injectLazy()
    private val preferences: BasePreferences by injectLazy()

    private val animeDownloadCache: AnimeDownloadCache by injectLazy()
    private val downloadCache: MangaDownloadCache by injectLazy()
    private val chapterCache: ChapterCache by injectLazy()

    private val getAnimeIncognitoState: GetAnimeIncognitoState by injectLazy()
    private val getMangaIncognitoState: GetMangaIncognitoState by injectLazy()

    /** Set when the content of the first screen is there, not only its layout. */
    var ready = false

    private val scope = MainScope()
    private val intents = Channel<Intent>(Channel.UNLIMITED)

    private var navigator: Navigator? = null

    /** Raised to draw everything again. */
    private var version by mutableIntStateOf(0)

    private var showChangelog by mutableStateOf(Migrator.awaitAndRelease())

    init {
        // Reset Incognito Mode on relaunch
        preferences.incognitoMode().set(false)
        if (libraryPreferences.autoClearItemCache().get()) scope.launchIO { chapterCache.clear() }
        scope.launch {
            delay(UPDATE_CHECK_DELAY)
            checkForUpdates()
        }
    }

    /** Goes to the screen before this one, if there is one. */
    fun onBack() {
        navigator?.pop()
    }

    fun openSettings() {
        navigator?.run { if (items.none { it is SettingsScreen }) push(SettingsScreen()) }
    }

    override fun recreate() {
        version++
    }

    fun open(intent: Intent) {
        intents.trySend(intent)
    }

    @Composable
    fun Content() {
        CompositionLocalProvider(LocalContext provides this) {
            Redrawn(version) {
                TachiyomiTheme {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.bodySmall,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    ) {
                        App()
                    }
                }
            }
        }
    }

    @Composable
    private fun App() {
        var incognito by remember { mutableStateOf(getMangaIncognitoState.await(null)) }
        var incognitoAnime by remember { mutableStateOf(getAnimeIncognitoState.await(null)) }
        val downloadOnly by preferences.downloadedOnly().collectAsState()
        val indexing by downloadCache.isInitializing.collectAsState()
        val indexingAnime by animeDownloadCache.isInitializing.collectAsState()

        Navigator(
            screen = HomeScreen,
            disposeBehavior = NavigatorDisposeBehavior(
                disposeNestedNavigators = false,
                disposeSteps = true,
            ),
        ) { navigator ->

            LaunchedEffect(navigator) {
                this@MainActivity.navigator = navigator
            }
            LaunchedEffect(navigator.lastItem) {
                (navigator.lastItem as? BrowseMangaSourceScreen)?.sourceId
                    .let(getMangaIncognitoState::subscribe)
                    .collectLatest { incognito = it }
            }

            LaunchedEffect(navigator.lastItem) {
                (navigator.lastItem as? BrowseAnimeSourceScreen)?.sourceId
                    .let(getAnimeIncognitoState::subscribe)
                    .collectLatest { incognitoAnime = it }
            }

            val scaffoldInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)
            Scaffold(
                topBar = {
                    AppStateBanners(
                        downloadedOnlyMode = downloadOnly,
                        incognitoMode = incognito || incognitoAnime,
                        indexing = indexing || indexingAnime,
                        modifier = Modifier.windowInsetsPadding(scaffoldInsets),
                    )
                },
                contentWindowInsets = scaffoldInsets,
            ) { contentPadding ->
                // Consume insets already used by app state banners
                Box {
                    // Shows current screen
                    DefaultNavigatorScreenTransition(
                        navigator = navigator,
                        modifier = Modifier
                            .padding(contentPadding)
                            .consumeWindowInsets(contentPadding),
                    )
                }
            }

            // Pop source-related screens when incognito mode is turned off
            LaunchedEffect(Unit) {
                preferences.incognitoMode().changes()
                    .drop(1)
                    .filter { !it }
                    .onEach {
                        val currentScreen = navigator.lastItem
                        if ((
                                currentScreen is BrowseMangaSourceScreen ||
                                    (currentScreen is MangaScreen && currentScreen.fromSource)
                                ) ||
                            (
                                currentScreen is BrowseAnimeSourceScreen ||
                                    (currentScreen is AnimeScreen && currentScreen.fromSource)
                                )
                        ) {
                            navigator.popUntilRoot()
                        }
                    }
                    .launchIn(this)
            }

            HandleOnNewIntent(navigator)

            ShowOnboarding()
        }

        if (showChangelog) {
            AlertDialog(
                onDismissRequest = { showChangelog = false },
                title = {
                    Text(
                        text = stringResource(MR.strings.updated_version, BuildConfig.VERSION_NAME),
                    )
                },
                dismissButton = {
                    TextButton(onClick = { openInBrowser(RELEASE_URL) }) {
                        Text(text = stringResource(MR.strings.whats_new))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChangelog = false }) {
                        Text(text = stringResource(MR.strings.action_ok))
                    }
                },
            )
        }
    }

    @Composable
    private fun HandleOnNewIntent(navigator: Navigator) {
        LaunchedEffect(navigator) { intents.receiveAsFlow().collect { handleIntentAction(it, navigator) } }
    }

    private suspend fun checkForUpdates() {
        if (updaterEnabled) {
            try {
                val result = AppUpdateChecker().checkForUpdate(this)
                if (result is GetApplicationRelease.Result.NewUpdate) {
                    navigator?.push(
                        NewUpdateScreen(
                            versionName = result.release.version,
                            changelogInfo = result.release.info,
                            releaseLink = result.release.releaseLink,
                            downloadLink = result.release.downloadLink,
                        ),
                    )
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
        try {
            withIOContext {
                AnimeExtensionApi().checkForUpdates(this@MainActivity)
                MangaExtensionApi().checkForUpdates(this@MainActivity)
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        }
    }

    @Composable
    private fun ShowOnboarding() {
        val navigator = LocalNavigator.currentOrThrow

        LaunchedEffect(Unit) {
            if (!preferences.shownOnboardingFlow().get() && navigator.lastItem !is OnboardingScreen) {
                navigator.push(OnboardingScreen())
            }
        }
    }

    private fun handleIntentAction(intent: Intent, navigator: Navigator): Boolean {
        val notificationId = intent.getIntExtra("notificationId", -1)
        if (notificationId > -1) {
            NotificationReceiver.dismissNotification(
                applicationContext,
                notificationId,
                intent.getIntExtra("groupId", 0),
            )
        }

        val tabToOpen = when (intent.action) {
            Constants.SHORTCUT_ANIMELIB -> HomeScreen.Tab.AnimeLib()
            Constants.SHORTCUT_LIBRARY -> HomeScreen.Tab.Library()
            Constants.SHORTCUT_MANGA -> {
                val idToOpen = intent.extras?.getLong(Constants.MANGA_EXTRA) ?: return false
                navigator.popUntilRoot()
                HomeScreen.Tab.Library(idToOpen)
            }
            Constants.SHORTCUT_ANIME -> {
                val idToOpen = intent.extras?.getLong(Constants.ANIME_EXTRA) ?: return false
                navigator.popUntilRoot()
                HomeScreen.Tab.AnimeLib(idToOpen)
            }
            SHOW_STREAMING -> HomeScreen.Tab.Streaming
            SHOW_MORE -> HomeScreen.Tab.More(toDownloads = false)
            Constants.SHORTCUT_UPDATES -> HomeScreen.Tab.Updates
            Constants.SHORTCUT_HISTORY -> HomeScreen.Tab.History
            Constants.SHORTCUT_SOURCES -> HomeScreen.Tab.Browse(false)
            Constants.SHORTCUT_ANIMEEXTENSIONS -> HomeScreen.Tab.Browse(true, true)
            Constants.SHORTCUT_EXTENSIONS -> HomeScreen.Tab.Browse(true)
            Constants.SHORTCUT_DOWNLOADS -> {
                navigator.popUntilRoot()
                HomeScreen.Tab.More(toDownloads = true)
            }
            Constants.SHORTCUT_ANIME_DOWNLOADS -> {
                navigator.popUntilRoot()
                HomeScreen.Tab.More(toDownloads = true)
            }
            Intent.ACTION_SEARCH, Intent.ACTION_SEND, "com.google.android.gms.actions.SEARCH_ACTION" -> {
                // If the intent match the "standard" Android search intent
                // or the Google-specific search intent (triggered by saying or typing "search *query* on *Tachiyomi*" in Google Search/Google Assistant)

                // Get the search query provided in extras, and if not null, perform a global search with it.
                val query = intent.getStringExtra(SearchManager.QUERY)
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)

                if (!query.isNullOrEmpty()) {
                    navigator.popUntilRoot()

                    val screenType = intent.getStringExtra(INTENT_SEARCH_TYPE).orEmpty()
                        .ifBlank { "ANIME" }
                        .let(DeepLinkScreenType::valueOf)

                    when (screenType) {
                        DeepLinkScreenType.MANGA -> {
                            navigator.push(GlobalMangaSearchScreen(query))
                            navigator.push(DeepLinkMangaScreen(query))
                        }
                        DeepLinkScreenType.ANIME -> {
                            navigator.push(GlobalAnimeSearchScreen(query))
                            navigator.push(DeepLinkAnimeScreen(query))
                        }
                    }
                }
                null
            }
            INTENT_SEARCH -> { // Used by extensions (url intent handlers)
                val query = intent.getStringExtra(INTENT_SEARCH_QUERY)
                if (!query.isNullOrEmpty()) {
                    val filter = intent.getStringExtra(INTENT_SEARCH_FILTER)
                    navigator.popUntilRoot()
                    navigator.push(GlobalMangaSearchScreen(query, filter))
                }
                null
            }
            INTENT_ANIMESEARCH -> { // Same as above
                val query = intent.getStringExtra(INTENT_SEARCH_QUERY)
                if (!query.isNullOrEmpty()) {
                    val filter = intent.getStringExtra(INTENT_SEARCH_FILTER)
                    navigator.popUntilRoot()
                    navigator.push(GlobalAnimeSearchScreen(query, filter))
                }
                null
            }
            Intent.ACTION_VIEW -> {
                // Handling opening of backup files
                if (intent.data.toString().endsWith(".tachibk")) {
                    navigator.popUntilRoot()
                    navigator.push(RestoreBackupScreen(intent.data.toString()))
                }
                // Deep link to add anime extension repo
                else if (intent.isAddAnimeExtensionStoreIntent()) {
                    intent.data?.getQueryParameter("url")?.let { repoUrl ->
                        navigator.popUntilRoot()
                        navigator.push(AnimeExtensionStoresScreen(repoUrl))
                    }
                } // Deep link to add extension repo
                else if (intent.isAddMangaExtensionStoreIntent()) {
                    intent.data?.getQueryParameter("url")?.let { repoUrl ->
                        navigator.popUntilRoot()
                        navigator.push(MangaExtensionStoresScreen(repoUrl))
                    }
                }
                null
            }
            else -> return false
        }

        if (tabToOpen != null) {
            // The menu can be used while something is open above the tabs
            if (intent.action in MENU_ACTIONS) navigator.popUntilRoot()
            scope.launch { HomeScreen.openTab(tabToOpen) }
        }

        ready = true
        return true
    }

    private fun Intent.isAddAnimeExtensionStoreIntent(): Boolean {
        return scheme == "aniyomi" && (data?.host == "add-repo" || data?.host == "extension-store")
    }

    private fun Intent.isAddMangaExtensionStoreIntent(): Boolean {
        return scheme == "tachiyomi" && (data?.host == "add-repo" || data?.host == "extension-store")
    }

    companion object {
        const val INTENT_SEARCH = "eu.kanade.tachiyomi.SEARCH"
        const val INTENT_ANIMESEARCH = "eu.kanade.tachiyomi.ANIMESEARCH"
        const val INTENT_SEARCH_QUERY = "query"
        const val INTENT_SEARCH_FILTER = "filter"
        const val INTENT_SEARCH_TYPE = "type"

        const val SHOW_STREAMING = "app.anizero.SHOW_STREAMING"
        const val SHOW_MORE = "app.anizero.SHOW_MORE"
        private val MENU_ACTIONS = setOf(
            Constants.SHORTCUT_ANIMELIB,
            Constants.SHORTCUT_LIBRARY,
            Constants.SHORTCUT_SOURCES,
            Constants.SHORTCUT_UPDATES,
            Constants.SHORTCUT_HISTORY,
            SHOW_STREAMING,
            SHOW_MORE,
        )

        suspend fun startPlayerActivity(
            context: Context,
            animeId: Long,
            episodeId: Long,
            extPlayer: Boolean,
            sourceId: Long? = null,
            video: Video? = null,
            hosterIndex: Int = -1,
            videoIndex: Int = -1,
            hosterList: List<Hoster>? = null,
        ) {
            if (extPlayer) {
                val sourceId = sourceId ?: (Injekt.get<GetAnime>().await(animeId)?.source ?: -1L)
                val (success, port) = startHttpServerService(context, sourceId)
                if (!success) {
                    withUIContext { Injekt.get<Application>().toast(AYMR.strings.http_server_start_failure) }
                    return
                }

                val video = video?.copyHttpServer(port)
                val intent = try {
                    ExternalIntents.newIntent(context, animeId, episodeId, video)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                    withUIContext { Injekt.get<Application>().toast(e.message) }
                    null
                } ?: return
                MacPlayers.open(intent)
            } else {
                context.startActivity(
                    PlayerActivity.newIntent(
                        context,
                        animeId,
                        episodeId,
                        hosterList,
                        hosterIndex,
                        videoIndex,
                    ),
                )
            }
        }

        suspend fun startHttpServerService(
            context: Context,
            sourceId: Long,
            timeout: Duration = 5.seconds,
        ): Pair<Boolean, Int> {
            HttpServerService.resetIsRunning()
            context.startService(
                Intent(context, HttpServerService::class.java)
                    .putExtra(HttpServerService.EXTRA_SOURCE_ID, sourceId),
            )

            val ready = withTimeoutOrNull(timeout) {
                HttpServerService.isRunning.first { it }
            }

            return Pair(ready == true, HttpServerService.port)
        }
    }
}

// Opening the app comes first
private val UPDATE_CHECK_DELAY = 5.seconds
