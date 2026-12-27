package eu.kanade.tachiyomi.ui.webview

import android.content.Context
import android.content.Intent
import app.anizero.mac.MacBridge
import app.anizero.mac.MacWebPages
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.source.online.HttpSource
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import tachiyomi.domain.source.manga.service.MangaSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Web pages have a window of their own, whose cookies are the ones of the app. */
object WebViewActivity {
    private const val URL_KEY = "url_key"
    private const val SOURCE_KEY = "source_key"
    private const val TITLE_KEY = "title_key"

    fun newIntent(context: Context, url: String, sourceId: Long? = null, title: String? = null): Intent =
        Intent(context, WebViewActivity::class.java).apply {
            putExtra(URL_KEY, url)
            putExtra(SOURCE_KEY, sourceId)
            putExtra(TITLE_KEY, title)
        }

    fun open(intent: Intent) {
        val url = intent.getStringExtra(URL_KEY) ?: return
        open(url, intent.extras?.getLong(SOURCE_KEY)?.takeIf { it != 0L }, intent.getStringExtra(TITLE_KEY))
    }

    fun open(url: String, sourceId: Long?, title: String?, onClosed: () -> Unit = {}) {
        val headers = sourceId?.let { id ->
            runCatching {
                (Injekt.get<MangaSourceManager>().get(id) as? HttpSource)?.headers
                    ?: (Injekt.get<AnimeSourceManager>().get(id) as? AnimeHttpSource)?.headers
            }.getOrNull()
        }?.toMultimap().orEmpty().mapValues { it.value.firstOrNull().orEmpty() }
        if (!MacWebPages.open(url, title, headers, onClosed)) {
            MacBridge.open(url)
            onClosed()
        }
    }
}
