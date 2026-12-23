package tachiyomi.domain.entries.anime.model

/**
 * An episode of an anime that other anime were fused into.
 *
 * @param number the episode number, which replaces the one of the source.
 * @param animeUrl the anime that the episode is from, or null if it's from the anime it's in.
 * @param originalName the name before fusing.
 * @param originalNumber the number before fusing.
 */
data class FusedEpisode(
    val episodeId: Long,
    val number: Double,
    val animeUrl: String?,
    val animeTitle: String?,
    val originalName: String,
    val originalNumber: Double,
)
