package eu.kanade.tachiyomi.source

/**
 * Name under which extensions built with extensions-lib 1.6 and newer refer to a [MangaSource].
 */
interface Source : MangaSource {

    /**
     * Whether the source has support for latest updates.
     */
    val supportsLatest: Boolean
}
