package `is`.xyz.mpv

import android.util.Log
import app.anizero.mac.MacTools
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/** The functions of libmpv that are used, by their C names. */
@Suppress("FunctionName", "ktlint:standard:function-naming")
internal interface LibMpv : Library {
    fun mpv_client_api_version(): Long
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_observe_property(ctx: Pointer, id: Long, name: String, format: Int): Int
    fun mpv_request_log_messages(ctx: Pointer, level: String): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer
    fun mpv_wakeup(ctx: Pointer)
    fun mpv_error_string(error: Int): String

    fun mpv_render_context_create(result: PointerByReference, mpv: Pointer, params: Pointer): Int
    fun mpv_render_context_set_update_callback(ctx: Pointer, callback: Update?, data: Pointer?)
    fun mpv_render_context_update(ctx: Pointer): Long
    fun mpv_render_context_render(ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_report_swap(ctx: Pointer)
    fun mpv_render_context_free(ctx: Pointer)

    fun interface Update : Callback {
        fun invoke(data: Pointer?)
    }

    companion object {
        private val options = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")

        val instance: LibMpv by lazy {
            MacTools.dir?.let { NativeLibrary.addSearchPath("mpv", it.path) }
            // mpv refuses to start when numbers are written with a comma
            Native.load("c", LibC::class.java).setlocale(if (com.sun.jna.Platform.isMac()) 4 else 1, "C")
            val name = if (com.sun.jna.Platform.isMac()) "mpv" else "libmpv.so.2"
            Native.load(name, LibMpv::class.java, options)
        }
    }

    private interface LibC : Library {
        fun setlocale(category: Int, locale: String): Pointer?
    }
}

internal object Mpv {
    val observers = CopyOnWriteArraySet<MPVLib.EventObserver>()
    val logObservers = CopyOnWriteArraySet<MPVLib.LogObserver>()

    @Volatile
    var handle: Pointer? = null
        private set
    val lib get() = LibMpv.instance

    private var events: Thread? = null
    private var scripts: MpvScripts? = null

    // Nothing may use the player anymore while it closes
    private val lock = java.util.concurrent.locks.ReentrantReadWriteLock()

    private inline fun <T> use(block: (Pointer) -> T): T? {
        val read = lock.readLock()
        read.lock()
        try {
            return handle?.let(block)
        } finally {
            read.unlock()
        }
    }

    fun create() {
        check(handle == null) { "The player is already open" }
        handle = lib.mpv_create() ?: error("The player could not be started")
        scripts = MpvScripts()
    }

    fun init() {
        val mpv = handle!!
        val result = lib.mpv_initialize(mpv)
        check(result >= 0) { "The player could not be started: ${lib.mpv_error_string(result)}" }
        lib.mpv_request_log_messages(mpv, "info")
        events = Thread({ listen(mpv) }, "mpv events").apply {
            isDaemon = true
            start()
        }
    }

    fun destroy() {
        val mpv = handle ?: return
        scripts?.close()
        scripts = null
        val write = lock.writeLock()
        write.lock()
        handle = null
        write.unlock()
        closing = true
        lib.mpv_wakeup(mpv)
        events?.takeIf { it != Thread.currentThread() }?.join()
        events = null
        closing = false
        observers.clear()
        logObservers.clear()
        lib.mpv_terminate_destroy(mpv)
    }

    fun setOption(name: String, value: String) = use { setNew(it, name, value, lib::mpv_set_option_string) } ?: -1

    fun set(name: String, value: String): Int = use { setNew(it, name, value, lib::mpv_set_property_string) } ?: -1

    /**
     * What the app uses that is newer than this mpv, with its values. The delay is the same for both
     * subtitles here. Without a style, mpv draws a box when the color for it can be seen.
     */
    private val newer = ConcurrentHashMap(
        mapOf(BORDER_STYLE to NO_BOX, BACK_COLOR to INVISIBLE, SECOND_DELAY to "0.000000"),
    )

    private fun setNew(mpv: Pointer, name: String, value: String, set: (Pointer, String, String) -> Int): Int {
        if (!newer.containsKey(name) || hasBorderStyle) return set(mpv, name, value)
        newer[name] = value
        if (name == SECOND_DELAY) return 0
        return set(mpv, BACK_COLOR, if (newer[BORDER_STYLE] == NO_BOX) INVISIBLE else newer.getValue(BACK_COLOR))
    }

    /** Both came with the same version. */
    private val hasBorderStyle by lazy { lib.mpv_client_api_version() >= (2 shl 16) + 4 }

    fun getString(name: String): String? = use { mpv ->
        if (newer.containsKey(name) && !hasBorderStyle) return newer[name]
        lib.mpv_get_property_string(mpv, name)?.let { text ->
            text.getString(0, "UTF-8").also { lib.mpv_free(text) }
        }
    }

    fun getDouble(name: String): Double? = getString(name)?.toDoubleOrNull()

    fun getInt(name: String): Int? = getDouble(name)?.toInt()

    fun getBoolean(name: String): Boolean? = when (getString(name)) {
        "yes" -> true
        "no" -> false
        else -> null
    }

