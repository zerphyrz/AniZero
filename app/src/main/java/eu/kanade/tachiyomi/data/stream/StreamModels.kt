package eu.kanade.tachiyomi.data.stream

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a device tells everyone in the network about itself, also without the PIN. */
@Serializable
data class StreamInfo(
    val id: String,
    val name: String,
    /** To recognize other web servers, which may answer with JSON as well. */
    val app: String = "",
)

@Serializable
data class StreamToken(val token: String)

@Serializable
data class StreamAnimeItem(
    val id: String,
    val title: String,
    /** Changes with the files, so new covers aren't taken from the cache. */
    val modified: Long = 0,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genre: String? = null,
    val status: Int = 0,
)

@Serializable
data class StreamEpisodeItem(
    val id: String,
    val name: String,
    val number: Float,
    val fileName: String,
    val modified: Long = 0,
    val scanlator: String? = null,
    val summary: String? = null,
)

@Serializable
data class StreamAnimeDetails(val anime: StreamAnimeItem, val episodes: List<StreamEpisodeItem>)

@Serializable
data class StreamSubtitle(val index: Int, val name: String)

internal val streamJson = Json { ignoreUnknownKeys = true }

/** Of the answers and requests of the app, see [StreamServer]. */
internal const val STREAM_APP = "AniZero"
internal const val STREAM_ID_HEADER = "X-AniZero-Id"
internal const val STREAM_TOKEN_HEADER = "X-AniZero-Token"
internal const val STREAM_PORT = 8765
