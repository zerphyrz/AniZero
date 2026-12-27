package androidx.core.app

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import app.anizero.mac.MacNotifications

@Suppress("UNUSED_PARAMETER")
class NotificationCompat {
    sealed class Style

    class BigTextStyle : Style() {
        internal var text: CharSequence? = null
        fun bigText(text: CharSequence?) = apply { this.text = text }
        fun setBigContentTitle(title: CharSequence?) = this
    }

    class BigPictureStyle : Style() {
        fun bigPicture(picture: Bitmap?) = this
        fun bigLargeIcon(icon: Bitmap?) = this
    }

    class Action {
        class Builder(icon: Int, title: CharSequence?, intent: PendingIntent?) {
            fun build() = Action()
        }
    }

    class Builder(private val context: Context, channelId: String) {
        private val notification = Notification()

        fun setContentTitle(value: CharSequence?) = apply { notification.title = value }
        fun setContentText(value: CharSequence?) = apply { notification.text = value }
        fun setSubText(value: CharSequence?) = this
        fun setTicker(value: CharSequence?) = this
        fun setStyle(style: Style?) = apply { (style as? BigTextStyle)?.text?.let { notification.text = it } }
        fun setSmallIcon(id: Int) = this
        fun setLargeIcon(bitmap: Bitmap?) = this
        fun setColor(color: Int) = this
        fun setOngoing(value: Boolean) = apply { notification.ongoing = value }
        fun setAutoCancel(value: Boolean) = this
        fun setOnlyAlertOnce(value: Boolean) = this
        fun setSilent(value: Boolean) = apply { notification.silent = value }
        fun setNumber(value: Int) = this
        fun setWhen(value: Long) = this
        fun setShowWhen(value: Boolean) = this
        fun setCategory(value: String?) = this
        fun setGroup(value: String?) = apply { notification.group = value }
        fun setGroupSummary(value: Boolean) = apply { notification.groupSummary = value }
        fun setGroupAlertBehavior(value: Int) = this
        fun setForegroundServiceBehavior(value: Int) = this
        fun setProgress(max: Int, progress: Int, indeterminate: Boolean) =
            apply { notification.ongoing = max != 0 || indeterminate }
        fun setContentIntent(value: PendingIntent?) = apply { notification.contentIntent = value }
        fun setDeleteIntent(value: PendingIntent?) = this
        fun addAction(icon: Int, title: CharSequence?, intent: PendingIntent?) = this
        fun clearActions() = this
        fun setTimeoutAfter(millis: Long) = this
        fun setUsesChronometer(value: Boolean) = this
        var priority = PRIORITY_DEFAULT
        fun build() = notification.let { from ->
            Notification().apply {
                title = from.title
                text = from.text
                ongoing = from.ongoing
                silent = from.silent
                group = from.group
                groupSummary = from.groupSummary
                contentIntent = from.contentIntent
            }
        }
    }

    companion object {
        const val PRIORITY_MIN = -2
        const val PRIORITY_LOW = -1
        const val PRIORITY_DEFAULT = 0
        const val PRIORITY_HIGH = 1
        const val GROUP_ALERT_ALL = 0
        const val GROUP_ALERT_SUMMARY = 1
        const val GROUP_ALERT_CHILDREN = 2
        const val CATEGORY_PROGRESS = "progress"
        const val FOREGROUND_SERVICE_IMMEDIATE = 1
    }
}

@Suppress("UNUSED_PARAMETER")
class NotificationManagerCompat private constructor() {
    class NotificationWithIdAndTag(val tag: String?, val id: Int, val notification: Notification) {
        constructor(id: Int, notification: Notification) : this(null, id, notification)
    }

    fun notify(id: Int, notification: Notification) = notify(null, id, notification)
    fun notify(tag: String?, id: Int, notification: Notification) =
        MacNotifications.notify("$tag/$id", notification)
    fun notify(all: List<NotificationWithIdAndTag>) = all.forEach { notify(it.tag, it.id, it.notification) }
    fun cancel(id: Int) = cancel(null, id)
    fun cancel(tag: String?, id: Int) = MacNotifications.cancel("$tag/$id")
    fun areNotificationsEnabled() = true
    fun createNotificationChannelGroupsCompat(groups: List<NotificationChannelGroupCompat>) = Unit
    fun createNotificationChannelsCompat(channels: List<NotificationChannelCompat>) = Unit
    fun deleteNotificationChannel(id: String) = Unit

    fun cancelAll() = Unit

    companion object {
        const val IMPORTANCE_MIN = 1
        const val IMPORTANCE_LOW = 2
        const val IMPORTANCE_DEFAULT = 3
        const val IMPORTANCE_HIGH = 4
        private val instance = NotificationManagerCompat()
        fun from(context: Context) = instance
    }
}

@Suppress("UNUSED_PARAMETER")
class NotificationChannelGroupCompat {
    class Builder(id: String) {
        fun setName(name: CharSequence?) = this
        fun build() = NotificationChannelGroupCompat()
    }
}

@Suppress("UNUSED_PARAMETER")
class NotificationChannelCompat {
    class Builder(id: String, importance: Int) {
        fun setName(name: CharSequence?) = this
        fun setGroup(id: String?) = this
        fun setShowBadge(show: Boolean) = this
        fun setSound(uri: android.net.Uri?, attributes: Any?) = this
        fun build() = NotificationChannelCompat()
    }
}
