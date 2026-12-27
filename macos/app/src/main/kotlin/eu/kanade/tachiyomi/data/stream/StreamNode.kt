package eu.kanade.tachiyomi.data.stream

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream

/** A file or folder that is shared. */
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
        @Suppress("UNUSED_PARAMETER")
        fun of(context: Context, uri: Uri): StreamNode? = uri.path?.let { FileStreamNode(File(it)) }
    }
}

class FileStreamNode(private val file: File) : StreamNode {
    override val name: String = file.name
    override val isDirectory: Boolean = file.isDirectory
    override val size: Long get() = file.length()
    override val modified: Long = file.lastModified()
    override val key: String = file.path

    // The Finder leaves files that are only for itself
    override fun children() = file.listFiles()?.filterNot { it.name.startsWith('.') }?.map(::FileStreamNode).orEmpty()

    override fun open() = FileInputStream(file)
}
