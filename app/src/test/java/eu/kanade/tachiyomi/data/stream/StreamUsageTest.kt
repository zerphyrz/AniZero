package eu.kanade.tachiyomi.data.stream

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes

class StreamUsageTest {

    private var time = 1_000L
    private val changes = mutableListOf<Boolean>()
    private val usage = StreamUsage(5.minutes, { time }, changes::add)

    private fun wait(minutes: Int) {
        time += minutes * 60_000L
    }

    @Test
    fun `sleeps when nothing was used for a while`() {
        usage.touch()
        wait(4)
        usage.check(canSleep = true)
        usage.isAwake shouldBe true

        wait(1)
        usage.check(canSleep = true)
        usage.isAwake shouldBe false
        changes shouldBe listOf(true, false)
    }

    @Test
    fun `stays awake while something is sent`() {
        usage.touch()
        repeat(60) {
            wait(1)
            usage.touch()
            usage.check(canSleep = true)
        }
        changes shouldBe listOf(true)
    }

    @Test
    fun `wakes up right away when it's used again`() {
        usage.touch()
        wait(10)
        usage.check(canSleep = true)

        usage.touch()
        usage.isAwake shouldBe true
        usage.check(canSleep = true)
        changes shouldBe listOf(true, false, true)
    }

    @Test
    fun `stays awake when it must not sleep`() {
        usage.touch()
        wait(600)
        usage.check(canSleep = false)
        usage.isAwake shouldBe true

        // Turned on while it's asleep already
        usage.check(canSleep = true)
        usage.check(canSleep = false)
        changes shouldBe listOf(true, false, true)
    }

    @Test
    fun `stays awake when it's used while it falls asleep`() {
        lateinit var racing: StreamUsage
        val states = mutableListOf<Boolean>()
        racing = StreamUsage(5.minutes, { time }) { isAwake ->
            states += isAwake
            // Something is asked for before the locks are released
            if (!isAwake) racing.touch()
        }
        racing.touch()
        wait(5)
        racing.check(canSleep = true)
        racing.isAwake shouldBe true
        states shouldBe listOf(true, false, true)
    }
}
