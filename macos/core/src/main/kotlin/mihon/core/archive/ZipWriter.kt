package mihon.core.archive

import android.content.Context
import com.hippo.unifile.UniFile
import java.io.Closeable
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Pages are already compressed pictures, so they are only stored. */
class ZipWriter(val context: Context, file: UniFile) : Closeable {
    private val zip = ZipOutputStream(file.openOutputStream().buffered()).apply { setMethod(ZipOutputStream.STORED) }

    fun write(file: UniFile) {
        val bytes = file.openInputStream().use { it.readBytes() }
        val entry = ZipEntry(file.name!!).apply {
            size = bytes.size.toLong()
            compressedSize = size
            crc = CRC32().apply { update(bytes) }.value
            time = file.lastModified()
        }
        zip.putNextEntry(entry)
        zip.write(bytes)
        zip.closeEntry()
    }

    override fun close() = zip.close()
}
