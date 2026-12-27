package eu.kanade.tachiyomi.data.stream

import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.security.MessageDigest
import java.util.UUID

/** Another device whose anime can be watched here, because its PIN was entered. */
@Serializable
data class StreamDevice(
    val id: String,
    /** Isn't changed later on, it's part of the path of the downloads. */
    val name: String,
    val host: String,
    val port: Int,
    val token: String,
) {
    val sourceId: Long
        get() = MessageDigest.getInstance("SHA-256").digest("stream/$id".toByteArray())
            .take(8)
            .fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) } and Long.MAX_VALUE
}

/** None of these are part of backups, they only make sense on this device. */
class StreamPreferences(private val preferenceStore: PreferenceStore) {

    private val deviceId = preferenceStore.getString(Preference.appStateKey("stream_device_id"), "")

    val ownId: String
        @Synchronized get() = deviceId.get().ifEmpty {
            UUID.randomUUID().toString().replace("-", "").also(deviceId::set)
        }

    val ownName: String get() = Build.MODEL.orEmpty().ifBlank { "AniZero" }

    fun pin() = preferenceStore.getString(Preference.appStateKey("stream_pin"), "")

    fun tokens() = preferenceStore.getStringSet(Preference.appStateKey("stream_tokens"), emptySet())

    /** Shared in addition to the local anime and downloads. */
    fun folders() = preferenceStore.getStringSet(Preference.appStateKey("stream_folders"), emptySet())

    /** Shares all the time, also after a restart, and only stops when it's turned off. */
    fun alwaysOn() = preferenceStore.getBoolean(Preference.appStateKey("stream_always_on"), false)

    /** Some devices can't be reached anymore when they sleep. */
    fun stayAwake() = preferenceStore.getBoolean(Preference.appStateKey("stream_stay_awake"), false)

    fun devices() = preferenceStore.getObject(
        key = Preference.appStateKey("stream_devices"),
        defaultValue = emptyList<StreamDevice>(),
        serializer = { streamJson.encodeToString(it) },
        deserializer = {
            try {
                streamJson.decodeFromString<List<StreamDevice>>(it)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        },
    )

    @Synchronized
    fun device(id: String): StreamDevice? = devices().get().find { it.id == id }

    @Synchronized
    fun saveDevice(device: StreamDevice) {
        val devices = devices().get()
        val known = devices.find { it.id == device.id }
        devices().set(devices - setOfNotNull(known) + device.copy(name = known?.name ?: device.name))
    }

    @Synchronized
    fun updateAddress(id: String, host: String, port: Int) {
        devices().set(devices().get().map { if (it.id == id) it.copy(host = host, port = port) else it })
    }

    @Synchronized
    fun removeDevice(id: String) {
        devices().set(devices().get().filterNot { it.id == id })
    }

    fun access() = StreamAccess(
        object : StreamAccess.Store {
            override var pin: String
                get() = pin().get()
                set(value) = pin().set(value)
            override var tokens: Set<String>
                get() = tokens().get()
                set(value) = tokens().set(value)
        },
    )
}
