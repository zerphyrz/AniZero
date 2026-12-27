package com.arthenica.ffmpegkit

import app.anizero.mac.MacTools
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** FFmpeg as a program next to the app instead of a library in it, with the interface the app uses. */
object FFmpegKit {
    fun executeWithArguments(arguments: Array<String>) = Session().also { it.run(ffmpeg(arguments)) }

    fun executeWithArgumentsAsync(arguments: Array<String>, onComplete: (Session) -> Unit): Session =
        executeWithArgumentsAsync(arguments, onComplete, null, null)

    fun executeWithArgumentsAsync(
        arguments: Array<String>,
        onComplete: (Session) -> Unit,
        logCallback: LogCallback?,
        statisticsCallback: StatisticsCallback?,
    ): Session = Session().also { session ->
        session.logCallback = logCallback
        session.statisticsCallback = statisticsCallback
        pool.execute {
            session.run(ffmpeg(arguments))
            onComplete(session)
        }
    }

    fun cancel(sessionId: Long) {
        sessions[sessionId]?.cancel()
    }

    // -progress gives the numbers in a fixed form, and nothing should wait for an answer
    private fun ffmpeg(arguments: Array<String>) =
        listOf(MacTools.ffmpeg, "-hide_banner", "-nostdin", "-nostats", "-loglevel", "level+warning") +
            listOf("-progress", "pipe:1") +
            arguments
}

object FFprobeKit {
    fun executeWithArguments(arguments: Array<String>) = Session().also { it.run(ffprobe(arguments)) }

    fun executeWithArgumentsAsync(
        arguments: Array<String>,
        onComplete: (Session) -> Unit,
        executor: ExecutorService,
    ): Session = Session().also { session ->
        executor.execute {
            session.run(ffprobe(arguments))
            onComplete(session)
        }
    }

    private fun ffprobe(arguments: Array<String>) = listOf(MacTools.ffprobe) + arguments
}

private val pool = Executors.newCachedThreadPool { Thread(it, "FFmpeg").apply { isDaemon = true } }
private val sessions = ConcurrentHashMap<Long, Session>()
private val nextId = AtomicLong(1)

class Session internal constructor() {
    val sessionId = nextId.getAndIncrement()
    internal var logCallback: LogCallback? = null
    internal var statisticsCallback: StatisticsCallback? = null
    private val text = StringBuffer()

    @Volatile
    private var process: Process? = null

    @Volatile
    private var cancelled = false

    private var code = ReturnCode(-1)

    fun getReturnCode(): ReturnCode? = code

    fun getOutput(): String? = text.toString()

    val allLogsAsString: String get() = text.toString()

    fun cancel() {
        cancelled = true
        process?.destroy()
    }

    internal fun run(command: List<String>) {
        sessions[sessionId] = this
        try {
            if (cancelled) return
            val process = ProcessBuilder(command).start()
            this.process = process
            Runtime.getRuntime().let { runtime ->
                val stop = Thread { process.destroy() }
                runtime.addShutdownHook(stop)
                process.outputStream.close()
                val errors = Thread { read(process.errorStream, ::onLog) }.apply { start() }
                if (cancelled) process.destroy()
                read(process.inputStream, ::onOutput)
                errors.join()
                code = ReturnCode(process.waitFor())
                runCatching { runtime.removeShutdownHook(stop) }
            }
        } catch (e: java.io.IOException) {
            text.append(e.message)
        } finally {
            sessions -= sessionId
        }
    }

    private fun read(stream: InputStream, onLine: (String) -> Unit) =
        runCatching { stream.bufferedReader().forEachLine(onLine) }

    private fun onLog(line: String) {
        text.appendLine(line)
        val level = when {
            "[error]" in line -> Level.AV_LOG_ERROR
            "[fatal]" in line || "[panic]" in line -> Level.AV_LOG_FATAL
            else -> Level.AV_LOG_WARNING
        }
        logCallback?.apply(Log(level, line))
    }

    private var time = 0.0
    private var size = 0L

    private fun onOutput(line: String) {
        val callback = statisticsCallback ?: return text.appendLine(line).let {}
        val value = line.substringAfter('=').trim()
        when (line.substringBefore('=')) {
            "out_time_us" -> value.toLongOrNull()?.let { time = it / 1000.0 }
            "total_size" -> value.toLongOrNull()?.let { size = it }
            "progress" -> callback.apply(Statistics(time, size))
        }
    }
}

class ReturnCode(private val value: Int) {
    fun isValueSuccess() = value == 0
    override fun toString() = value.toString()
}

class Log(val level: Level, val message: String?)

/** From the most serious one, as FFmpeg numbers them. */
enum class Level { AV_LOG_PANIC, AV_LOG_FATAL, AV_LOG_ERROR, AV_LOG_WARNING, AV_LOG_INFO }

class Statistics(val time: Double, val size: Long)

fun interface LogCallback {
    fun apply(log: Log)
}

fun interface StatisticsCallback {
    fun apply(statistics: Statistics)
}

enum class LogRedirectionStrategy { ALWAYS_PRINT_LOGS }

object FFmpegKitConfig {
    fun setLogRedirectionStrategy(@Suppress("UNUSED_PARAMETER") strategy: LogRedirectionStrategy) = Unit

    fun getSafParameter(context: android.content.Context, uri: android.net.Uri, mode: String): String = uri.path!!

    fun getSafParameterForRead(context: android.content.Context, uri: android.net.Uri): String = uri.path!!

    /** Splits a command line at spaces outside of quotes, like FFmpegKit does. */
    fun parseArguments(command: String): Array<String> {
        val arguments = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var hasQuotes = false
        var index = 0
        while (index < command.length) {
            val char = command[index]
            when {
                char == '\\' && command.getOrNull(index + 1) == '"' -> {
                    current.append('"')
                    index++
                }
                quote != null -> if (char == quote) quote = null else current.append(char)
                char == '"' || char == '\'' -> {
                    quote = char
                    hasQuotes = true
                }
                char == ' ' -> {
                    if (current.isNotEmpty() || hasQuotes) arguments += current.toString()
                    current.clear()
                    hasQuotes = false
                }
                else -> current.append(char)
            }
            index++
        }
        if (current.isNotEmpty() || hasQuotes) arguments += current.toString()
        return arguments.toTypedArray()
    }
}
