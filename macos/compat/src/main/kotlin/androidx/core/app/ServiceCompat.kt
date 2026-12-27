package androidx.core.app

import android.app.Notification
import android.app.Service

@Suppress("UNUSED_PARAMETER")
object ServiceCompat {
    const val STOP_FOREGROUND_REMOVE = 1

    fun startForeground(service: Service, id: Int, notification: Notification, type: Int) =
        service.startForeground(id, notification)

    fun stopForeground(service: Service, flags: Int) = service.stopForeground(flags)
}
