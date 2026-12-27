package app.anizero.mac

import android.net.Uri
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser

/** The file window of the Mac. */
object MacFilePicker {
    private val frame: Frame? get() = Frame.getFrames().firstOrNull { it.isVisible }

    /** For automated tests: the answers to give instead of asking. */
    val answers = ArrayDeque<File?>()

    fun open(types: List<String>, onResult: (Uri?) -> Unit) = show(onResult) {
        FileDialog(frame, "", FileDialog.LOAD).run {
            // Only pictures are recognisable by their name; everything else may have any name
            if (types.isNotEmpty() && types.all { it.startsWith("image/") }) {
                setFilenameFilter { _, name -> IMAGES.any { name.endsWith(it, ignoreCase = true) } }
            }
            isVisible = true
            files.firstOrNull()
        }
    }

    fun save(name: String, onResult: (Uri?) -> Unit) = show(onResult) {
        FileDialog(frame, "", FileDialog.SAVE).run {
            file = name
            isVisible = true
            files.firstOrNull()
        }
    }

    fun openFolder(onResult: (Uri?) -> Unit) = show(onResult) {
        if (MacDirs.isMac) {
            System.setProperty("apple.awt.fileDialogForDirectories", "true")
            try {
                FileDialog(frame, "", FileDialog.LOAD).run {
                    isVisible = true
                    files.firstOrNull()
                }
            } finally {
                System.setProperty("apple.awt.fileDialogForDirectories", "false")
            }
        } else {
            JFileChooser().run {
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                if (showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) selectedFile else null
            }
        }
    }

    private fun show(onResult: (Uri?) -> Unit, ask: () -> File?) = EventQueue.invokeLater {
        val file = if (answers.isNotEmpty()) answers.removeFirst() else ask()
        onResult(file?.let(Uri::fromFile))
    }

    private val IMAGES = listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".heic", ".avif")
}
