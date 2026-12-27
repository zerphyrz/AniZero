package com.hippo.unifile

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** The file access of the Android app, on plain files. */
class UniFile private constructor(private var file: File) {

    val uri: Uri get() = Uri.fromFile(file)
    val name: String? get() = file.name
    val filePath: String? get() = file.path
    val parentFile: UniFile? get() = file.parentFile?.let(::UniFile)
    val isDirectory: Boolean get() = file.isDirectory
    val isFile: Boolean get() = file.isFile
    val type: String?
        get() = if (isDirectory) null else java.net.URLConnection.guessContentTypeFromName(file.name)

    fun exists() = file.exists()
    fun length() = file.length()
    fun lastModified() = file.lastModified()
    fun canRead() = file.canRead()
    fun canWrite() = file.canWrite()

    fun findFile(name: String?): UniFile? = name?.let { File(file, it) }?.takeIf(File::exists)?.let(::UniFile)

    fun findFile(name: String, ignoreCase: Boolean): UniFile? =
        findFile(name) ?: if (ignoreCase) listFiles()?.find { it.name.equals(name, true) } else null

    fun createFile(name: String?): UniFile? {
        val child = File(file, name ?: return null)
        if (child.exists()) return if (child.isFile) UniFile(child) else null
        file.mkdirs()
        return if (runCatching { child.createNewFile() }.getOrDefault(false)) UniFile(child) else null
    }

    fun createDirectory(name: String?): UniFile? {
        val child = File(file, name ?: return null)
        return if (child.isDirectory || child.mkdirs()) UniFile(child) else null
    }

    fun listFiles(): Array<UniFile>? =
        // The Finder leaves .DS_Store files and network drives leave ._ ones
        file.listFiles { _, name -> name != ".DS_Store" && !name.startsWith("._") }
            ?.map(::UniFile)?.toTypedArray()

    fun listFiles(filter: FilenameFilter): Array<UniFile>? =
        listFiles()?.filter { filter.accept(this, it.name) }?.toTypedArray()

    fun interface FilenameFilter {
        fun accept(dir: UniFile, name: String?): Boolean
    }

    fun openInputStream(): InputStream = FileInputStream(file)
    fun openOutputStream(): OutputStream = FileOutputStream(file)
    fun openOutputStream(append: Boolean): OutputStream = FileOutputStream(file, append)

    /** Removes a link itself, not what it leads to. */
    fun delete(): Boolean {
        if (file.isDirectory && !Files.isSymbolicLink(file.toPath())) {
            file.listFiles()?.forEach { UniFile(it).delete() }
        }
        return file.delete()
    }

    fun renameTo(name: String?): Boolean {
        val target = File(file.parentFile, name ?: return false)
        if (target == file) return true
        val moved = runCatching {
            // Only a change of capitals gives the same file on most Macs
            if (Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSameFile(file.toPath(), target.toPath())
            ) {
                return false
            }
            Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }.isSuccess
        if (moved) file = target
        return moved
    }

    override fun equals(other: Any?) = other is UniFile && other.file == file
    override fun hashCode() = file.hashCode()
    override fun toString() = file.path

    companion object {
        @JvmStatic
        fun fromFile(file: File?): UniFile? = file?.let(::UniFile)

        @JvmStatic
        fun fromUri(context: Context?, uri: Uri?): UniFile? =
            if (uri?.scheme == null || uri.scheme == "file") uri?.path?.let { UniFile(File(it)) } else null
    }
}
