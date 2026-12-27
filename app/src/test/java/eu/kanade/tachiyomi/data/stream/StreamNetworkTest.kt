package eu.kanade.tachiyomi.data.stream

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.net.Inet4Address
import java.net.InetAddress

class StreamNetworkTest {

    private fun ip(text: String) = InetAddress.getByName(text) as Inet4Address

    private fun local(text: String, prefixLength: Int) = LocalAddress(ip(text), prefixLength, null)

    @Test
    fun `asks everyone in a home network`() {
        val neighbors = local("192.168.1.7", 24).neighbors()

        neighbors.size shouldBe 253
        neighbors.first() shouldBe "192.168.1.1"
        neighbors.last() shouldBe "192.168.1.254"
        neighbors shouldNotContain "192.168.1.7"
    }

    @Test
    fun `asks the other parts of larger networks too, the own one first`() {
        val neighbors = local("10.0.5.7", 22).neighbors()

        neighbors.size shouldBe 1021
        neighbors.take(254).all { it.startsWith("10.0.5.") } shouldBe true
        neighbors shouldContain "10.0.4.1"
        neighbors shouldContain "10.0.7.254"
        // Not all of the 65534
        local("172.16.200.1", 16).neighbors().size shouldBe 1021
    }

    @Test
    fun `asks nobody where there can't be anyone`() {
        local("192.168.1.7", 32).neighbors().shouldBeEmpty()
        local("192.168.1.1", 30).neighbors() shouldBe listOf("192.168.1.2")
    }

    @Test
    fun `knows what is in the same network`() {
        (ip("192.168.1.200") in local("192.168.1.7", 24)) shouldBe true
        (ip("192.168.2.200") in local("192.168.1.7", 24)) shouldBe false
        (ip("192.168.2.200") in local("192.168.1.7", 16)) shouldBe true
        (ip("8.8.8.8") in local("192.168.1.7", 0)) shouldBe true
    }

    @Test
    fun `only believes proper answers`() {
        StreamBeacon.parsePort("AniZero:8765") shouldBe 8765
        StreamBeacon.parsePort("AniZero:99999").shouldBeNull()
        StreamBeacon.parsePort("AniZero?").shouldBeNull()
        StreamBeacon.parsePort("8765").shouldBeNull()
    }
}
