package eu.kanade.tachiyomi.data.stream

import kotlin.time.Duration

/**
 * Decides whether the device has to stay awake to share. It's told about everything that is sent, not only
 * about new requests: a whole episode can be a single one, and a paused one stays open for hours.
 */
class StreamUsage(
    private val sleepAfter: Duration,
    private val now: () -> Long,
    private val onChange: (isAwake: Boolean) -> Unit,
) {

    @Volatile
    private var lastUsed = now()

    @Volatile
    var isAwake = false
        private set

    /** Something was asked for or sent. */
    fun touch() {
        lastUsed = now()
        if (!isAwake) change(true)
    }

    /** Has to be called now and then, nothing else lets it sleep. */
    fun check(canSleep: Boolean) {
        change(!canSleep || !isIdle())
        // It may have been used in between, which only looks at whether it's awake
        if (!isAwake && !isIdle()) change(true)
    }

    private fun isIdle() = now() - lastUsed >= sleepAfter.inWholeMilliseconds

    @Synchronized
    private fun change(awake: Boolean) {
        if (isAwake == awake) return
        isAwake = awake
        onChange(awake)
    }
}
