package tachiyomi.domain.custominfo.service

/**
 * Reads the names of torrents and video files, for example
 * `[Group] Some Anime - 12 [1080p WEB-DL AVC AAC][MultiSub].mkv`.
 */
object ReleaseName {

    private val fileExtension = Regex("""\.(mkv|mp4|avi|webm|m4v|mov|ts|m2ts|wmv|flv|ogm)$""", RegexOption.IGNORE_CASE)
    private val resolution = Regex("""\b(\d{3,4}p|4k|\d{3,4}x\d{3,4})\b""", RegexOption.IGNORE_CASE)
    private val tag = Regex("""\[[^\[\]]*]|\([^()]*\)|【[^【】]*】""")

    private val seasonEpisode = Regex(
        """\bS\d{1,2}[ ._-]?E(\d{1,4}(?:\.\d)?)(?:v\d)?\b(?!\s*[-~]\s*E?\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val explicitEpisode = Regex(
        """\b(?:episode|ep|e)[ ._]?(\d{1,4}(?:\.\d)?)(?:v\d)?\b(?!\s*[-~]\s*\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val dashEpisode = Regex(
        """\s[-–]\s(\d{1,4}(?:\.\d)?)(?:v\d)?(?=\s|$)(?!\s*[-~]\s*\d)""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingEpisode = Regex("""(?<![-~])\s(\d{1,3}(?:\.\d)?)(?:v\d)?\s*$""", RegexOption.IGNORE_CASE)
    private val leadingEpisode =
        Regex("""^\s*(\d{1,3}(?:\.\d)?)(?:v\d)?(?=\s*$|\s+-\s|\.\s)""", RegexOption.IGNORE_CASE)

    /** Everything from the season, episode or quality on isn't part of the title. */
    private val endOfTitle = Regex(
        """\s[-–]\s\d{1,4}(\.\d)?(v\d)?(?=\s|$)|\bS\d{1,2}([ ._-]?E\d{1,4})?\b|\b(?:episode|ep)[ .]?\d+""" +
            """|\b(\d{3,4}p|4k)\b|\b(BD|BDRip|BluRay|WEB-?DL|WEBRip|WEB|HEVC|x26[45]|Batch)\b|\s[/|]\s""",
        RegexOption.IGNORE_CASE,
    )

    fun isRelease(name: String): Boolean {
        return FOLDER in name || fileExtension.containsMatchIn(name.trim()) || resolution.containsMatchIn(name)
    }

    /**
     * The number of the episode, or null if the name doesn't have one or is of several episodes.
     */
    fun parseEpisodeNumber(name: String): Double? {
        val cleaned = clean(name)
        val match = seasonEpisode.find(cleaned)
            ?: explicitEpisode.find(cleaned)
            ?: withoutTags(cleaned).let { title ->
                dashEpisode.findAll(title).lastOrNull()
                    ?: trailingEpisode.find(title)
                    ?: leadingEpisode.find(title)
            }
        return match?.groupValues?.get(1)?.toDoubleOrNull()
    }

    /**
     * The title to search for in other sources. Names that aren't of a release are returned as is.
     */
    fun parseTitle(name: String): String {
        if (!isRelease(name) && !name.trimStart().startsWith("[")) return name

        val title = withoutTags(clean(name))
        val end = endOfTitle.findAll(title).firstOrNull { it.range.first > 0 }?.range?.first ?: title.length
        return title.substring(0, end)
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '.', '|', '/')
            .ifBlank { name }
    }

    private fun clean(name: String): String {
        val file = name.substringAfterLast(FOLDER).trim().replace(fileExtension, "")
        val spaced = file.replace('_', ' ')
        // Some.Anime.S01E12.1080p.WEB
        return if (' ' !in spaced) spaced.replace(Regex("""\.(?!\d\b(?!\.\d{3}))"""), " ") else spaced
    }

    private fun withoutTags(name: String): String {
        var result = name
        while (true) {
            val next = result.replace(tag, " ")
            if (next == result) return result.trimEnd()
            result = next
        }
    }

    /** Separates the folder from the file in the episode names of the Nyaa extension. */
    private const val FOLDER = "\uD83D\uDCC2"
}
