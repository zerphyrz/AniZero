package app.anizero.mac

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import javax.swing.SwingUtilities

/** Starts the services and receivers of the Android app, by the class an intent names. */
object MacServices {
    private val running = mutableMapOf<String, Service>()
    private var starts = 0

    val hasRunning: Boolean get() = running.isNotEmpty()

    private fun find(name: String): Class<*>? = runCatching { Class.forName(name) }.getOrNull()

    fun start(intent: Intent) {
        val name = intent.component?.className ?: return
        SwingUtilities.invokeLater {
            try {
                val service = running.getOrPut(name) {
                    val cls = find(name) ?: return@invokeLater
                    (cls.getDeclaredConstructor().newInstance() as Service).apply { onCreate() }
                }
                service.onStartCommand(intent, 0, ++starts)
            } catch (e: Exception) {
                Log.e("Services", "Failed to start $name", e)
            }
        }
    }

    fun stop(intent: Intent): Boolean {
        val service = running[intent.component?.className] ?: return false
        stop(service)
        return true
    }

    fun stop(service: Service) = SwingUtilities.invokeLater {
        if (running.values.remove(service)) service.onDestroy()
    }

    private val receivers = java.util.concurrent.ConcurrentHashMap<BroadcastReceiver, IntentFilter>()

    fun register(receiver: BroadcastReceiver, filter: IntentFilter) {
        receivers[receiver] = filter
    }

    fun unregister(receiver: BroadcastReceiver) {
        receivers.remove(receiver)
    }

    fun broadcast(intent: Intent) {
        receivers.filterValues { it.matches(intent) }.keys.forEach { receiver ->
            SwingUtilities.invokeLater { receiver.onReceive(MacContext.applicationContext, intent) }
        }
        val cls = intent.component?.className?.let(::find) ?: return
        if (!BroadcastReceiver::class.java.isAssignableFrom(cls)) return
        SwingUtilities.invokeLater {
            val receiver = cls.getDeclaredConstructor().newInstance() as BroadcastReceiver
            receiver.onReceive(MacContext.applicationContext, intent)
        }
    }
}
