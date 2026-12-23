package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.custominfo.model.CustomEntryInfo
import tachiyomi.domain.custominfo.model.CustomItemInfo

/**
 * Info copied from another source, for both anime and manga.
 */
@Serializable
class BackupCustomInfo(
    @ProtoNumber(1) var title: String? = null,
    @ProtoNumber(2) var author: String? = null,
    @ProtoNumber(3) var artist: String? = null,
    @ProtoNumber(4) var description: String? = null,
    @ProtoNumber(5) var genre: List<String> = emptyList(),
    @ProtoNumber(6) var status: Int? = null,
    @ProtoNumber(7) var items: List<BackupCustomItemInfo> = emptyList(),
) {
    // Covers aren't in backups, so there's nothing to know about their files
    fun toEntryInfo(entryId: Long) = CustomEntryInfo(
        entryId = entryId,
        title = title,
        author = author,
        artist = artist,
        description = description,
        genre = genre.ifEmpty { null },
        status = status?.toLong(),
    )

    /** @param idsByUrl the ids of the episodes or chapters of the entry. */
    fun toItemInfos(idsByUrl: Map<String, Long>) = items.mapNotNull { item ->
        idsByUrl[item.url]?.let { CustomItemInfo(it, item.name, item.summary, item.previewUrl) }
    }

    companion object {
        /** @param urlsById the urls of the episodes or chapters of the entry. */
        fun create(
            entry: CustomEntryInfo?,
            items: List<CustomItemInfo>,
            urlsById: Map<Long, String>,
        ): BackupCustomInfo? {
            if (entry == null) return null
            return BackupCustomInfo(
                title = entry.title,
                author = entry.author,
                artist = entry.artist,
                description = entry.description,
                genre = entry.genre.orEmpty(),
                status = entry.status?.toInt(),
                items = items.mapNotNull { item ->
                    urlsById[item.itemId]?.let { BackupCustomItemInfo(it, item.name, item.summary, item.previewUrl) }
                },
            )
        }
    }
}

@Serializable
class BackupCustomItemInfo(
    @ProtoNumber(1) var url: String,
    @ProtoNumber(2) var name: String,
    @ProtoNumber(3) var summary: String? = null,
    @ProtoNumber(4) var previewUrl: String? = null,
)
