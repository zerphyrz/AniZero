package tachiyomi.domain.custominfo.model

/**
 * Info copied from another source that is shown instead of the info of an anime or manga.
 * The original info is kept as is, because downloads are found by their original names.
 *
 * Fields that are null aren't replaced.
 */
data class CustomEntryInfo(
    val entryId: Long,
    val title: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genre: List<String>? = null,
    val status: Long? = null,
    /** Modification time of the custom cover file, to only delete the ones that were copied. */
    val coverModified: Long? = null,
    /** Modification time of the custom background file, to only delete the ones that were copied. */
    val backgroundModified: Long? = null,
)
