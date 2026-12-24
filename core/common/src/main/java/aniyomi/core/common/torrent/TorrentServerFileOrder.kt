package aniyomi.core.common.torrent

/**
 * The order TorrServer gives its file ids in, for finding the file an id is for without asking it.
 */
object TorrentServerFileOrder : Comparator<String> {

    /** @return the position of each path of [paths] when sorted by the server. */
    fun sort(paths: List<String>): List<Int> {
        val indices = paths.indices.toList()
        return try {
            indices.sortedWith { a, b -> compare(paths[a], paths[b]) }
        } catch (_: IllegalArgumentException) {
            // The server's order contradicts itself for some names
            indices.sortedBy { paths[it] }
        }
    }

    override fun compare(a: String, b: String): Int {
        val prefix = a.commonPrefixWith(b).length
        val restA = a.substring(prefix)
        val restB = b.substring(prefix)
        val numberA = restA.takeWhile { it in '0'..'9' }.toLongOrNull()
        val numberB = restB.takeWhile { it in '0'..'9' }.toLongOrNull()
        return when {
            numberA != null && numberB != null -> numberA.compareTo(numberB)
            numberA != null -> -1
            numberB != null -> 1
            else -> restA.compareTo(restB)
        }
    }
}
