package ai.antigem.data.devicelink

import java.net.InetAddress
import java.security.KeyPairGenerator
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class NearbyTest {
    @Test fun manualAndQrUseOnlyTheReceiversScope() = runBlocking {
        val direct = LinkRoute.manual("[fe80::1%sender]", 4444).single()
        val qr = direct.code()
        assertFalse(qr.text.contains("sender"))
        val scanned = LinkRoute.scan(qr.text, "receiver")
        assertTrue(scanned.address.endsWith("%receiver]:4444"))
        assertThrows(PairFailure::class.java) { LinkRoute.scan(qr.text) }
        assertThrows(PairFailure::class.java) { LinkRoute.scan(qr.text.replace(qr.until.toString(), "1"), "en0") }
        assertEquals("192.168.0.2:1234", LinkRoute.scan(LinkRoute.literal("192.168.0.2", 1234).code().text).address)
        for (ip in listOf("localhost", "127.0.0.1", "::1", "::", "0.0.0.0", "ff02::1", "1.2.3", "example.com")) {
            assertThrows(PairFailure::class.java) { LinkRoute.literal(ip, 4444) }
        }
        Unit
    }

    @Test fun staleAnswersAndDuplicateLabels() {
        var rows = emptyList<NearbyLink>()
        val window = NearbyWindow(LinkRoute.literal("10.0.0.1", 321), "en0") { rows = it }
        val first = window.found("test")!!
        window.lost("test")
        val second = window.found("test")!!
        val ips = listOf("10.0.0.2", "10.0.0.3", "10.0.0.2").map(InetAddress::getByName)
        window.resolved("test", first, 4000, ips)
        assertTrue(rows.isEmpty())
        window.resolved("test", second, 4000, ips)
        assertEquals(2, rows.size)
        val stale = rows.first().route
        window.resolved("test", second, 4001, ips.take(1))
        assertEquals("10.0.0.2:4001", rows.single().route.address)
        assertThrows(PairFailure::class.java) { stale.check() }
        window.lost("test")
        assertTrue(rows.isEmpty())
        repeat(32) { assertNotNull(window.found("test-$it")) }
        assertNull(window.found("extra"))
        window.close()
        assertNull(window.found("test"))
    }

    @Test fun cancellationUnregistersDiscovery() = runBlocking {
        val stopped = CompletableDeferred<Unit>()
        val listener = LinkListener("192.168.1.5:4444", false)
        val first = listener.nearby("wlan0") { _, _ -> AutoCloseable { stopped.complete(Unit) } }.first()
        assertTrue(first.isEmpty())
        withTimeout(2000) { stopped.await() }
    }

    @Test fun retriesAreBoundedAndNeverMaskAuthentication() = runTest {
        for (reason in listOf("identity_changed", "expired", "unsupported_version", "network_permission",
            "connection_refused", "transport_unavailable", "address_changed", "offline", "udp_unreachable")) {
            var tries = 0
            val failure = runCatching { reconnect<Unit> { tries++; throw PairFailure(reason) } }.exceptionOrNull()
            assertEquals(reason, (failure as PairFailure).reason)
            assertEquals(if (reason in listOf("offline", "udp_unreachable")) 4 else 1, tries)
        }
    }

    @Test fun reconcileOnceAndCancelPendingRetryOnPause() = runBlocking {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val peer = PeerPin("b".repeat(64), "Label", "active", 0, "c".repeat(64))
        val probes = AtomicInteger()
        val dials = AtomicInteger()
        val retrying = CompletableDeferred<Unit>()
        val pairing = Pairing("Local", IdentityVault { keys }) { bytes ->
            val input = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
            buildJsonObject {
                put("Local", keys.identity())
                when (input.getValue("Action").jsonPrimitive.content) {
                    "prepare" -> put("Sign", "AntiGem-Link-TLS-v1.${System.currentTimeMillis()/1000+300}.${"d".repeat(64)}")
                    "listen" -> put("Address", "10.0.0.1:1111")
                    "probe" -> {
                        assertEquals(peer.revision, input.getValue("Revision").jsonPrimitive.content)
                        if (probes.incrementAndGet() > 3) put("Error", "offline") else {
                            put("Remote", peer.id)
                            val generation = (if (probes.get() < 3) "1" else "2").repeat(64)
                            put("Generation", generation)
                            put("Profile", "profile")
                            putJsonArray("Sessions") {
                                addJsonObject {
                                    put("Generation", generation)
                                    put("Peer", peer.id)
                                    put("Revision", peer.revision)
                                    put("Transport", "quic")
                                    put("Role", "paired")
                                    put("Outbound", true)
                                    put("Resumed", false)
                                    put("Until", Long.MAX_VALUE)
                                }
                            }
                        }
                    }
                    "connect" -> {
                        dials.incrementAndGet()
                        retrying.complete(Unit)
                        put("Error", "udp_unreachable")
                    }
                }
            }.toString().encodeToByteArray()
        }
        pairing.open()
        pairing.listen()
        val events = kotlinx.coroutines.channels.Channel<LinkRoute?>()
        val seen = mutableListOf<String>()
        val watch = launch { pairing.follow(peer, events.receiveAsFlow()) { seen.add(it.generation) } }
        withTimeout(5_000) {
            repeat(4) { n ->
                events.send(LinkRoute.literal("10.0.0.2", 1111))
                while (probes.get() <= n) yield()
                if (n == 0 || n == 2) while (seen.size < (n / 2 + 1)) yield()
            }
            retrying.await()
            pairing.edit(peer, PeerEdit.PAUSE)
            watch.join()
        }
        assertEquals(listOf("1".repeat(64), "2".repeat(64)), seen)
        assertEquals(1, dials.get())
        assertTrue(watch.isCancelled)
        pairing.close()
    }
}
