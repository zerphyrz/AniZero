package tachiyomi.core.common.storage

import android.content.Context
import com.hippo.unifile.UniFile
import java.io.File

class UniFileTempFileManager(context: Context) {

    private val dir = File(context.externalCacheDir, "tmp")

    fun createTempFile(file: UniFile): File {
        dir.mkdirs()
        // Prefix must be 3+ chars
        val temporary = File.createTempFile(file.nameWithoutExtension.orEmpty().padEnd(3), null, dir)
        file.openInputStream().use { input -> temporary.outputStream().use(input::copyTo) }
        return temporary
    }

    fun deleteTempFiles() {
        dir.deleteRecursively()
    }
}
