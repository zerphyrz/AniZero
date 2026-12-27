package logcat

import android.util.Log

/* The interface of Square's logcat, which is only made for Android. */

enum class LogPriority(val priorityInt: Int) { VERBOSE(2), DEBUG(3), INFO(4), WARN(5), ERROR(6), ASSERT(7) }

inline fun Any.logcat(priority: LogPriority = LogPriority.DEBUG, tag: String? = null, message: () -> String) {
    if (Log.isLoggable("", priority.priorityInt)) {
        val name = tag ?: javaClass.name.substringAfterLast('.').substringBefore('$')
        Log.println(priority.priorityInt, name, message())
    }
}

inline fun logcat(tag: String, priority: LogPriority = LogPriority.DEBUG, message: () -> String) {
    if (Log.isLoggable(tag, priority.priorityInt)) Log.println(priority.priorityInt, tag, message())
}

fun Throwable.asLog(): String = stackTraceToString()
