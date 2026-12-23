package eu.kanade.tachiyomi.util.storage

import android.content.Context
import android.provider.DocumentsContract
import com.hippo.unifile.UniFile
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File

/**
 * Moves a file or folder to another folder. If the storage can't move it, it's copied and only deleted once
 * everything was copied.
 *
 * @param parent the folder that this is in.
 * @param newParent the folder to move it to.
 * @param newName the name it gets there.
 * @return whether it was moved. If not, it's still in its original place.
 */
fun UniFile.moveTo(context: Context, parent: UniFile, newParent: UniFile, newName: String): Boolean {
    if (newParent.findFile(newName) != null) return false
    if (parent.uri == newParent.uri) return renameTo(newName)

    val oldName = name ?: return false
    if (uri.scheme == "file" && newParent.uri.scheme == "file") {
        val file = File(uri.path!!)
        if (file.renameTo(File(newParent.uri.path!!, newName))) return true
    } else if (newParent.findFile(oldName) == null) {
        val movedUri = try {
            DocumentsContract.moveDocument(context.contentResolver, uri, parent.uri, newParent.uri)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "The storage can't move files, copying instead" }
            null
        }
        if (movedUri != null) {
            if (oldName == newName) return true
            val moved = newParent.findFile(oldName)
            if (moved?.renameTo(newName) == true) return true
            // Put it back, as it wouldn't be found with its old name
            DocumentsContract.moveDocument(context.contentResolver, movedUri, newParent.uri, parent.uri)
            return false
        }
    }

    if (!copyTo(newParent, newName)) {
        newParent.findFile(newName)?.delete()
        return false
    }
    if (!delete()) logcat(LogPriority.WARN) { "Couldn't delete the original after copying it" }
    return true
}

private fun UniFile.copyTo(newParent: UniFile, newName: String): Boolean {
    return try {
        if (isDirectory) {
            val target = newParent.createDirectory(newName) ?: return false
            val files = listFiles() ?: return false
            files.all { file -> file.name?.let { file.copyTo(target, it) } == true }
        } else {
            val target = newParent.createFile(newName) ?: return false
            val copied = openInputStream().use { input ->
                target.openOutputStream().use { output -> input.copyTo(output) }
            }
            copied == length()
        }
    } catch (e: Exception) {
        logcat(LogPriority.ERROR, e) { "Failed to copy a file" }
        false
    }
}
