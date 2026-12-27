package app.anizero.mac

import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Settings in a file. Every value is stored with its type, and the file is replaced as a whole, so
 * it is never half written. Changes that follow each other quickly are written together.
 */
class MacPreferences internal constructor(private val file: File) : SharedPreferences {

    constructor(name: String) : this(MacDirs.preferences(name))

    private var values: Map<String, Any> = read()
    private val listeners = CopyOnWriteArraySet<OnSharedPreferenceChangeListener>()
    private var pending: ScheduledFuture<*>? = null

    private fun read(): Map<String, Any> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            Json.parseToJsonElement(file.readText()).jsonObject.mapNotNull { (key, element) ->
                val (type, value) = element.jsonObject.entries.first()
                val decoded: Any = when (type) {
                    "s" -> value.jsonPrimitive.content
                    "i" -> value.jsonPrimitive.content.toInt()
                    "l" -> value.jsonPrimitive.content.toLong()
                    "f" -> value.jsonPrimitive.content.toFloat()
                    "b" -> value.jsonPrimitive.content.toBoolean()
                    "a" -> value.jsonArray.mapTo(linkedSetOf()) { it.jsonPrimitive.content }
                    else -> return@mapNotNull null
                }
                key to decoded
            }.toMap()
        }.getOrElse {
            // Keep the broken file instead of writing over it
            file.renameTo(File(file.path + ".broken"))
            emptyMap()
        }
    }

    @Synchronized
    private fun write() {
        pending?.cancel(false)
        pending = null
        val json = buildJsonObject {
            values.forEach { (key, value) ->
                val (type, element) = when (value) {
                    is String -> "s" to JsonPrimitive(value)
                    is Int -> "i" to JsonPrimitive(value)
                    is Long -> "l" to JsonPrimitive(value)
                    is Float -> "f" to JsonPrimitive(value.toString())
                    is Boolean -> "b" to JsonPrimitive(value)
                    is Set<*> -> "a" to JsonArray(value.map { JsonPrimitive(it as String) })
                    else -> return@forEach
                }
                put(key, JsonObject(mapOf<String, JsonElement>(type to element)))
            }
        }
        val next = File(file.path + ".new")
        next.writeText(json.toString())
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    @Synchronized
    private fun update(clear: Boolean, changes: Map<String, Any?>, now: Boolean) {
        val before = values
        val after = if (clear) mutableMapOf() else before.toMutableMap()
        changes.forEach { (key, value) -> if (value == null) after -= key else after[key] = value }
        values = after
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }
        if (changed.isNotEmpty()) {
            if (now) {
                write()
            } else if (pending == null) {
                unwritten += this
                pending = writer.schedule({ flush() }, 300, TimeUnit.MILLISECONDS)
            }
            changed.forEach { key -> listeners.forEach { it.onSharedPreferenceChanged(this, key) } }
        }
    }

    @Synchronized
    private fun flush() {
        unwritten -= this
        if (pending != null) write()
    }

    fun delete(): Boolean {
        edit().clear().commit()
        return file.delete()
    }

    override fun getAll(): Map<String, *> = values.toMap()
    override fun contains(key: String) = key in values

    @Suppress("UNCHECKED_CAST")
    private fun <T> get(key: String, default: T): T = (values[key] ?: return default) as T

    override fun getString(key: String, default: String?): String? = get(key, default)
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = get(key, default)
    override fun getInt(key: String, default: Int): Int = get(key, default)
    override fun getLong(key: String, default: Long): Long = get(key, default)
    override fun getFloat(key: String, default: Float): Float = get(key, default)
    override fun getBoolean(key: String, default: Boolean): Boolean = get(key, default)

    override fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {
        listeners += listener
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {
        listeners -= listener
    }

    override fun edit(): SharedPreferences.Editor = Editor()

    private inner class Editor : SharedPreferences.Editor {
        private val changes = linkedMapOf<String, Any?>()
        private var clear = false

        private fun put(key: String, value: Any?) = apply { changes[key] = value }

        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value?.toSet())
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = put(key, null)
        override fun clear() = apply { clear = true }

        override fun commit(): Boolean {
            update(clear, changes, now = true)
            return true
        }

        override fun apply() = update(clear, changes, now = false)
    }

    companion object {
        private val writer = Executors.newSingleThreadScheduledExecutor {
            Thread(it, "Preferences").apply { isDaemon = true }
        }
        private val unwritten = CopyOnWriteArraySet<MacPreferences>()

        init {
            Runtime.getRuntime().addShutdownHook(Thread { flushAll() })
        }

        /** Writes what is still waiting to be written. */
        fun flushAll() = unwritten.forEach { it.flush() }
    }
}
