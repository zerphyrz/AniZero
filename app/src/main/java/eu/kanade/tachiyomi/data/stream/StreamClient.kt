package eu.kanade.tachiyomi.data.stream

import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class StreamAddress(val host: String, val port: Int) {
    fun url(): HttpUrl.Builder = HttpUrl.Builder().scheme("http").host(host).port(port)

    companion object {
        /** @return null if [text] can't be an address, with or without a port. */
        fun parse(text: String): StreamAddress? {
            val address = text.trim().removePrefix("http://").substringBefore('/')
            val port = address.substringAfter(':', "$STREAM_PORT").toIntOrNull()?.takeIf { it in 1..65535 }
                ?: return null
            val host = address.substringBefore(':').ifEmpty { return null }
            return try {
                StreamAddress(host, port).also { it.url().build() }
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

/** Talks to devices that aren't known yet. */
class StreamClient(client: OkHttpClient) {

    private val probeClient = client.newBuilder()
        // A phone whose Wi-Fi sleeps between messages can take a second for each answer
        .connectTimeout(4, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    /** @return null if there's no device that shares something at [address]. */
    suspend fun info(address: StreamAddress): StreamInfo? {
        val request = Request.Builder().url(address.url().addPathSegments("api/info").build()).build()
        return try {
            probeClient.newCall(request).await().use { response ->
                if (!response.isSuccessful || response.header(STREAM_ID_HEADER) == null) return null
                val content = withContext(Dispatchers.IO) { response.body.string() }
                streamJson.decodeFromString<StreamInfo>(content).takeIf { it.app == STREAM_APP }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    sealed interface PairResult {
        data class Success(val token: String) : PairResult
        data object WrongPin : PairResult
        data class Locked(val seconds: Int) : PairResult
        data object Unreachable : PairResult
    }

    suspend fun pair(address: StreamAddress, pin: String): PairResult {
        val request = Request.Builder()
            .url(address.url().addPathSegments("api/pair").build())
            .post(FormBody.Builder().add("pin", pin).build())
            .build()
        return try {
            probeClient.newCall(request).await().use { response ->
                val content = withContext(Dispatchers.IO) { response.body.string() }
                when (response.code) {
                    200 -> PairResult.Success(streamJson.decodeFromString<StreamToken>(content).token)
                    403 -> PairResult.WrongPin
                    429 -> PairResult.Locked(content.toIntOrNull() ?: 30)
                    else -> PairResult.Unreachable
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            PairResult.Unreachable
        } catch (_: IllegalArgumentException) {
            PairResult.Unreachable
        }
    }
}
