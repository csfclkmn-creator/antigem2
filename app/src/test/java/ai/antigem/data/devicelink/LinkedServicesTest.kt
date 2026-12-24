package ai.antigem.data.devicelink

import ai.antigem.i18n.ProtectedTexts
import java.nio.ByteBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class LinkedServicesTest {
    private val owner = PeerScope("profile", "a".repeat(64), "b".repeat(64), "c".repeat(64))
    private val channel = PeerConnection(owner, "d".repeat(64), "quic", false, Long.MAX_VALUE, PeerRole.PAIRED, true)
    private val channels = MutableStateFlow(mapOf(channel.peer to channel))
    private val handle = ByteArray(32) { it.toByte() }
    private val offer = handle + "v1".encodeToByteArray()
    private val row = byteArrayOf(1) + handle + byteArrayOf(3) + "one".encodeToByteArray()
    private fun response(input: ByteArray, data: ByteArray) = byteArrayOf(0) + input.copyOfRange(132, 148) + data
    private fun resolve(input: ByteArray) = input.copyOfRange(156, 188).all { it.toInt() == 0 }

    @Test fun binaryResponsesAndRefusals() = runBlocking {
        var result = row
        val service = LinkedServices(channel, channels, "v1") {
            assertEquals(212, it.size)
            assertEquals(owner.peer, it.copyOfRange(32, 64).hexText())
            assertEquals(channel.generation, it.copyOfRange(96, 128).hexText())
            if (resolve(it)) response(it, offer) else response(it, result)
        }
        assertEquals(handle.hexText(), service.projects(1).single().id)
        for (bad in listOf(row + 0.toByte(), row.copyOf(10), byteArrayOf(65), row.copyOf(34) + "../".encodeToByteArray())) {
            result = bad
            assertEquals("invalid_frame", (runCatching { service.projects(1) }.exceptionOrNull() as PairFailure).reason)
        }
        result = byteArrayOf(1)
        assertTrue(service.running(LinkedAgent.CODEX))
        result = "headless\u0000linux".encodeToByteArray()
        assertEquals("headless", service.metadata().mode)
    }

    @Test fun neverRedirectAnInflightResponse() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val service = LinkedServices(channel, channels, "v1") {
            if (resolve(it)) response(it, offer) else {
                waiting.complete(Unit)
                release.await()
                response(it, row)
            }
        }
        val old = async { runCatching { service.projects(1) }.exceptionOrNull() }
        waiting.await()
        channels.value = mapOf(channel.peer to channel.copy(generation = "e".repeat(64)))
        release.complete(Unit)
        assertEquals("identity_changed", (old.await() as PairFailure).reason)
    }

    @Test fun cancellationUnsubscribesAndRefreshUsesAppliedCursor() = runBlocking {
        val seen = mutableListOf<Int>()
        var token = byteArrayOf()
        val service = LinkedServices(channel, channels, "v1") {
            val method = it[130].toInt()
            seen.add(method)
            val id = it.copyOfRange(188, 204)
            val cursor = ByteBuffer.wrap(it, 204, 8).long
            val data = when {
                resolve(it) -> offer
                method == 4 -> {
                    token = id
                    ByteBuffer.allocate(8).putLong(1).array() + row
                }
                method == 5 -> {
                    assertArrayEquals(token, id)
                    assertEquals(1L, cursor)
                    ByteBuffer.allocate(8).putLong(4).array() + byteArrayOf(0)
                }
                else -> { assertArrayEquals(token, id); byteArrayOf() }
            }
            response(it, data)
        }
        val events = service.watchProjects(1, flowOf(Unit, Unit)).take(2).toList()
        assertEquals(listOf(1L, 4L), events.map { it.revision })
        assertTrue(events.last().projects.isEmpty())
        assertEquals(listOf(4, 4, 5, 6), seen)
    }

    @Test fun retirementEndsAnIdleWatchWithoutContactingAnotherChannel() = runBlocking {
        val ready = CompletableDeferred<Unit>()
        val calls = mutableListOf<Int>()
        val service = LinkedServices(channel, channels, "v1") {
            calls += it[130].toInt()
            response(it, if (resolve(it)) offer else ByteBuffer.allocate(8).putLong(1).array() + row)
        }
        val work = async {
            runCatching {
                service.watchProjects(1, flow { awaitCancellation() }).collect { ready.complete(Unit) }
            }.exceptionOrNull()
        }
        withTimeout(3000) { ready.await() }
        channels.value = emptyMap()
        assertEquals("identity_changed", (withTimeout(3000) { work.await() } as PairFailure).reason)
        assertEquals(listOf(4, 4), calls)
    }

    @Test fun failureIsTerminalBeforeDispatch() = runBlocking {
        for ((result, reason) in listOf(1 to "unsupported_version", 4 to "unsupported_capability", 7 to "permission_denied",
            8 to "session_busy", 10 to "expired", 0 to "unsupported_version")) {
            var calls = 0
            val service = LinkedServices(channel, channels, "other") {
                calls++
                if (result == 0) response(it, offer) else byteArrayOf(result.toByte())
            }
            assertEquals(reason, (runCatching { service.projects(1) }.exceptionOrNull() as PairFailure).reason)
            assertEquals(1, calls)
        }
    }

    @Test fun reviewIsTemporaryAndScoped() {
        val watch = HostGrant("id", "peer", "device", "peer", "project.watch", "root", 0, "")
        assertEquals(listOf(AccessChoice.DENY, AccessChoice.SESSION, AccessChoice.TIMED), HostReview(watch, "", 0).choices)
        for (key in listOf("metadataReason", "agentReason", "projectReason", "watchReason"))
            assertTrue("deviceLink.$key" in ProtectedTexts.KEYS)
    }
}
