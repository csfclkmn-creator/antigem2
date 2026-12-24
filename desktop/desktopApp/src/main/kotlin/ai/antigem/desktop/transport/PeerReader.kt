package ai.antigem.desktop.transport

import ai.antigem.data.devicelink.*
import ai.antigem.desktop.profile.*
import java.io.*
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.Pipe
import java.nio.channels.SocketChannel
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Explicit action of the existing DL02 owner, never called by the attaching window. */
internal suspend fun <T> Pairing.withDesktopReader(
    channel: PeerConnection, profiles: DesktopProfiles, use: suspend (ProfileId) -> T,
): Access<T> {
    val profile = ProfileId(channel.owner.profile)
    val key = withContext(Dispatchers.IO) { ByteArray(32).also(SecureRandom()::nextBytes) }
    return try {
        withContext(NonCancellable) { lendDesktop(channel, key) }
        try {
            val saved = profiles.putPeerReader(profile, key)
            key.fill(0)
            if (saved is Access.Problem) return saved
            currentCoroutineContext().ensureActive()
            Access.Ready(use(profile))
        } finally {
            withContext(NonCancellable) {
                // The native credential service may block. Revoke the reader first.
                try { withdrawDesktop() } finally { profiles.removePeerReader(profile) }
            }
        }
    } finally { key.fill(0) }
}

/** Only the local owner can supply this socket and its scoped vault key.
 * A separate reader observes EOF even when no commands are being sent. */
internal suspend fun <T> withBorrowedPeer(
    roots: DesktopRoots, profiles: DesktopProfiles, profile: ProfileId, version: String,
    use: suspend (LinkedServices) -> T,
): Access<T> = profiles.withPeerReader(profile) { key ->
    val id = java.security.MessageDigest.getInstance("SHA-256").digest(key).copyOf(8).hexText()
    val path = roots.data.resolve("device-link").resolve("r-$id")
    val binding = LinkBinding(UUID.fromString(profile.value), ByteArray(32).also(SecureRandom()::nextBytes), 1)
    SocketChannel.open(StandardProtocolFamily.UNIX).use { socket ->
        withTimeout(5000) {
            runInterruptible { socket.connect(UnixDomainSocketAddress.of(path)) }
        }
        val pipe = Pipe.open()
        val peers = PeerChannels()
        coroutineScope {
            val reader = launch {
                try {
                    runInterruptible {
                        val piece = ByteBuffer.allocate(8192)
                        while (socket.read(piece) >= 0) {
                            piece.flip()
                            while (piece.hasRemaining()) pipe.sink().write(piece)
                            piece.clear()
                        }
                    }
                } catch (_: IOException) {
                    // Closing either side wakes the pending request.
                } finally {
                    peers.clear()
                    pipe.sink().close()
                }
            }
            try {
                val wire = LinkWire(binding, DataInputStream(Channels.newInputStream(pipe.source())),
                    DataOutputStream(Channels.newOutputStream(socket)), key)
                key.fill(0)
                val serial = Mutex()
                suspend fun exchange(command: LinkCommand, bytes: ByteArray) = serial.withLock {
                    withTimeout(5000) {
                        runInterruptible(Dispatchers.IO) { wire.request(command, bytes, bytes.size).second }
                    }
                }
                withTimeout(5000) { runInterruptible { wire.authenticateSession() } }
                val reply = exchange(LinkCommand.ENROLL, """{"Action":"sessions"}""".encodeToByteArray())
                peers.replace(Json.parseToJsonElement(reply.decodeToString()).jsonObject)
                val channel = peers.active.value.values.single()
                if (channel.owner.profile != profile.value || channel.role != PeerRole.PAIRED || reader.isCompleted)
                    throw PairFailure("identity_changed")
                use(LinkedServices(channel, peers.active, version) { exchange(LinkCommand.SERVICE, it) })
            } finally {
                peers.clear()
                socket.close()
                pipe.source().close()
                pipe.sink().close()
                reader.cancel()
            }
        }
    }
}
