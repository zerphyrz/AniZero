package tachiyomi.data.custominfo

import tachiyomi.data.StringListColumnAdapter
import tachiyomi.domain.custominfo.model.CustomEntryInfo

internal fun mapCustomEntryInfo(
    entryId: Long,
    title: String?,
    author: String?,
    artist: String?,
    description: String?,
    genre: String?,
    status: Long?,
    coverModified: Long?,
    backgroundModified: Long?,
) = CustomEntryInfo(
    entryId = entryId,
    title = title,
    author = author,
    artist = artist,
    description = description,
    genre = genre?.let(StringListColumnAdapter::decode),
    status = status,
    coverModified = coverModified,
    backgroundModified = backgroundModified,
)
