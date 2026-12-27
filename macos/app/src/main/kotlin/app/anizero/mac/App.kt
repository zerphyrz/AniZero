package app.anizero.mac

import android.app.Application
import android.content.Context
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.util.DebugLogger
import dev.icerock.moko.resources.PluralsResource
import dev.icerock.moko.resources.StringResource
import dev.mihon.injekt.patchInjekt
import eu.kanade.domain.DomainModule
import eu.kanade.domain.SYDomainModule
import eu.kanade.domain.custominfo.CustomInfo
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.setAppCompatDelegateThemeMode
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.backup.create.BackupCreateJob
import eu.kanade.tachiyomi.data.coil.AnimeCoverKeyer
import eu.kanade.tachiyomi.data.coil.AnimeImageFetcher
import eu.kanade.tachiyomi.data.coil.AnimeKeyer
import eu.kanade.tachiyomi.data.coil.BufferedSourceFetcher
import eu.kanade.tachiyomi.data.coil.MangaCoverFetcher
import eu.kanade.tachiyomi.data.coil.MangaCoverKeyer
import eu.kanade.tachiyomi.data.coil.MangaKeyer
import eu.kanade.tachiyomi.data.coil.TachiyomiImageDecoder
import eu.kanade.tachiyomi.data.library.anime.AnimeLibraryUpdateJob
import eu.kanade.tachiyomi.data.library.manga.MangaLibraryUpdateJob
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.di.AppModule
import eu.kanade.tachiyomi.di.PreferenceModule
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.player.PlayerActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.system.CustomAppIcon
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import mihon.core.migration.Migrator
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.storage.AndroidStorageFolderProvider
import tachiyomi.domain.custominfo.repository.CustomAnimeInfoRepository
import tachiyomi.domain.custominfo.repository.CustomMangaInfoRepository
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What the class App does in the Android app: everything that has to be there before the window. */
class App : Application() {
    private val scope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.Default +
            CoroutineExceptionHandler { _, e -> Log.e("AniZero", "Failed in the background", e) },
    )

    override fun onCreate() {
        patchInjekt()
        Injekt.importModule(PreferenceModule(this))
        Injekt.importModule(AppModule(this))
        Injekt.importModule(DomainModule())
        Injekt.importModule(SYDomainModule())

        MacResources.texts = { name -> stringResource(find<StringResource>(name, MR.strings, AYMR.strings)) }
        MacResources.plurals = { name, count ->
            pluralStringResource(find<PluralsResource>(name, MR.plurals, AYMR.plurals), count, count)
        }
        MacExtensions.setUp()
        MacTools.find("libtorrent4j.dylib")?.let { System.setProperty("libtorrent4j.jni.path", it.path) }

        MacBridge.screens[MainActivity::class.java.name] = { Main.open(it) }
        MacBridge.screens[WebViewActivity::class.java.name] = WebViewActivity::open
        MacActivities.register(PlayerActivity::class.java.name, ::PlayerActivity)
        MacActivities.register(ReaderActivity::class.java.name, ::ReaderActivity)

        Notifications.createChannels(this)
        CustomInfo.animes.observe(Injekt.get<CustomAnimeInfoRepository>(), scope)
        CustomInfo.mangas.observe(Injekt.get<CustomMangaInfoRepository>(), scope)
        setAppCompatDelegateThemeMode(Injekt.get<UiPreferences>().themeMode().get())

        // There is one that needs no permission, another one can be chosen
        val storage = Injekt.get<StoragePreferences>().baseStorageDirectory()
        if (!storage.isSet()) {
            val folder = Injekt.get<AndroidStorageFolderProvider>()
            folder.directory().mkdirs()
            storage.set(folder.path())
        }

        val isVerbose = Injekt.get<NetworkPreferences>().verboseLogging().get()
        if (isVerbose) Log.setLevel(Log.VERBOSE)
        SingletonImageLoader.setSafe { newImageLoader(it, isVerbose) }

        val lastVersion = Injekt.get<PreferenceStore>().getInt(Preference.appStateKey("last_version_code"), 0)
        Migrator.initialize(
            old = lastVersion.get(),
            new = BuildConfig.VERSION_CODE,
            // There was no Mac app before
            migrations = emptyList(),
            onMigrationComplete = { lastVersion.set(BuildConfig.VERSION_CODE) },
        )
        scope.launch {
            CustomAppIcon(this@App).restore()
            BackupCreateJob.setupTask(this@App)
            AnimeLibraryUpdateJob.setupTask(this@App)
            MangaLibraryUpdateJob.setupTask(this@App)
        }
    }

    private fun newImageLoader(context: PlatformContext, isVerbose: Boolean): ImageLoader {
        val callFactory = lazy { Injekt.get<NetworkHelper>().client }
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory::value))
                add(TachiyomiImageDecoder.Factory())
                add(BufferedSourceFetcher.Factory())
                add(MangaCoverFetcher.MangaFactory(callFactory))
                add(MangaCoverFetcher.MangaCoverFactory(callFactory))
                add(AnimeImageFetcher.AnimeFactory(callFactory))
                add(AnimeImageFetcher.AnimeCoverFactory(callFactory))
                add(AnimeKeyer())
                add(MangaKeyer())
                add(AnimeCoverKeyer())
                add(MangaCoverKeyer())
            }
            .memoryCache {
                coil3.memory.MemoryCache.Builder().maxSizeBytes(MEMORY_CACHE).build()
            }
            .crossfade(300)
            .apply { if (isVerbose) logger(DebugLogger()) }
            .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(8))
            .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(3))
            .build()
    }

    /** The text with the [name] it has on Android. */
    private inline fun <reified T> find(name: String, vararg groups: Any): T = groups.firstNotNullOf { group ->
        runCatching { group.javaClass.getMethod("get" + name.replaceFirstChar(Char::uppercase)) }
            .getOrNull()?.invoke(group) as? T
    }

    companion object {
        private const val MEMORY_CACHE = 128L * 1024 * 1024

        fun create(): App = App().also {
            it.attach(MacContext as Context)
            MacContext.application = it
            it.onCreate()
        }
    }
}
