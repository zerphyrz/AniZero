package `is`.xyz.mpv

import android.util.Log
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaFunction
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JsePlatform
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Runs the custom buttons and the scripts of the user. The libmpv that comes with the app is a small
 * one without Lua, so the "mp" functions they use are made here.
 */
internal class MpvScripts {
    private val thread = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "mpv scripts").apply { isDaemon = true }
    }
    private val messages = mutableMapOf<String, LuaFunction>()
    private val events = mutableMapOf<String, MutableList<LuaFunction>>()
    private val observed = mutableMapOf<String, MutableList<Pair<String, LuaFunction>>>()
    private val bindings = mutableMapOf<String, LuaFunction>()
    private var statistics: ScheduledFuture<*>? = null

    fun close() {
        thread.shutdownNow()
    }

    private fun run(block: () -> Unit) {
        if (thread.isShutdown) return
        runCatching {
            thread.execute {
                try {
                    block()
                } catch (e: LuaError) {
                    Log.w("mpv/script", e.message)
                } catch (e: Exception) {
                    Log.w("mpv/script", "Failed", e)
                }
            }
        }
    }

    fun load(path: String) = run {
        val file = File(path)
        val globals = JsePlatform.standardGlobals()
        globals.set("mp", functions(globals, file))
        globals.loadfile(file.path).call()
    }

    fun message(arguments: List<String>) = run {
        val name = arguments.firstOrNull() ?: return@run
        messages[name]?.invoke(LuaValue.varargsOf(arguments.drop(1).map(LuaValue::valueOf).toTypedArray()))
    }

    fun event(id: Int) = run {
        val name = when (id) {
            MPVLib.mpvEventId.MPV_EVENT_START_FILE -> "start-file"
            MPVLib.mpvEventId.MPV_EVENT_END_FILE -> "end-file"
            MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED -> "file-loaded"
            MPVLib.mpvEventId.MPV_EVENT_SEEK -> "seek"
            MPVLib.mpvEventId.MPV_EVENT_PLAYBACK_RESTART -> "playback-restart"
            else -> return@run
        }
        events[name]?.toList()?.forEach { it.call(LuaTable().apply { set("event", name) }) }
    }

    fun changed(property: String) = run {
        observed[property]?.toList()?.forEach { (type, function) ->
            function.call(LuaValue.valueOf(property), value(property, type))
        }
    }

    fun binding(name: String) {
        when {
            name == "stats/display-stats-toggle" -> toggleStatistics()
            name.startsWith("stats/display-page-") -> showStatistics(name.substringAfterLast('-').toIntOrNull() ?: 1)
            else -> run { bindings[name.substringAfterLast('/')]?.call() }
        }
    }

    // region Statistics

    private fun toggleStatistics() {
        if (statistics != null) {
            statistics?.cancel(false)
            statistics = null
            Mpv.run(arrayOf("show-text", "", "1"))
        } else {
            showStatistics(1)
        }
    }

    private fun showStatistics(page: Int) {
        statistics?.cancel(false)
        val text = STATISTICS[(page - 1).coerceIn(STATISTICS.indices)]
        statistics = thread.scheduleAtFixedRate(
            { Mpv.run(arrayOf("expand-properties", "show-text", text, "1500")) },
            0,
            1,
            TimeUnit.SECONDS,
        )
    }

    // endregion

    private fun value(property: String, type: String): LuaValue = when (type) {
        "none" -> LuaValue.NIL
        "bool" -> Mpv.getBoolean(property)?.let(LuaValue::valueOf)
        "number" -> Mpv.getDouble(property)?.let(LuaValue::valueOf)
        "native" -> Mpv.getBoolean(property)?.let(LuaValue::valueOf)
            ?: Mpv.getDouble(property)?.let(LuaValue::valueOf)
            ?: Mpv.getString(property)?.let(LuaValue::valueOf)
        else -> Mpv.getString(property)?.let(LuaValue::valueOf)
    } ?: LuaValue.NIL

    private fun text(value: LuaValue) = when {
        value.isboolean() -> if (value.toboolean()) "yes" else "no"
        else -> value.tojstring()
    }

    private fun functions(globals: Globals, file: File) = LuaTable().apply {
        fun function(vararg names: String, block: (Varargs) -> Varargs) {
            val function = object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs = block(args)
            }
            names.forEach { set(it, function) }
        }
        fun action(vararg names: String, block: (Varargs) -> Unit) = function(*names) {
            block(it)
            LuaValue.TRUE
        }
        fun getter(name: String, type: String) = function(name) {
            val found = value(it.checkjstring(1), type)
            if (found.isnil()) it.arg(2) else found
        }

        getter("get_property", "string")
        getter("get_property_osd", "string")
        getter("get_property_number", "number")
        getter("get_property_bool", "bool")
        getter("get_property_native", "native")
        action("set_property", "set_property_number", "set_property_bool", "set_property_native") {
            Mpv.set(it.checkjstring(1), text(it.arg(2)))
        }
        action("command") { Mpv.command(words(it.checkjstring(1))) }
        action("commandv") { args -> Mpv.command(Array(args.narg()) { text(args.arg(it + 1)) }) }
        action("command_native", "command_native_async") { args ->
            val table = args.checktable(1)
            Mpv.command(Array(table.length()) { text(table.get(it + 1)) })
        }
        action("osd_message") {
            Mpv.run(arrayOf("show-text", it.checkjstring(1), (it.optdouble(2, 1.0) * 1000).toInt().toString()))
        }
        action("register_script_message") { messages[it.checkjstring(1)] = it.checkfunction(2) }
        action("unregister_script_message") { messages -= it.checkjstring(1) }
        action("register_event") {
            events.getOrPut(it.checkjstring(1), ::mutableListOf) += it.checkfunction(2)
        }
        action("unregister_event") { args -> events.values.forEach { it -= args.checkfunction(1) } }
        action("observe_property") {
            val name = it.checkjstring(1)
            val type = it.optjstring(2, "none")
            observed.getOrPut(name, ::mutableListOf) += type to it.checkfunction(3)
            Mpv.observe(name, MPVLib.mpvFormat.MPV_FORMAT_NONE)
        }
        action("unobserve_property") { args ->
            observed.values.forEach { list -> list.removeAll { it.second == args.checkfunction(1) } }
        }
        action("add_key_binding", "add_forced_key_binding") {
            val key = it.arg(1)
            val name = if (it.isstring(2)) it.tojstring(2) else "key${bindings.size}"
            val function = if (it.isfunction(2)) it.checkfunction(2) else it.checkfunction(3)
            bindings[name] = function
            messages["anizero-key-$name"] = function
            if (key.isstring()) Mpv.run(arrayOf("keybind", key.tojstring(), "script-message anizero-key-$name"))
        }
        action("remove_key_binding") { bindings -= it.checkjstring(1) }
        action("add_hook", "enable_messages", "dispatch_event") {}
        function("add_timeout") { timer(it.checkdouble(1), it.checkfunction(2), repeat = false) }
        function("add_periodic_timer") { timer(it.checkdouble(1), it.checkfunction(2), repeat = true) }
        function("get_time") { LuaValue.valueOf(System.nanoTime() / 1e9) }
        function("get_script_name") { LuaValue.valueOf(file.nameWithoutExtension) }
        function("get_script_directory") { LuaValue.valueOf(file.parent) }
        function("find_config_file") {
            val found = File(file.parentFile.parentFile, it.checkjstring(1))
            if (found.exists()) LuaValue.valueOf(found.path) else LuaValue.NIL
        }

        val log = LuaTable()
        listOf("fatal", "error", "warn", "info", "verbose", "debug", "trace").forEach { level ->
            log.set(
                level,
                object : VarArgFunction() {
                    override fun invoke(args: Varargs): Varargs {
                        val message = (1..args.narg()).joinToString(" ") { args.tojstring(it) }
                        Log.i("mpv/${file.nameWithoutExtension}", message)
                        return NONE
                    }
                },
            )
        }
        val loaded = globals.get("package").get("loaded")
        loaded.set("mp", this)
        loaded.set("mp.msg", log)
        loaded.set("mp.options", LuaTable().apply { set("read_options", get("enable_messages")) })
    }

    private fun timer(seconds: Double, function: LuaFunction, repeat: Boolean): LuaTable {
        val millis = (seconds * 1000).toLong().coerceAtLeast(1)
        val action = Runnable {
            runCatching { function.call() }.onFailure { Log.w("mpv/script", it.message) }
        }
        val scheduled = if (repeat) {
            thread.scheduleAtFixedRate(action, millis, millis, TimeUnit.MILLISECONDS)
        } else {
            thread.schedule(action, millis, TimeUnit.MILLISECONDS)
        }
        val stop = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                scheduled.cancel(false)
                return NONE
            }
        }
        return LuaTable().apply {
            set("kill", stop)
            set("stop", stop)
        }
    }

    private fun words(command: String): Array<String?> =
        Regex(""""((?:[^"\\]|\\.)*)"|(\S+)""").findAll(command)
            .map { match -> match.groups[1]?.value?.replace("\\\"", "\"") ?: match.value }
            .toList().toTypedArray()

    private companion object {
        val STATISTICS = listOf(
            "\${filename}\n\nVideo: \${video-codec} \${hwdec-current}\n" +
                "\${video-params/w}x\${video-params/h} \${container-fps} fps, \${video-bitrate}\n" +
                "Dropped frames: \${frame-drop-count}\n\nAudio: \${audio-codec} \${audio-bitrate}\n" +
                "\${audio-params/samplerate} Hz, \${audio-params/channels}\n\n" +
                "Buffered: \${demuxer-cache-duration}\nA-V: \${avsync}",
            "Display: \${display-fps} fps\nEstimated: \${estimated-vf-fps} fps\nDecoder drops: " +
                "\${decoder-frame-drop-count}\nDelayed frames: \${vo-delayed-frame-count}",
            "Format: \${file-format}\nSize: \${file-size}\nBuffered: \${demuxer-cache-duration}\n" +
                "Speed: \${cache-speed}",
        )
    }
}
