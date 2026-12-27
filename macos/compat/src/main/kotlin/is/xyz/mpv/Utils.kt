package `is`.xyz.mpv

import java.util.Locale
import kotlin.math.abs

object Utils {
    val PROTOCOLS = setOf(
        "file", "content", "http", "https", "data", "rtmp", "rtmps", "rtp", "rtsp", "mms", "mmst", "mmsh",
        "tcp", "udp", "lavf", "ftp",
    )

    fun prettyTime(d: Int, sign: Boolean = false): String {
        if (sign) return (if (d >= 0) "+" else "-") + prettyTime(abs(d))
        val hours = d / 3600
        val minutes = d % 3600 / 60
        val seconds = d % 60
        return if (hours == 0) {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        }
    }
}
