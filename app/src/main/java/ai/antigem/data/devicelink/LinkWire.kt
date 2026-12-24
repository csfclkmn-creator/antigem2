package ai.antigem.data.devicelink

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal enum class LinkFault(val retryable: Boolean = false) {
    INCOMPATIBLE, WRONG_OWNER, STALE, UNSUPPORTED, INVALID, BIND_FAILED(true), DENIED,
    AUTHENTICATION, BUSY(true), UNAVAILABLE(true), TIMEOUT
}

internal class LinkFailure(val fault: LinkFault) : IOException(fault.name)

internal class LinkBinding(val profile: UUID, owner: ByteArray, val epoch: Long) {
    val scope = owner.copyOf()
    init {
        require(scope.size == 32 && epoch > 0 && profile != UUID(0, 0))
    }
}

internal enum class LinkCommand(val capability: Int, val operation: Int) {
    HELLO(1, 0), STATUS(1, 1), ENABLE(1, 2), DISABLE(1, 3), PROMOTE(1, 4),
    FOREGROUND(1, 6), BACKGROUND(1, 7),
    REGISTER(2, 1), BEGIN(2, 2), CHUNK(2, 3), FINISH(2, 4), CANCEL(2, 5), ENROLL(3, 1), SERVICE(4, 1)
}

internal data class LinkState(
    val generation: UUID,
    val ready: Boolean,
    val bound: Boolean,
    val peerReady: Boolean,
    val full: Boolean,
    val providerAvailable: Boolean,
    val providerConsent: Boolean,
)

internal const val LINK_CHUNK = 32 * 1024
private const val HEADER = 83
private const val EVENT = HEADER + 2

/** Single writer and one in-flight command. The launch secret never enters a String. */
internal class LinkWire(
    private val binding: LinkBinding,
    private val input: DataInputStream,
    private val output: DataOutputStream,
    secret: ByteArray,
) {
    private val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
    private var generation: UUID? = null
    private var sequence = 0L

    private fun ByteBuffer.uuid(id: UUID) = putLong(id.mostSignificantBits).putLong(id.leastSignificantBits)

    private fun header(command: LinkCommand, id: UUID): ByteArray = ByteBuffer.allocate(HEADER)
        .put(1).put(command.capability.toByte()).put(command.operation.toByte()).putLong(sequence)
        .uuid(id).put(binding.scope).putLong(binding.epoch).uuid(binding.profile).array()

    private fun authenticate(direction: Byte, size: Int) {
        mac.update(direction)
        mac.update(ByteBuffer.allocate(4).putInt(size).array())
    }

    fun hello(secret: ByteArray): LinkState {
        check(generation == null)
        output.write(secret)
        return authenticateSession()
    }

    // A borrowed reader already shares its temporary key via the native vault.
    // Never transmit that key on a named socket.
    fun authenticateSession(): LinkState {
        check(generation == null)
        output.write(binding.scope)
        output.writeLong(binding.epoch)
        output.flush()
        return event(LinkCommand.HELLO).first
    }

    fun request(command: LinkCommand, bytes: ByteArray? = null, count: Int = 0): Pair<LinkState, ByteArray> {
        require(command != LinkCommand.HELLO)
        if (command == LinkCommand.ENROLL) require(bytes != null && count == bytes.size && count in 1..4096)
        else if (command == LinkCommand.SERVICE) require(bytes != null && count == bytes.size && count == 212)
        else if (command == LinkCommand.CHUNK) require(bytes != null && count in 1..minOf(bytes.size, LINK_CHUNK))
        else require(bytes == null && count == 0)
        sequence++
        val header = header(command, checkNotNull(generation))
        authenticate(0, HEADER + count)
        mac.update(header)
        output.writeInt(HEADER + count)
        output.write(header)
        if (bytes != null) {
            mac.update(bytes, 0, count)
            output.write(bytes, 0, count)
        }
        output.write(mac.doFinal())
        output.flush()
        return event(command)
    }

    private fun event(command: LinkCommand): Pair<LinkState, ByteArray> {
        val size = input.readInt()
        val variable = command == LinkCommand.ENROLL || command == LinkCommand.SERVICE
        if (size !in EVENT..(EVENT + if (variable) 16384 else 32)) throw LinkFailure(LinkFault.INVALID)
        val body = ByteArray(size).also(input::readFully)
        val signature = ByteArray(32).also(input::readFully)
        authenticate(1, size)
        if (!MessageDigest.isEqual(signature, mac.doFinal(body))) throw LinkFailure(LinkFault.AUTHENTICATION)
        if (body[0].toInt() != 1) throw LinkFailure(LinkFault.INCOMPATIBLE)
        val id = ByteBuffer.wrap(body, 11, 16).run { UUID(long, long) }
        if (id == UUID(0, 0) || !header(command, generation ?: id).contentEquals(body.copyOf(HEADER))) {
            throw LinkFailure(LinkFault.STALE)
        }
        val code = body[HEADER].toInt()
        if (code != 0) throw LinkFailure(when (code) {
            1 -> LinkFault.INCOMPATIBLE
            2 -> LinkFault.WRONG_OWNER
            3 -> LinkFault.STALE
            4 -> LinkFault.UNSUPPORTED
            6 -> LinkFault.BIND_FAILED
            7 -> LinkFault.DENIED
            else -> LinkFault.INVALID
        })
        val flags = body[HEADER + 1].toInt() and 255
        if (flags > 63 || !variable && size != (if (command == LinkCommand.FINISH) EVENT + 32 else EVENT)) {
            throw LinkFailure(LinkFault.INVALID)
        }
        generation = id
        fun bit(n: Int) = flags and (1 shl n) != 0
        return LinkState(id, bit(0), bit(1), bit(2), bit(3), bit(4), bit(5)) to body.copyOfRange(EVENT, size)
    }
}