    fun observe(name: String, format: Int) {
        use { lib.mpv_observe_property(it, 0, name, format) }
    }

    fun command(command: Array<out String?>) {
        when (command.firstOrNull()) {
            // This libmpv has no Lua
            "load-script" -> scripts?.load(command[1]!!)
            "script-binding" -> scripts?.binding(command[1]!!)
            else -> run(command)
        }
    }

    // Since mpv 0.38 there is a position before the options
    private val hasLoadPosition by lazy { lib.mpv_client_api_version() >= (2 shl 16) + 3 }

    fun run(command: Array<out String?>): Int = use { mpv ->
        val words = command.map { it.orEmpty() }.toMutableList()
        if (words[0] == "loadfile" && words.size == 5 && !hasLoadPosition) words.removeAt(3)
        val result = lib.mpv_command(mpv, arrayOf(*words.toTypedArray(), null))
        if (result < 0) Log.w("mpv", "${command.joinToString(" ")}: ${lib.mpv_error_string(result)}")
        result
    } ?: -1

    @Volatile
    private var closing = false

    private fun listen(mpv: Pointer) {
        while (!closing) {
            val event = lib.mpv_wait_event(mpv, -1.0)
            val id = event.getInt(0)
            if (id == 0) continue
            if (id == MPVLib.mpvEventId.MPV_EVENT_SHUTDOWN) return
            runCatching { handle(id, event) }.onFailure { Log.e("mpv", "Failed to handle event $id", it) }
        }
    }

    private fun handle(id: Int, event: Pointer) {
        val data = event.getPointer(16)
        when (id) {
            MPVLib.mpvEventId.MPV_EVENT_PROPERTY_CHANGE -> {
                val name = data.getPointer(0).getString(0, "UTF-8")
                val value = data.getPointer(16)
                val format = data.getInt(8)
                scripts?.changed(name)
                observers.forEach { observer ->
                    when (format) {
                        MPVLib.mpvFormat.MPV_FORMAT_FLAG -> observer.eventProperty(name, value.getInt(0) != 0)
                        MPVLib.mpvFormat.MPV_FORMAT_INT64 -> observer.eventProperty(name, value.getLong(0))
                        MPVLib.mpvFormat.MPV_FORMAT_DOUBLE -> observer.eventProperty(name, value.getDouble(0))
                        MPVLib.mpvFormat.MPV_FORMAT_STRING ->
                            observer.eventProperty(name, value.getPointer(0).getString(0, "UTF-8"))
                        else -> observer.eventProperty(name)
                    }
                }
            }
            MPVLib.mpvEventId.MPV_EVENT_LOG_MESSAGE -> {
                val prefix = data.getPointer(0).getString(0, "UTF-8")
                val text = data.getPointer(16).getString(0, "UTF-8").trimEnd()
                val level = data.getInt(24)
                logObservers.forEach { it.logMessage(prefix, level, text) }
            }
            MPVLib.mpvEventId.MPV_EVENT_CLIENT_MESSAGE -> {
                val count = data.getInt(0)
                val arguments = data.getPointer(8).getPointerArray(0, count).map { it.getString(0, "UTF-8") }
                scripts?.message(arguments)
            }
            else -> {
                if (id == MPVLib.mpvEventId.MPV_EVENT_END_FILE && data.getInt(0) == END_FILE_ERROR) {
                    val error = lib.mpv_error_string(data.getInt(4))
                    observers.forEach { it.efEvent(error) }
                }
                scripts?.event(id)
                observers.forEach { it.event(id) }
            }
        }
    }

    private const val END_FILE_ERROR = 4
    private const val BORDER_STYLE = "sub-border-style"
    private const val BACK_COLOR = "sub-back-color"
    private const val SECOND_DELAY = "secondary-sub-delay"
    private const val NO_BOX = "outline-and-shadow"
    private const val INVISIBLE = "#00000000"
}

/** Parameters end with an empty one, and must be kept until the call is done. */
internal class RenderParams(vararg params: Pair<Int, Pointer>) {
    private val kept = params
    val pointer = com.sun.jna.Memory(16L * (params.size + 1)).apply {
        clear()
        kept.forEachIndexed { index, (type, data) ->
            setInt(16L * index, type)
            setPointer(16L * index + 8, data)
        }
    }

    companion object {
        const val API_TYPE = 1
        const val OPENGL_INIT_PARAMS = 2
        const val OPENGL_FBO = 3
        const val FLIP_Y = 4
        const val BLOCK_FOR_TARGET_TIME = 12
        const val SW_SIZE = 17
        const val SW_FORMAT = 18
        const val SW_STRIDE = 19
        const val SW_POINTER = 20

        fun text(value: String) = com.sun.jna.Memory(value.length + 1L).apply { setString(0, value) }
        fun ints(vararg values: Int) = com.sun.jna.Memory(4L * values.size).apply { write(0, values, 0, values.size) }
        fun size(value: Long) = com.sun.jna.Memory(8).apply { setNativeLong(0, NativeLong(value)) }
    }
}
