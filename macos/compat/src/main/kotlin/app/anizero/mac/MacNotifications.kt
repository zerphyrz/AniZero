package app.anizero.mac

import android.app.Notification
import java.util.concurrent.ConcurrentHashMap

/**
 * Shows messages in the Notification Center. Progress is not shown there: it changes all the time,
 * and the app already shows it.
 */
object MacNotifications {
    private val shown = ConcurrentHashMap<String, String>()

    fun notify(key: String, notification: Notification) {
        if (notification.ongoing || notification.silent) return
        val title = notification.title?.toString().orEmpty()
        val text = notification.text?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        // One message for a group is enough
        if (notification.group != null && !notification.groupSummary) return
        if (shown.put(key, "$title\n$text") == "$title\n$text" || !MacDirs.isMac) return
        // The texts are arguments and not a part of the script, so they can hold anything
        val script = "on run argv\ndisplay notification (item 2 of argv) with title (item 1 of argv)\nend run"
        runCatching { ProcessBuilder("/usr/bin/osascript", "-e", script, title.ifBlank { "AniZero" }, text).start() }
    }

    fun cancel(key: String) {
        shown -= key
    }
}
