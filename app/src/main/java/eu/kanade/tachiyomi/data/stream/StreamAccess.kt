package eu.kanade.tachiyomi.data.stream

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Who may watch. Devices send the PIN once and get a token for it, which they keep until the PIN is
 * changed.
 */
class StreamAccess(
    private val store: Store,
    private val now: () -> Long = System::currentTimeMillis,
) {

    interface Store {
        var pin: String
        var tokens: Set<String>
    }

    private var failures = 0
    private var lockedUntil = 0L

    sealed interface Result {
        data class Paired(val token: String) : Result
        data object WrongPin : Result

        /** There are only 10000 PINs, so they can't be tried one after another. */
        data class Locked(val seconds: Long) : Result
    }

    @Synchronized
    fun pin(): String = store.pin.ifEmpty { newPin() }

    /** Everyone has to enter the new one. */
    @Synchronized
    fun newPin(): String {
        val pin = "%04d".format(random.nextInt(10_000))
        store.tokens = emptySet()
        store.pin = pin
        failures = 0
        lockedUntil = 0
        return pin
    }

    @Synchronized
    fun pair(pin: String): Result {
        val remaining = lockedUntil - now()
        if (remaining > 0) return Result.Locked(remaining / 1000 + 1)
        if (!isSame(pin.trim(), pin())) {
            failures++
            if (failures % MAX_FAILURES == 0) {
                lockedUntil = now() + LOCK_TIME * (failures / MAX_FAILURES)
            }
            return Result.WrongPin
        }
        failures = 0
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        store.tokens += token
        return Result.Paired(token)
    }

    @Synchronized
    fun isAllowed(token: String?): Boolean = token != null && store.tokens.any { isSame(it, token) }

    private fun isSame(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private companion object {
        const val MAX_FAILURES = 5
        const val LOCK_TIME = 30_000L
        val random = SecureRandom()
    }
}
