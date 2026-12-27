@file:JvmName("MacContentKt")

package androidx.core.content

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File
import java.util.concurrent.Executor

inline fun SharedPreferences.edit(commit: Boolean = false, action: SharedPreferences.Editor.() -> Unit) {
    val editor = edit()
    action(editor)
    if (commit) editor.commit() else editor.apply()
}

inline fun <reified T : Any> Context.getSystemService(): T? = getSystemService(T::class.java)

fun contentValuesOf(vararg pairs: Pair<String, Any?>) = ContentValues()

object ContextCompat {
    const val RECEIVER_EXPORTED = 2
    const val RECEIVER_NOT_EXPORTED = 4

    @Suppress("UNUSED_PARAMETER")
    fun getMainExecutor(context: Context) = Executor(java.awt.EventQueue::invokeLater)

    fun getDrawable(context: Context, id: Int): Drawable? = context.resources.getDrawable(id)
    fun getColor(context: Context, id: Int): Int = context.resources.getColor(id)
    fun getExternalFilesDirs(context: Context, type: String?): Array<File> = context.getExternalFilesDirs(type)
    fun startForegroundService(context: Context, intent: android.content.Intent) {
        context.startService(intent)
    }
    fun checkSelfPermission(context: Context, permission: String) = 0

    fun registerReceiver(context: Context, receiver: BroadcastReceiver, filter: IntentFilter, flags: Int) {
        context.registerReceiver(receiver, filter)
    }
}

object PermissionChecker {
    const val PERMISSION_GRANTED = 0
    fun checkSelfPermission(context: Context, permission: String) = PERMISSION_GRANTED
}

object FileProvider {
    fun getUriForFile(context: Context, authority: String, file: File): Uri = Uri.fromFile(file)
}
