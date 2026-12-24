package ai.antigem.data.devicelink

import java.io.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LinkWireTest {
    private val secret = ByteArray(32) { it.toByte() }
    private val binding = LinkBinding(
        UUID.fromString("02020202-0202-0202-0202-020202020202"), ByteArray(32) { (it + 32).toByte() }, 7
    )
    private val fixture = javaClass.getResourceAsStream("/devicelink/link-v1.hex")!!.bufferedReader().useLines { lines ->
        lines.map { line -> line.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.toList()
    }

    @Test fun sharedV1() {
        val out = ByteArrayOutputStream()
        val wire = LinkWire(binding, DataInputStream((fixture[0] + fixture[2]).inputStream()), DataOutputStream(out), secret)
        assertTrue(wire.hello(secret).ready)
        assertFalse(wire.request(LinkCommand.STATUS).first.peerReady)
        assertArrayEquals(secret + binding.scope + ByteBuffer.allocate(8).putLong(7).array() + fixture[1], out.toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            wire.request(LinkCommand.CHUNK, ByteArray(LINK_CHUNK + 1), LINK_CHUNK + 1)
        }
    }

    @Test fun rejectsBadTagOversizeTruncationAndReplay() {
        for (frame in listOf(fixture[0].clone().apply { this[19]++ }, byteArrayOf(-1,-1,-1,-1), fixture[0].take(24).toByteArray(), fixture[0])) {
            val wire = LinkWire(binding, DataInputStream((fixture[0] + frame).inputStream()), DataOutputStream(ByteArrayOutputStream()), secret)
            wire.hello(secret)
            assertThrows(IOException::class.java) { wire.request(LinkCommand.STATUS) }
        }
    }

    // In-memory process with independent framing and MAC. No installed bridge or application launch.
    private inner class Child : Process() {
        private val exit = CountDownLatch(1)
        private val responses = PipedOutputStream()
        private val input = PipedInputStream(responses, 4096)
        private val digest = MessageDigest.getInstance("SHA-256")
        private val generation = UUID.randomUUID()
        var registrations = 0
        var cancellations = 0
        var chunks = 0
        private var flags = 1
        private lateinit var key: ByteArray
        private fun sign(frame: ByteArray, direction: Byte) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            update(direction)
            doFinal(frame)
        }
        private val requests = object : ByteArrayOutputStream() {
            override fun close() = destroy()
            override fun flush() {
                val frame = toByteArray()
                reset()
                var result = byteArrayOf()
                val header = if (frame.size == 72) {
                    key = frame.copyOf(32)
                    fixture[0].copyOfRange(4, 87).apply {
                        ByteBuffer.wrap(this, 11, 16).putLong(generation.mostSignificantBits).putLong(generation.leastSignificantBits)
                    }
                } else {
                    val size = ByteBuffer.wrap(frame).int
                    assertEquals(size + 36, frame.size)
                    assertArrayEquals(sign(frame.copyOf(size + 4), 0), frame.copyOfRange(size + 4, frame.size))
                    frame.copyOfRange(4, 87).also {
                        if (it[1].toInt() == 2) when (it[2].toInt()) {
                            1 -> { registrations++; flags = 17 }
                            2 -> { digest.reset(); flags = 49 }
                            3 -> { chunks++; digest.update(frame, 87, size - 83) }
                            4 -> { result = digest.digest(); flags = 17 }
                            5 -> { cancellations++; flags = 17 }
                        }
                    }
                }
                val reply = ByteBuffer.allocate(89 + result.size).putInt(85 + result.size).put(header)
                    .put(0).put(flags.toByte()).put(result).array()
                responses.write(reply + sign(reply, 1))
            }
        }
        override fun getOutputStream(): OutputStream = requests
        override fun getInputStream(): InputStream = input
        override fun getErrorStream(): InputStream = ByteArrayInputStream(byteArrayOf())
        override fun waitFor(): Int { exit.await(); return 0 }
        override fun exitValue(): Int = if (exit.count == 0L) 0 else throw IllegalThreadStateException()
        override fun destroy() { exit.countDown(); responses.close() }
    }

    @Test fun exclusiveLazyOwnerFreshGenerationAndBoundedContent() = runBlocking {
        var live = false
        var launches = 0
        suspend fun bind(block: suspend LinkSession.() -> Unit) = LinkOwner.bind(binding, { live }, {
            launches++
            Child()
        }, block)
        assertEquals(LinkFault.STALE, (runCatching { bind {} }.exceptionOrNull() as LinkFailure).fault)
        assertEquals(0, launches)
        live = true
        var old: LinkSession? = null
        val ids = mutableSetOf<UUID>()
        repeat(2) {
            val child = Child()
            LinkOwner.bind(binding, { live }, { child }) {
                old = this
                assertTrue(ids.add(state.value!!.generation))
                assertEquals(1, child.registrations)
                assertEquals(LinkFault.BUSY, (runCatching { bind {} }.exceptionOrNull() as LinkFailure).fault)
                assertEquals(0, launches)
                val bytes = ByteArray(LINK_CHUNK * 3 + 1) { it.toByte() }
                assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(bytes), digest(bytes.inputStream()))
                assertEquals(4, child.chunks)
                assertFalse(state.value!!.providerConsent)
            }
            assertNull(old!!.state.value)
            assertEquals(LinkFault.STALE, (runCatching { old.refresh() }.exceptionOrNull() as LinkFailure).fault)
        }
    }

    @Test fun canceledProviderReleasesConsentAndOwnerLossCancelsUi() = runBlocking {
        val child = Child()
        val released = CompletableDeferred<Unit>()
        val error = runCatching {
            withTimeout(5_000) {
                LinkOwner.bind(binding, { true }, { child }) {
                    coroutineScope {
                        val reading = CompletableDeferred<Unit>()
                        val work = launch {
                            digest(object : InputStream() {
                                override fun read(): Int = error("per byte")
                                override fun read(b: ByteArray, off: Int, len: Int): Int {
                                    reading.complete(Unit)
                                    Thread.sleep(30_000)
                                    return -1
                                }
                                override fun close() { released.complete(Unit) }
                            })
                        }
                        reading.await()
                        work.cancelAndJoin()
                        assertTrue(released.isCompleted)
                        assertEquals(1, child.cancellations)
                        assertFalse(state.value!!.providerConsent)
                        child.destroy()
                        awaitCancellation()
                    }
                }
            }
        }.exceptionOrNull()
        assertTrue(error.toString(), error is LinkFailure)
    }

    @Test fun uiCancellationRevokesSensitiveWorkOnly() = runBlocking {
        val agent = launch { awaitCancellation() }
        val started = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        val window = launch {
            LinkOwner.bind(binding, { true }, { Child() }) {
                launch {
                    try {
                        started.complete(Unit)
                        awaitCancellation()
                    } finally {
                        released.complete(Unit)
                    }
                }
                awaitCancellation()
            }
        }
        try {
            withTimeout(5_000) {
                started.await()
                window.cancelAndJoin()
                assertTrue(released.isCompleted)
                assertTrue(agent.isActive)
            }
        } finally {
            agent.cancel()
            window.cancel()
        }
    }
}
