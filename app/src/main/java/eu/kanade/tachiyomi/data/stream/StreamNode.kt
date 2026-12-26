package eu.kanade.tachiyomi.data.stream

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * A file or folder that is shared. UniFile asks the system again for the name, type and size of every
 * single file, which takes minutes with a large collection. This gets everything in a folder at once.
 */
interface StreamNode {
    val name: String
    val isDirectory: Boolean
    val size: Long
    val modified: Long

    /** Is the same for a file no matter which folder it was reached from. */
    val key: String

    fun children(): List<StreamNode>

    /** Can be read from any position. */
    fun open(): FileInputStream

    companion object {
        fun of(context: Context, uri: Uri): StreamNode? {
            return when {
                uri.scheme == "file" -> uri.path?.let { FileStreamNode(File(it)) }
                DocumentsContract.isTreeUri(uri) -> {
                    val id = if (DocumentsContract.isDocumentUri(context, uri)) {
                        DocumentsContract.getDocumentId(uri)
                    } else {
                        DocumentsContract.getTreeDocumentId(uri)
                    }
                    DocumentStreamNode(
                        context = context,
                        tree = uri,
                        documentId = id,
                        name = id.substringAfterLast('/').substringAfterLast(':'),
                        isDirectory = true,
                        size = 0,
                        modified = 0,
                    )
                }
                else -> null
            }
        }
    }
}

class FileStreamNode(private val file: File) : StreamNode {
    override val name: String = file.name
    override val isDirectory: Boolean = file.isDirectory
    override val size: Long get() = file.length()
    override val modified: Long = file.lastModified()
    override val key: String = file.path

    override fun children() = file.listFiles()?.map(::FileStreamNode).orEmpty()

    override fun open() = FileInputStream(file)
}

internal class DocumentStreamNode(
    private val context: Context,
    private val tree: Uri,
    private val documentId: String,
    override val name: String,
    override val isDirectory: Boolean,
    override val size: Long,
    override val modified: Long,
) : StreamNode {

    override val key: String = "${tree.authority}/$documentId"

    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)

    override fun children(): List<StreamNode> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        return try {
            context.contentResolver.query(uri, COLUMNS, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            DocumentStreamNode(
                                context = context,
                                tree = tree,
                                documentId = cursor.getString(0) ?: continue,
                                name = cursor.getString(1) ?: continue,
                                isDirectory = cursor.getString(2) == Document.MIME_TYPE_DIR,
                                size = if (cursor.isNull(3)) 0 else cursor.getLong(3),
                                modified = if (cursor.isNull(4)) 0 else cursor.getLong(4),
                            ),
                        )
                    }
                }
            }.orEmpty()
        } catch (e: Exception) {
            // Deleted, on an SD card that was removed, or not allowed anymore
            logcat(LogPriority.WARN, e) { "Failed to list a shared folder" }
            emptyList()
        }
    }

    override fun open(): FileInputStream {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Failed to open $name")
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor)
    }

    private companion object {
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
