package eu.kanade.domain.custominfo

import android.app.Application
import androidx.core.net.toUri
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import okhttp3.Headers
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import java.io.File
import java.io.IOException

/** What to copy from the other source. */
data class UpdateInfoOptions(
    val title: Boolean = true,
    val items: Boolean = true,
    val categories: Boolean = true,
    val cover: Boolean = true,
    val description: Boolean = true,
) {
    val isEmpty: Boolean
        get() = !title && !items && !categories && !cover && !description
}

/**
 * @param matchedItems how many of the episodes or chapters were found in the other source.
 * @param coverError why the cover couldn't be copied.
 */
data class UpdateInfoResult(
    val matchedItems: Int,
    val totalItems: Int,
    val coverError: Throwable?,
)

internal fun CustomEntryInfo.with(
    options: UpdateInfoOptions,
    title: String,
    author: String?,
    artist: String?,
    description: String?,
    genre: List<String>?,
    status: Long,
): CustomEntryInfo {
    var info = this
    if (options.title) {
        info = info.copy(title = title.ifBlank { null } ?: info.title)
    }
    if (options.categories) {
        info = info.copy(genre = genre?.filter { it.isNotBlank() }?.ifEmpty { null } ?: info.genre)
    }
    if (options.description) {
        info = info.copy(
            description = description?.ifBlank { null } ?: info.description,
            author = author?.ifBlank { null } ?: info.author,
            artist = artist?.ifBlank { null } ?: info.artist,
            // 0 is unknown
            status = status.takeIf { it != 0L } ?: info.status,
        )
    }
    return info
}

internal suspend fun loadImage(app: Application, url: String, client: OkHttpClient, headers: Headers): ByteArray {
    return withIOContext {
        val bytes = when {
            url.startsWith("content") -> app.contentResolver.openInputStream(url.toUri())?.use { it.readBytes() }
            url.startsWith("/") || url.startsWith("file://") -> File(url.removePrefix("file://")).readBytes()
            else -> client.newCall(GET(url, headers)).awaitSuccess().use { it.body.bytes() }
        }
        if (bytes == null || ImageUtil.findImageType(bytes.inputStream()) == null) {
            throw IOException("Not an image: $url")
        }
        bytes
    }
}

/** Deletes the image if it's still the one that was copied. */
internal fun File.deleteIfCopied(modified: Long?): Boolean {
    return modified != null && exists() && lastModified() == modified && delete()
}
