package app.anizero.mac

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import java.io.File

/** Other video players the user may have, under the names their Android versions have where there are any. */
object MacPlayers {
    const val IINA = "com.colliderli.iina"
    private const val VLC = "org.videolan.vlc"
    private const val MPV = "is.xyz.mpv"

    private class Player(val id: String, val name: String, val program: String) {
        val file: File?
            get() = listOf(File("/Applications"), File(MacDirs.home, "Applications"))
                .map { File(it, "$name.app/Contents/MacOS/$program") }
                .find(File::exists)
    }

    private val players = listOf(
        Player(IINA, "IINA", "iina-cli"),
        Player(VLC, "VLC", "VLC"),
        Player(MPV, "mpv", "mpv"),
    )

    fun installed(): List<PackageInfo> = players.filter { it.file != null }.map { player ->
        PackageInfo().also {
            it.packageName = player.id
            it.versionName = ""
            it.applicationInfo = ApplicationInfo().apply {
                packageName = player.id
                nonLocalizedLabel = player.name
            }
        }
    }

    /** Whether [intent] is a video for another player. */
    fun canOpen(intent: Intent) = intent.action == Intent.ACTION_VIEW && intent.type.orEmpty().startsWith("video/")

    fun open(intent: Intent) {
        val id = intent.component?.packageName ?: intent.`package`
        val uri = intent.data ?: return
        val video = if (uri.scheme == null || uri.scheme == "file") uri.path!! else uri.toString()
        val player = players.find { it.id == id && it.file != null } ?: players.find { it.file != null }
        val command = if (player == null) {
            if (video.startsWith("/")) listOf("open", video) else listOf("open", "-a", "QuickTime Player", video)
        } else {
            listOf(player.file!!.path) + arguments(player, intent) + video
        }
        ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    private fun arguments(player: Player, intent: Intent): List<String> {
        val headers = intent.getStringArrayExtra("headers").orEmpty().toList().chunked(2)
            .filter { it.size == 2 }.associate { (name, value) -> name to value }
        val seconds = intent.getIntExtra("position", 0) / 1000
        val title = intent.getStringExtra("title")
        val subtitles = (intent.extras?.get("subs") as? Array<*>).orEmpty().map { it.toString() }
        fun header(name: String) = headers.entries.find { it.key.equals(name, ignoreCase = true) }?.value
        if (player.id == VLC) {
            return listOfNotNull(
                header("User-Agent")?.let { "--http-user-agent=$it" },
                header("Referer")?.let { "--http-referrer=$it" },
                "--start-time=$seconds".takeIf { seconds > 0 },
                title?.let { "--meta-title=$it" },
            )
        }
        val prefix = if (player.id == IINA) "--mpv-" else "--"
        return buildList {
            if (seconds > 0) add("${prefix}start=$seconds")
            title?.let { add("${prefix}force-media-title=$it") }
            // Only the second kind can be repeated, a value may have a comma
            headers.forEach { (name, value) -> add("${prefix}http-header-fields-append=$name: $value") }
            subtitles.forEach { add("${prefix}sub-files-append=$it") }
        }
    }
}
