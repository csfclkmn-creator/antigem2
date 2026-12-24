package ai.antigem.data.devicelink

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*

internal enum class PeerRole { PAIRED, GUEST }
internal data class PeerScope(val profile: String, val local: String, val peer: String, val revision: String)
internal data class PeerConnection(
    val owner: PeerScope, val generation: String, val transport: String, val resumed: Boolean,
    val until: Long, val role: PeerRole, val outbound: Boolean,
) {
    val peer get() = owner.peer
}

private val opaqueId = Regex("[0-9a-f]{64}")
private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

/** Last authenticated local snapshot. No polling or remote inventory request. Pairing serializes writers. */
internal class PeerChannels {
    private val current = MutableStateFlow<Map<String, PeerConnection>>(emptyMap())
    val active = current.asStateFlow()

    fun replace(reply: JsonObject) {
        val local = reply.text("Local")
        val profile = reply.text("Profile")
        val entries = reply.getValue("Sessions").jsonArray
        if (entries.size > 4 || profile.isBlank() || !opaqueId.matches(local)) throw PairFailure("identity_changed")
        val next = mutableMapOf<String, PeerConnection>()
        for (entry in entries) {
            val row = entry.jsonObject
            val id = row.text("Peer")
            val revision = row.text("Revision")
            val generation = row.text("Generation")
            val transport = row.text("Transport")
            if (id == local || id in next || !listOf(id, revision, generation).all(opaqueId::matches) ||
                transport !in setOf("quic", "tls-tcp")
            ) throw PairFailure("identity_changed")
            val role = when (row.text("Role")) {
                "paired" -> PeerRole.PAIRED
                "guest" -> PeerRole.GUEST
                else -> throw PairFailure("unsupported_capability")
            }
            next[id] = PeerConnection(PeerScope(profile, local, id, revision), generation, transport,
                row.getValue("Resumed").jsonPrimitive.boolean, row.getValue("Until").jsonPrimitive.long,
                role, row.getValue("Outbound").jsonPrimitive.boolean)
        }
        current.value = next
    }

    fun remove(peer: String) { current.value = current.value - peer }
    fun clear() { current.value = emptyMap() }
}

internal enum class Delivery { UNCERTAIN, COMMITTED, REJECTED }
internal data class PendingReceipt(val id: String, val delivery: Delivery)
internal data class ResumePoint(val resource: String, val cursor: Long?, val unresolved: String?)

/**
 * One active subscription per owning resource. Only the last acknowledged revision and one
 * operation ID survive a channel change. A durable producer must reserve its own queue row first.
 */
internal class PeerSubscription(
    private val channels: StateFlow<Map<String, PeerConnection>>,
    private val owner: PeerScope,
    private val resource: String,
) : AutoCloseable {
    init { require(opaqueId.matches(resource)) }
    private var generation: String? = null
    private var cursor: Long? = null
    private var closed = false
    private val last = MutableStateFlow<PendingReceipt?>(null)
    val receipt = last.asStateFlow()

    private fun checkLive(channel: PeerConnection) {
        if (closed || owner != channel.owner || channels.value[owner.peer] != channel ||
            channel.until <= System.currentTimeMillis() / 1000
        ) throw PairFailure("identity_changed")
    }

    @Synchronized fun resume(channel: PeerConnection): ResumePoint {
        checkLive(channel)
        generation = channel.generation
        return ResumePoint(resource, cursor, last.value?.takeIf { it.delivery == Delivery.UNCERTAIN }?.id)
    }

    private fun attached(channel: PeerConnection) {
        checkLive(channel)
        if (generation != channel.generation) throw PairFailure("identity_changed")
    }

    // Run only a short, local state update here. A gap requests one authoritative snapshot.
    @Synchronized fun accept(channel: PeerConnection, revision: Long, snapshot: Boolean, apply: () -> Unit): Boolean {
        attached(channel)
        require(revision >= 0)
        val previous = cursor
        if (previous != null && revision <= previous) return false
        if (!snapshot && (previous == null || revision != previous + 1)) throw PairFailure("snapshot_required")
        apply()
        cursor = revision
        return true
    }

    // Reserve before dispatch. A timeout or disconnect cannot turn this into a fresh send.
    @Synchronized fun reserve(channel: PeerConnection, id: String) {
        attached(channel)
        require(opaqueId.matches(id))
        if (last.value?.delivery == Delivery.UNCERTAIN || last.value?.id == id) throw PairFailure("session_busy")
        last.value = PendingReceipt(id, Delivery.UNCERTAIN)
    }

    @Synchronized fun confirm(channel: PeerConnection, id: String, result: Delivery) {
        attached(channel)
        if (last.value != PendingReceipt(id, Delivery.UNCERTAIN)) throw PairFailure("identity_changed")
        last.value = PendingReceipt(id, result)
    }

    @Synchronized override fun close() {
        generation = null
        cursor = null
        closed = true
    }
}
