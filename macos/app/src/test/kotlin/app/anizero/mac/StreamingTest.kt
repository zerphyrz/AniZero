package app.anizero.mac

import android.content.ContextWrapper
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import eu.kanade.tachiyomi.data.stream.StreamAddress
import eu.kanade.tachiyomi.data.stream.StreamAnnouncer
import eu.kanade.tachiyomi.data.stream.StreamBeacon
import eu.kanade.tachiyomi.data.stream.StreamNetwork
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/** The ways to find a phone, with the network of the computer the test runs on. */
class StreamingTest {
    private val network = StreamNetwork(ContextWrapper(null))

    @Test
    fun `this computer has an address and a router`() {
        StreamNetwork.localAddresses().shouldNotBeEmpty()
        assumeTrue(MacDirs.isMac)
        network.gateways().shouldNotBeEmpty()
    }

    @Test
    fun `a device is found by its broadcasts`() = runBlocking<Unit> {
        assumeTrue(StreamNetwork.localAddresses().any { it.broadcast != null })
        val scope = CoroutineScope(Job() + Dispatchers.IO)
        try {
            StreamBeacon(network).share(scope, 8770)
            withTimeout(20.seconds) { StreamBeacon(network).find().first { it.port == 8770 } }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `an open port is told apart from a closed one`() {
        val own = StreamNetwork.localAddresses().first()
        val host = own.address.hostAddress!!
        val port = ServerSocket(0).use { server ->
            network.prober(own, 2000)(StreamAddress(host, server.localPort)) shouldBe StreamNetwork.Reach.OPEN
            server.localPort
        }
        network.reach(StreamAddress(host, port), 2000) shouldBe StreamNetwork.Reach.REFUSED
    }

    @Test
    fun `a device is found with Bonjour`() {
        assumeTrue(MacDirs.isMac)
        val manager = NsdManager()
        val service = NsdServiceInfo().apply {
            serviceName = "AniZero Test phone"
            serviceType = StreamAnnouncer.TYPE
            port = 8771
            setAttribute(StreamAnnouncer.ADDRESSES, "192.168.1.20,10.0.0.5")
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(service: NsdServiceInfo, error: Int) = Unit
            override fun onUnregistrationFailed(service: NsdServiceInfo, error: Int) = Unit
            override fun onServiceRegistered(service: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(service: NsdServiceInfo) = Unit
        }
        val found = CompletableFuture<NsdServiceInfo>()
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.port == 8771) found.complete(service)
            }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
        }
        manager.registerService(service, NsdManager.PROTOCOL_DNS_SD, registration)
        manager.discoverServices(StreamAnnouncer.TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
        try {
            val addresses = found.get(20, TimeUnit.SECONDS).attributes[StreamAnnouncer.ADDRESSES]
            addresses?.let(::String) shouldBe "192.168.1.20,10.0.0.5"
        } finally {
            manager.stopServiceDiscovery(discovery)
            manager.unregisterService(registration)
        }
    }
}
