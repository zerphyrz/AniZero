package app.anizero.mac

import java.io.File

/** The programs and libraries that come with the app, in its folder. */
object MacTools {
    /** Set by the packaged app; without it the ones of the system are used, for development. */
    val dir: File? = System.getProperty("compose.application.resources.dir")?.let(::File)

    val ffmpeg: String get() = tool("ffmpeg")
    val ffprobe: String get() = tool("ffprobe")

    fun tool(name: String): String = find(name)?.path ?: name

    fun find(name: String): File? = dir?.resolve(name)?.takeIf(File::exists)?.also {
        // Copying the app from a zip can lose this
        if (!it.canExecute()) it.setExecutable(true)
    }
}
