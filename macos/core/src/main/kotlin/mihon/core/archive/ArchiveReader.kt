package mihon.core.archive

import com.github.junrar.Archive
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.ArchiveStreamFactory
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.CompressorStreamFactory
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Reads zip, rar, 7z and tar files, whatever their name ends with. */
class ArchiveReader(private val file: File) : Closeable {
    private val format: Format = file.inputStream().use { stream ->
        val start = stream.readNBytes(8)
        fun startsWith(vararg bytes: Int) = bytes.indices.all { start.getOrNull(it) == bytes[it].toByte() }
        when {
            startsWith('P'.code, 'K'.code) -> ZipFormat()
            startsWith('R'.code, 'a'.code, 'r'.code, '!'.code) -> RarFormat()
            startsWith('7'.code, 'z'.code, 0xBC, 0xAF) -> SevenZipFormat()
            else -> TarFormat()
        }
    }

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = block(format.entries().asSequence())

    fun getInputStream(entryName: String): InputStream? = format.open(entryName)

    override fun close() = format.close()

    private interface Format : Closeable {
        fun entries(): List<ArchiveEntry>
        fun open(name: String): InputStream?
    }

    private inner class ZipFormat : Format {
        private val zip = ZipFile.builder().setFile(file).get()
        override fun entries() = zip.entries.asSequence().map { ArchiveEntry(it.name, !it.isDirectory) }.toList()
        override fun open(name: String) = zip.getEntry(name)?.let(zip::getInputStream)
        override fun close() = zip.close()
    }

    private inner class RarFormat : Format {
        private val rar = try {
            Archive(file)
        } catch (e: com.github.junrar.exception.RarException) {
            throw IOException("This kind of rar file can't be opened", e)
        }
        private fun name(name: String) = name.replace('\\', '/')
        override fun entries() = rar.fileHeaders.map { ArchiveEntry(name(it.fileName), !it.isDirectory) }

        @Synchronized
        override fun open(name: String) = rar.fileHeaders.find { name(it.fileName) == name }
            // As a whole, because the file can only read one entry at a time
            ?.let { header -> rar.getInputStream(header).use { it.readAllBytes() }.inputStream() }
        override fun close() = rar.close()
    }

    private inner class SevenZipFormat : Format {
        private val archive = SevenZFile.builder().setFile(file).get()
        override fun entries() = archive.entries.map { ArchiveEntry(it.name, !it.isDirectory) }

        @Synchronized
        override fun open(name: String) = archive.entries.find { it.name == name }
            ?.let { entry -> archive.getInputStream(entry).use { it.readAllBytes() }.inputStream() }
        override fun close() = archive.close()
    }

    private inner class TarFormat : Format {
        private fun stream(): ArchiveInputStream<*> {
            val raw = BufferedInputStream(file.inputStream())
            return try {
                val plain = runCatching { CompressorStreamFactory.detect(raw) }.getOrNull()
                    ?.let { BufferedInputStream(CompressorStreamFactory().createCompressorInputStream(it, raw)) }
                    ?: raw
                ArchiveStreamFactory().createArchiveInputStream<ArchiveInputStream<*>>(plain)
            } catch (e: Exception) {
                raw.close()
                throw IOException("Not an archive: ${file.name}", e)
            }
        }

        override fun entries() = stream().use { tar ->
            generateSequence { tar.nextEntry }.map { ArchiveEntry(it.name, !it.isDirectory) }.toList()
        }

        override fun open(name: String): InputStream? {
            val tar = stream()
            while (true) {
                val entry = tar.nextEntry ?: break
                if (entry.name == name) return tar
            }
            tar.close()
            return null
        }

        override fun close() = Unit
    }
}
