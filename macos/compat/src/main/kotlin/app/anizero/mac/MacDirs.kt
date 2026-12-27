package app.anizero.mac

import java.io.File

/** Where the app keeps its own files. */
object MacDirs {
    val isMac = System.getProperty("os.name").startsWith("Mac")

    val home = File(System.getProperty("user.home"))

    /** ANIZERO_HOME is for tests, so they do not touch the library of the user. */
    private val override = System.getenv("ANIZERO_HOME")?.let(::File)

    val data = made(
        override ?: if (isMac) {
            File(
                home,
                "Library/Application Support/AniZero",
            )
        } else {
            File(home, ".local/share/AniZero")
        },
    )

    val cache = made(
        override?.resolve("cache") ?: if (isMac) File(home, "Library/Caches/AniZero") else File(home, ".cache/AniZero"),
    )

    val files = made(File(data, "files"))

    val extensions = made(File(data, "extensions"))

    val temp = made(File(cache, "temp"))

    fun preferences(name: String): File {
        val safe = name.map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("")
        return File(made(File(data, "preferences")), "$safe.json")
    }

    fun database(name: String): File = File(made(File(data, "databases")), name)

    fun sub(parent: File, name: String): File = made(File(parent, name))

    private fun made(dir: File) = dir.apply { mkdirs() }
}
