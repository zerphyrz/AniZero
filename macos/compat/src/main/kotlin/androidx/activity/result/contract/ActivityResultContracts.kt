package androidx.activity.result.contract

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.anizero.mac.MacFilePicker
import java.io.File

class ActivityResultContracts private constructor() {
    interface Contract<I, O> {
        fun launch(input: I, onResult: (O) -> Unit)
    }

    open class GetContent : Contract<String, Uri?> {
        open fun createIntent(context: Context, input: String) = Intent(Intent.ACTION_GET_CONTENT).setType(input)

        override fun launch(input: String, onResult: (Uri?) -> Unit) = MacFilePicker.open(listOf(input), onResult)
    }

    open class OpenDocument : Contract<Array<String>, Uri?> {
        override fun launch(input: Array<String>, onResult: (Uri?) -> Unit) =
            MacFilePicker.open(input.toList(), onResult)
    }

    open class OpenDocumentTree : Contract<Uri?, Uri?> {
        override fun launch(input: Uri?, onResult: (Uri?) -> Unit) = MacFilePicker.openFolder(onResult)
    }

    open class CreateDocument(@Suppress("UNUSED_PARAMETER") type: String) : Contract<String, Uri?> {
        override fun launch(input: String, onResult: (Uri?) -> Unit) = MacFilePicker.save(input) { uri ->
            // The one who asks for it expects that it is there already
            uri?.path?.let { runCatching { File(it).createNewFile() } }
            onResult(uri)
        }
    }

    /** The Mac asks by itself when it is needed. */
    open class RequestPermission : Contract<String, Boolean> {
        override fun launch(input: String, onResult: (Boolean) -> Unit) = onResult(true)
    }
}
