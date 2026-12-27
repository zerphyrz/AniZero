package app.anizero.mac

import android.app.ActivityManager
import android.app.Application
import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The context the app and its extensions run in. */
object MacContext : Context() {
    const val PACKAGE = "app.anizero"

    /** Extensions ask for the application. */
    @JvmStatic
    lateinit var application: Application

    private val services = mutableMapOf<String, Any>()
    private val preferences = ConcurrentHashMap<String, MacPreferences>()
    private val resolver = ContentResolver()

    init {
        addService(CONNECTIVITY_SERVICE, ConnectivityManager.INSTANCE)
        addService(POWER_SERVICE, PowerManager())
        addService(NOTIFICATION_SERVICE, NotificationManager())
        addService(CLIPBOARD_SERVICE, ClipboardManager())
        if (MacDirs.isMac) addService(NSD_SERVICE, NsdManager())
        addService(WIFI_SERVICE, WifiManager())
        addService(ACTIVITY_SERVICE, ActivityManager())
    }

    fun addService(name: String, service: Any) {
        services[name] = service
    }

    override fun getApplicationContext(): Context = if (::application.isInitialized) application else this
    override fun getPackageManager() = MacPackageManager
    override fun getContentResolver() = resolver
    override fun getResources(): Resources = Resources.getSystem()
    override fun getPackageName() = PACKAGE
    override fun getApplicationInfo() = MacPackageManager.ownInfo
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        preferences.computeIfAbsent(name) { MacPreferences(it) }
    override fun deleteSharedPreferences(name: String) =
        (getSharedPreferences(name, MODE_PRIVATE) as MacPreferences).delete()
    override fun getDataDir() = MacDirs.data
    override fun getFilesDir() = MacDirs.files
    override fun getExternalFilesDir(type: String?): File =
        if (type == null) MacDirs.files else MacDirs.sub(MacDirs.files, type)
    override fun getCacheDir() = MacDirs.cache
    override fun getDatabasePath(name: String) = MacDirs.database(name)
    override fun getSystemService(name: String): Any? = services[name]
    override fun getSystemServiceName(cls: Class<*>) = services.entries.firstOrNull { cls.isInstance(it.value) }?.key
    override fun startActivity(intent: Intent) = MacBridge.startActivity(intent)
    override fun sendBroadcast(intent: Intent) = MacServices.broadcast(intent)
    override fun startService(intent: Intent) = intent.component.also { MacServices.start(intent) }
    override fun stopService(intent: Intent) = MacServices.stop(intent)
}
