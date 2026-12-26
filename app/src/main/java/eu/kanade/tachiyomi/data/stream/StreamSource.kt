package eu.kanade.tachiyomi.data.stream

import eu.kanade.tachiyomi.animesource.UnmeteredSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimeRelation
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.injectLazy
import java.io.IOException

/**
 * The anime another device shares with [StreamServer]. As a source like any other, it has everything
 * they have: the library, watch progress, history, and downloads to keep episodes on this device.
 */
class StreamSource(private val device: StreamDevice) : AnimeHttpSource(), UnmeteredSource {

    private val streamNetwork: StreamNetwork by injectLazy()
    private val discovery: StreamDiscovery by injectLazy()
    private val preferences: StreamPreferences by injectLazy()
    private val context: android.app.Application by injectLazy()

    override val id: Long = device.sourceId
    override val name: String = device.name
    override val lang: String = "other"
    override val supportsLatest: Boolean = true
    override val supportsRelatedAnime: Boolean = false

    /** Never the real one, which changes. [AddressInterceptor] replaces it. */
    override val baseUrl: String = "http://${device.id}.$FAKE_DOMAIN"

    override fun getHomeUrl(): String = address().url().build().toString()

    override fun toString(): String = name

    override val client: OkHttpClient by lazy {
        streamNetwork.client.newBuilder()
            .addInterceptor(AddressInterceptor(device.id, ::address, ::token) { runBlocking { discovery.locate(it) } })
            .build()
    }

    private fun current() = preferences.device(device.id) ?: device

    private fun address() = current().let { StreamAddress(it.host, it.port) }

    private fun token() = current().token

    private suspend inline fun <reified T> get(path: String): T = withIOContext {
        client.newCall(Request.Builder().url("$baseUrl$path").build()).await().use { response ->
            if (response.code == 401) throw IOException(context.stringResource(AYMR.strings.stream_error_pin, name))
            if (response.code == 404) throw IOException(context.stringResource(AYMR.strings.stream_error_missing, name))
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            streamJson.decodeFromString<T>(response.body.string())
        }
    }

    private suspend fun list(): List<StreamAnimeItem> = try {
        get("/api/anime")
    } catch (e: StreamUnreachableException) {
        throw IOException(context.stringResource(AYMR.strings.stream_error_unreachable, name), e)
    }

    override suspend fun getPopularAnime(page: Int) = AnimesPage(list().map(::toSAnime), false)

    override suspend fun getLatestUpdates(page: Int) =
        AnimesPage(list().sortedByDescending { it.modified }.map(::toSAnime), false)

    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage {
        val words = query.trim().split(' ').filter { it.isNotEmpty() }
        val animes = list().filter { anime -> words.all { anime.title.contains(it, ignoreCase = true) } }
        return AnimesPage(animes.map(::toSAnime), false)
    }

    private fun toSAnime(item: StreamAnimeItem) = SAnime.create().apply {
        url = "/api/anime/${item.id}"
        title = item.title
        thumbnail_url = "$baseUrl/cover/${item.id}?v=${item.modified}"
        author = item.author
        artist = item.artist
        description = item.description
        genre = item.genre
        status = item.status
    }

    private suspend fun details(anime: SAnime): StreamAnimeDetails = try {
        get(anime.url)
    } catch (e: StreamUnreachableException) {
        throw IOException(context.stringResource(AYMR.strings.stream_error_unreachable, name), e)
    }

    @Deprecated("Use the combined suspend API instead", ReplaceWith("getAnimeEpisodeUpdate"))
    override suspend fun getAnimeDetails(anime: SAnime): SAnime =
        toSAnime(details(anime).anime).apply { initialized = true }

    @Deprecated("Use the combined suspend API instead", ReplaceWith("getAnimeEpisodeUpdate"))
    override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> {
        val details = details(anime)
        return details.episodes.map { item ->
            SEpisode.create().apply {
                url = StreamServer.videoPath(details.anime.id, item)
                name = item.name
                episode_number = item.number
                date_upload = item.modified
                scanlator = item.scanlator
                summary = item.summary
            }
        }
    }

    override suspend fun getRelatedAnimeList(anime: SAnime): List<AnimeRelation> = emptyList()

    @Deprecated("Use the hoster version instead")
    override suspend fun getVideoList(episode: SEpisode): List<Video> {
        // Also makes sure that the address is right, the player only gets one try
        val ids = episode.url.split('/').filter { it.isNotEmpty() }.drop(1).take(2).joinToString("/")
        val subtitles = try {
            get<List<StreamSubtitle>>("/api/subtitles/$ids")
        } catch (e: StreamUnreachableException) {
            throw IOException(context.stringResource(AYMR.strings.stream_error_unreachable, name), e)
        }
        val address = address()
        val root = "http://${address.host}:${address.port}"
        // In the link instead of a header, for other players and download managers
        val token = "t=${token()}"
        return listOf(
            Video(
                videoUrl = "$root${episode.url}?$token",
                videoTitle = name,
                subtitleTracks = subtitles.map { Track("$root/subtitle/$ids/${it.index}?$token", it.name) },
            ),
        )
    }

    /** Lets the player reach the device, which may be in a Wi-Fi that isn't used otherwise. */
    fun connectPlayer() = streamNetwork.useFor(address().host)

    companion object {
        const val FAKE_DOMAIN = "stream.invalid"
    }
}

class StreamUnreachableException(cause: Throwable?) : IOException("The device can't be reached", cause)

/** Sends requests to the current address of a device, and looks for it when it isn't there anymore. */
class AddressInterceptor(
    private val id: String,
    private val address: () -> StreamAddress,
    private val token: () -> String,
    private val locate: (id: String) -> StreamAddress?,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.host.endsWith(StreamSource.FAKE_DOMAIN)) {
            // The links the player gets, when they're downloaded
            return chain.proceed(request)
        }
        val failure = try {
            val response = chain.proceed(request.to(address()))
            // Another device has the address now
            if (response.header(STREAM_ID_HEADER) == id) return response
            response.close()
            null
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            e
        }
        val newAddress = locate(id) ?: throw StreamUnreachableException(failure)
        return chain.proceed(request.to(newAddress))
    }

    private fun Request.to(address: StreamAddress) = newBuilder()
        .url(url.newBuilder().scheme("http").host(address.host).port(address.port).build())
        .header(STREAM_TOKEN_HEADER, token())
        .build()
}
