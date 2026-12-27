package tachiyomi.core.common.storage

import android.content.Context
import android.net.Uri
import app.anizero.mac.MacDirs
import java.io.File

/** Until another folder is chosen: "AniZero" in the Movies folder of the user. */
class AndroidStorageFolderProvider(
    @Suppress("UNUSED_PARAMETER") context: Context,
) : FolderProvider {

    override fun directory() = System.getenv("ANIZERO_HOME")?.let { File(it, "library") }
        ?: File(MacDirs.home, if (MacDirs.isMac) "Movies/AniZero" else "AniZero")

    override fun path(): String = Uri.fromFile(directory()).toString()
}
