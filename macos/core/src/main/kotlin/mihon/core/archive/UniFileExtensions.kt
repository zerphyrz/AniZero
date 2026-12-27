package mihon.core.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import com.hippo.unifile.UniFile
import java.io.File

fun UniFile.openFileDescriptor(context: Context, mode: String): ParcelFileDescriptor =
    context.contentResolver.openFileDescriptor(uri, mode)

@Suppress("UnusedReceiverParameter")
fun UniFile.archiveReader(context: Context) = ArchiveReader(File(filePath!!))

fun UniFile.epubReader(context: Context) = EpubReader(archiveReader(context))
