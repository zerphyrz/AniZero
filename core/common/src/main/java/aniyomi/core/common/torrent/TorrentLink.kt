package aniyomi.core.common.torrent

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A video link that points to a torrent.
 *
 * @param url a magnet, or the address of a .torrent file if [isFile].
 * @param index the file the link asks for, or 0 if it doesn't say.
 */
data class TorrentLink(val url: String, val isFile: Boolean, val index: Int) {

    companion object {
        private val INDEX = Regex("""[?&]index=(\d+)""")
        private val INFO_HASH = Regex("""[0-9a-zA-Z]{32,40}""")

        /**
         * Extensions give magnets, .torrent files, or links to the torrent server. The latter stop
         * working when the server is restarted, so they're turned back into the torrent they are for.
         *
         * @return null if [videoUrl] isn't a torrent.
         */
        fun parse(videoUrl: String): TorrentLink? {
            val index = INDEX.find(videoUrl)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (videoUrl.startsWith("magnet:", ignoreCase = true)) return TorrentLink(videoUrl, false, index)

            // The port is 0 in links made before the torrent server was started, which isn't a valid URL
            val url = videoUrl.replaceFirst("http://127.0.0.1:0/", "http://127.0.0.1/").toHttpUrlOrNull()
                ?: return null
            if (url.host in LOCAL_HOSTS && url.pathSegments.first() == "stream") {
                val link = url.queryParameter("link") ?: return null
                if (INFO_HASH.matches(link)) return TorrentLink("magnet:?xt=urn:btih:$link", false, index)
                return parse(link)?.copy(index = index)
            }
            if (url.encodedPath.endsWith(".torrent", ignoreCase = true)) return TorrentLink(videoUrl, true, index)
            return null
        }

        private val LOCAL_HOSTS = setOf("127.0.0.1", "localhost")
    }
}
