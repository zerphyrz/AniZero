package tachiyomi.domain.custominfo.model

/**
 * Info copied from another source that is shown instead of the info of an episode or chapter.
 */
data class CustomItemInfo(
    val itemId: Long,
    val name: String,
    val summary: String? = null,
    val previewUrl: String? = null,
)
