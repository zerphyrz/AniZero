package xyz.secozzi.torrserver

import app.anizero.mac.MacDirs
import app.anizero.mac.MacToasts
import app.anizero.mac.MacTools
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * The torrent streaming server, as a program that ends with the app. It's as large as the app itself,
 * so it's downloaded when it's needed for the first time.
 */
object TorrServer {
    private const val VERSION = "MatriX.153"
    private const val URL =
        "https://github.com/YouROK/TorrServer/releases/download/$VERSION/TorrServer-darwin-arm64"
    private const val SHA_256 = "3ed6fa2e8044f136f1f65e86180ba0d8da7edeab3d4fcdff3b6509759f097d27"

    private var process: Process? = null
    private var dir: File? = null

    fun registerLogCallback() = Unit

    /** @return the port, or -1 when it couldn't be started */
    @Synchronized
    fun startServer(port: String, path: String, proxyMode: String, proxyUrl: String): Int {
        process?.destroy()
        val dir = File(path, "torrserver").apply { mkdirs() }
        this.dir = dir
        val command = buildList {
            addAll(listOf(program().path, "--ip", "127.0.0.1", "--port", port, "--path", dir.path))
            if (proxyUrl.isNotEmpty()) addAll(listOf("--proxyurl", proxyUrl, "--proxymode", proxyMode))
        }
        val started = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(File(dir, "server.log"))
            .start()
        process = started
        Runtime.getRuntime().addShutdownHook(Thread { started.destroy() })
        repeat(100) {
            if (!started.isAlive) return -1
            if (answers(port)) return port.toInt()
            Thread.sleep(100)
        }
        started.destroy()
        return -1
    }

    /** The server reads them from this file for each torrent. */
    @Synchronized
    fun addTrackers(list: String) {
        val trackers = list.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
        dir?.resolve("trackers.txt")?.writeText(trackers.joinToString("\n"))
    }

    private fun program(): File {
        MacTools.find("TorrServer")?.let { return it }
        val file = File(MacDirs.sub(MacDirs.data, "tools"), "TorrServer-$VERSION")
        if (file.exists()) return file
        MacToasts.show(this, "Downloading the torrent server, only this once", true)
        val part = File(file.path + ".part")
        val connection = URI(URL).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(connection.inputStream, digest).use { input ->
            part.outputStream().use { input.copyTo(it, 1 shl 16) }
        }
        if (digest.digest().toHexString() != SHA_256) {
            part.delete()
            throw IOException("The torrent server was not downloaded correctly")
        }
        part.setExecutable(true)
        if (!part.renameTo(file)) throw IOException("Failed to save the torrent server")
        return file
    }

    private fun answers(port: String) = runCatching {
        val connection = URI("http://127.0.0.1:$port/echo").toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 500
        connection.readTimeout = 500
        connection.responseCode == 200
    }.getOrDefault(false)
}
