package ai.antigem.data.devicelink

import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class LinkedAgent(val slot: Int) {
    ANTIGRAVITY(1), CLAUDE(2), CODEX(3), OPENCODE(4), DEEPSEEK(5)
}

internal class DeviceMetadata(val mode: String, val os: String, val version: String)
internal class LinkedProject(val id: String, val name: String)
internal class ProjectSnapshot(val channel: PeerConnection, val root: Int, val revision: Long, val projects: List<LinkedProject>)

private enum class Method(val code: Int) { METADATA(1), AGENT(2), LIST(3), SUBSCRIBE(4), NEXT(5), CLOSE(6) }
private fun malformed(): Nothing = throw PairFailure("invalid_frame")
private fun ByteBuffer.bytes(n: Int): ByteArray {
    if (n !in 0..remaining()) malformed()
    return ByteArray(n).also { get(it) }
}

private fun ByteBuffer.byte(): Int = if (hasRemaining()) get().toInt() and 255 else malformed()
private fun ByteBuffer.label(n: Int): String {
    if (n !in 1..64) malformed()
    val text = try { bytes(n).decodeToString(throwOnInvalidSequence = true) }
    catch (_: java.nio.charset.CharacterCodingException) { malformed() }
    if (text.trim() != text || text.any {
            it.isISOControl() || it.category in setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)
        }) malformed()
    return text
}

private fun ByteBuffer.projects(): List<LinkedProject> {
    val count = byte()
    if (count > 64) malformed()
    val ids = mutableSetOf<String>()
    val rows = List(count) {
        val id = bytes(32).hexText()
        val name = label(byte())
        if (!ids.add(id) || name.startsWith('.') || name.any { it in "/\\:" }) malformed()
        LinkedProject(id, name)
    }
    if (hasRemaining()) malformed()
    return rows
}

/** A single immutable endpoint. Only named reads and the project subscription
 * have codecs. Neither an agent RPC name nor a callback address can be supplied. */
internal class LinkedServices(
    val channel: PeerConnection,
    private val channels: StateFlow<Map<String, PeerConnection>>,
    private val version: String,
    private val send: suspend (ByteArray) -> ByteArray,
) {
    private val random = SecureRandom()
    private val binding = with(channel) {
        listOf(owner.local, peer, owner.revision, generation).joinToString("").hexToByteArray()
    }
    init { require(binding.size == 128 && version.isNotBlank() && version.encodeToByteArray().size <= 64) }

    fun checkLive() {
        if (channels.value[channel.peer] != channel || channel.until <= System.currentTimeMillis() / 1000)
            throw PairFailure("identity_changed")
    }

    suspend fun awaitRetirement() {
        val remaining = (channel.until - System.currentTimeMillis() / 1000).coerceIn(0, 3600)
        withTimeoutOrNull(remaining * 1000) { channels.first { it[channel.peer] != channel } }
    }

    private suspend fun exchange(
        method: Method, slot: Int, handle: ByteArray = ByteArray(32),
        subscription: ByteArray = ByteArray(16), cursor: Long = 0,
    ): ByteBuffer {
        currentCoroutineContext().ensureActive()
        checkLive()
        val id = ByteArray(16).also(random::nextBytes)
        val request = ByteBuffer.allocate(128 + 84).put(binding)
        request.put(9).put(1).put(method.code.toByte()).put(slot.toByte()).put(id)
            .putLong(System.currentTimeMillis() / 1000 + 10).put(handle).put(subscription).putLong(cursor)
        val reply = try { send(request.array()) } finally { request.array().fill(0) }
        currentCoroutineContext().ensureActive()
        checkLive()
        val data = ByteBuffer.wrap(reply)
        when (data.byte()) {
            0 -> if (!data.bytes(16).contentEquals(id)) throw PairFailure("identity_changed")
            1 -> throw PairFailure("unsupported_version")
            3 -> throw PairFailure("identity_changed")
            4 -> throw PairFailure("unsupported_capability")
            7 -> throw PairFailure("permission_denied")
            8 -> throw PairFailure("session_busy")
            9 -> throw PairFailure("transport_unavailable")
            10 -> throw PairFailure("expired")
            else -> malformed()
        }
        return data
    }

    private suspend fun resolve(method: Method, slot: Int): ByteArray {
        val offer = exchange(method, slot)
        val handle = offer.bytes(32)
        if (handle.all { it == 0.toByte() }) malformed()
        if (offer.label(offer.remaining()) != version) throw PairFailure("unsupported_version")
        return handle
    }

    private suspend fun read(method: Method, slot: Int) = exchange(method, slot, resolve(method, slot))

    suspend fun metadata(): DeviceMetadata {
        val row = read(Method.METADATA, 0)
        val data = row.bytes(row.remaining()).decodeToString().split('\u0000')
        if (data.size != 2 || data[0] !in setOf("full", "link-only", "headless") ||
            data[1] !in setOf("android", "darwin", "windows", "linux")) malformed()
        return DeviceMetadata(data[0], data[1], version)
    }

    suspend fun running(agent: LinkedAgent): Boolean {
        val row = read(Method.AGENT, agent.slot)
        if (row.remaining() != 1) malformed()
        return when (row.byte()) { 0 -> false; 1 -> true; else -> malformed() }
    }

    suspend fun projects(root: Int): List<LinkedProject> {
        require(root in 1..16)
        return read(Method.LIST, root).projects()
    }

    /** Initial snapshot, then a pull on each explicit refresh. No polling or detached callback.
     * Advance only after delivery. A reconnect must negotiate a fresh subscription. */
    fun watchProjects(root: Int, refresh: Flow<Unit>): Flow<ProjectSnapshot> = flow {
        require(root in 1..16)
        val handle = resolve(Method.SUBSCRIBE, root)
        val token = ByteArray(16).also(random::nextBytes)
        val subscription = PeerSubscription(channels, channel.owner, handle.hexText())
        try {
            coroutineScope {
                val retirement = launch {
                    awaitRetirement()
                    throw PairFailure("identity_changed")
                }
                try {
                    refresh.onStart { emit(Unit) }.collect {
                        val cursor = subscription.resume(channel).cursor
                        val row = exchange(if (cursor == null) Method.SUBSCRIBE else Method.NEXT,
                            root, handle, token, cursor ?: 0)
                        if (row.remaining() < 8) malformed()
                        val revision = row.long
                        if (cursor == revision && !row.hasRemaining()) return@collect
                        if (revision <= (cursor ?: 0)) malformed()
                        val snapshot = ProjectSnapshot(channel, root, revision, row.projects())
                        checkLive()
                        emit(snapshot)
                        subscription.accept(channel, revision, snapshot = true) {}
                    }
                } finally { retirement.cancel() }
            }
        } finally {
            subscription.close()
            withContext(NonCancellable) {
                try { exchange(Method.CLOSE, root, handle, token) }
                catch (_: IOException) { /* Host revocation and generation loss also remove the subscription. */ }
            }
        }
    }
}
