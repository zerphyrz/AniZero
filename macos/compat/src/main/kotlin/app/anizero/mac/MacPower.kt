package app.anizero.mac

import java.util.concurrent.TimeUnit

/** Keeps the Mac awake while something needs it, and tells if it is in Low Power Mode. */
object MacPower {
    private val holders = mutableSetOf<Any>()
    private val screenHolders = mutableSetOf<Any>()
    private var caffeinate: Process? = null
    private var options = ""

    /** Whether something is being done that should not end with the window. */
    val isBusy: Boolean @Synchronized get() = holders.isNotEmpty()

    /** The Mac does not fall asleep until [release] is called. */
    @Synchronized
    fun hold(holder: Any) {
        holders += holder
        update()
    }

    @Synchronized
    fun release(holder: Any) {
        holders -= holder
        update()
    }

    /** Neither does its screen. */
    @Synchronized
    fun keepScreenOn(holder: Any, on: Boolean) {
        if (on) screenHolders += holder else screenHolders -= holder
        update()
    }

    private fun update() {
        val needed = when {
            screenHolders.isNotEmpty() -> "-di"
            holders.isNotEmpty() -> "-i"
            else -> ""
        }
        if (!MacDirs.isMac || (needed == options && caffeinate?.isAlive == true)) return
        options = needed
        caffeinate?.destroy()
        caffeinate = null
        if (needed.isEmpty()) return
        // -w: ends with the app, even if the app is killed
        caffeinate = runCatching {
            ProcessBuilder("/usr/bin/caffeinate", needed, "-w", ProcessHandle.current().pid().toString()).start()
        }.getOrNull()
    }

    @Volatile
    private var checkedAt = 0L

    @Volatile
    private var lowPower = false

    val isLowPowerMode: Boolean
        get() {
            if (!MacDirs.isMac) return false
            val now = System.nanoTime()
            if (checkedAt == 0L || now - checkedAt > TimeUnit.MINUTES.toNanos(1)) {
                checkedAt = now
                lowPower = runCatching {
                    ProcessBuilder("/usr/bin/pmset", "-g").start().inputStream.bufferedReader().readLines()
                        .any { it.trim().startsWith("lowpowermode") && it.trim().endsWith("1") }
                }.getOrDefault(false)
            }
            return lowPower
        }
}
