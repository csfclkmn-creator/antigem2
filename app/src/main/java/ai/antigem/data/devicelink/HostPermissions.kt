package ai.antigem.data.devicelink

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal enum class AccessChoice { DENY, ONCE, SESSION, TIMED, PERSISTENT }

internal class ServiceOption(val method: Int, val slot: Int, val operation: String, val resource: String, val label: String)

internal class HostGrant(
    val id: String, val peer: String, val actor: String, val actorId: String, val operation: String,
    val resource: String, val until: Long, val choice: String,
) {
    val service get() = actor == "device" && actorId == "peer" &&
        operation in setOf("device.metadata", "agent.status", "project.list", "project.watch")
    val diagnostics get() = operation == "link.status" && resource == "connection" &&
        actor == "device" && actorId == "peer"
}

internal class HostReview(val request: HostGrant, val reason: String, val guest: Long) {
    val choices get() = buildList {
        add(AccessChoice.DENY)
        if (request.operation != "project.watch") add(AccessChoice.ONCE)
        if (request.diagnostics || request.service) {
            add(AccessChoice.SESSION)
            add(AccessChoice.TIMED)
            if (request.diagnostics && guest == 0L) add(AccessChoice.PERSISTENT)
        }
    }
}

internal class PermissionEvent(val at: Long, val operation: String, val outcome: String)
internal class PermissionSnapshot(
    val local: String, val profile: String, val grants: List<HostGrant>,
    val events: List<PermissionEvent>, val review: HostReview?,
    val services: List<ServiceOption> = emptyList(),
)
internal class LinkDetails(val ageSeconds: Long, val resumed: Boolean)

private fun JsonObject.string(name: String) = getValue(name).jsonPrimitive.content
private fun JsonObject.seconds(name: String) = get(name)?.jsonPrimitive?.long ?: 0L
private fun JsonObject.grant(): HostGrant {
    val actor = getValue("Actor").jsonObject
    if (getValue("Version").jsonPrimitive.int != 1) throw PairFailure("unsupported_version")
    return HostGrant(string("ID"), string("Peer"), actor.string("Kind"), actor.string("ID"),
        string("Operation"), string("Resource"), seconds("Until"), string("Choice"))
}

/** Bound to a single authenticated pairing owner. No remote approval method or saved prompt state. */
internal class HostPermissions(private val send: suspend (String, JsonObjectBuilder.() -> Unit) -> JsonObject) {
    private val page = Mutex()
    private val visible = AtomicBoolean(false)
    private class Resource(val peer: String, val job: Job)
    private val resources = mutableMapOf<String, Resource>()

    private suspend fun command(action: String, fields: JsonObjectBuilder.() -> Unit = {}) {
        if ("Local" !in send(action, fields)) throw PairFailure("permission_denied")
    }

    suspend fun <T> whileVisible(block: suspend CoroutineScope.() -> T): T = page.withLock {
        try {
            command("foreground")
            visible.set(true)
            coroutineScope(block)
        } finally {
            visible.set(false)
            release()
            withContext(NonCancellable) {
                try { command("background") } catch (_: java.io.IOException) {
                    // The pairing owner may have already drained the listener.
                }
            }
        }
    }

    suspend fun snapshot(): PermissionSnapshot {
        val reply = send("permissions") {}
        return PermissionSnapshot(
            reply.string("Local"), reply.string("Profile"),
            reply["Grants"]?.jsonArray.orEmpty().map { it.jsonObject.grant() },
            reply["Audit"]?.jsonArray.orEmpty().map {
                val entry = it.jsonObject
                PermissionEvent(entry.seconds("At"), entry.string("Operation"), entry.string("Outcome"))
            },
            reply["Review"]?.jsonObject?.let {
                HostReview(it.grant(), reply.string("Reason"), reply.seconds("Guest"))
            },
            reply["Services"]?.jsonArray.orEmpty().map {
                val row = it.jsonObject
                ServiceOption(row.getValue("Method").jsonPrimitive.int, row.getValue("Slot").jsonPrimitive.int,
                    row.string("Operation"), row.string("Resource"), row.string("Label"))
            },
        )
    }

    private suspend fun scoped(action: String, peer: PeerPin, session: PeerConnection): JsonObject {
        if (session.peer != peer.id) throw PairFailure("identity_changed")
        return send(action) {
            put("Peer", peer.id)
            put("Revision", peer.revision)
            put("Generation", session.generation)
        }
    }

    suspend fun readStatus(peer: PeerPin, session: PeerConnection): LinkDetails {
        val reply = scoped("readStatus", peer, session)
        return LinkDetails(reply.seconds("Age"), reply["Resumed"]?.jsonPrimitive?.boolean == true)
    }

    suspend fun reviewStatus(peer: PeerPin, session: PeerConnection) {
        if (!visible.get()) throw PairFailure("permission_denied")
        scoped("reviewStatus", peer, session)
    }

    suspend fun reviewService(peer: PeerPin, session: PeerConnection, option: ServiceOption) {
        if (!visible.get()) throw PairFailure("permission_denied")
        if (peer.id != session.peer || peer.revision != session.owner.revision) throw PairFailure("identity_changed")
        command("reviewService") {
            put("Peer", peer.id)
            put("Revision", peer.revision)
            put("Generation", session.generation)
            put("Method", option.method)
            put("Slot", option.slot)
            put("Resource", option.resource)
        }
    }

    suspend fun decide(review: HostReview, choice: AccessChoice) {
        val now = System.currentTimeMillis() / 1000
        if (!visible.get() || choice !in review.choices || now >= review.request.until) {
            throw PairFailure("permission_denied")
        }
        command("decide") {
            put("Decision", review.request.id)
            put("Choice", choice.name.lowercase())
            if (choice == AccessChoice.TIMED) put("Until", now + 600)
        }
    }

    // Cancel local adapters before waiting for IPC. Each adapter owns its
    // native release path and must also observe the Go operation's cancellation.
    internal fun release(id: String? = null, peer: String? = null) {
        val jobs = synchronized(resources) {
            resources.filter { (key, value) ->
                (id == null || id == key) && (peer == null || peer == value.peer)
            }.values.map { it.job }
        }
        jobs.forEach { it.cancel() }
    }

    suspend fun revoke(grant: HostGrant) {
        release(grant.id)
        command("revokeGrant") { put("Decision", grant.id) }
    }

    suspend fun stop() {
        release()
        command("stopGrants")
    }

    /** Only inside a live Go-authorized operation. This guard cannot issue a grant.
     * Check OS consent immediately before each effect, including delayed commits. */
    suspend fun withPlatformAccess(
        grant: HostGrant, osAllowed: () -> Boolean, releaseHardware: () -> Unit,
        use: suspend (checkAccess: suspend () -> Unit) -> Unit,
    ) = coroutineScope {
        val job = coroutineContext.job
        suspend fun checkAccess() {
            job.ensureActive()
            val reply = send("checkAccess") { put("Decision", grant.id) }
            val live = reply["Grants"]?.jsonArray?.singleOrNull()?.jsonObject?.grant()
            if (live == null || live.id != grant.id || live.peer != grant.peer ||
                live.actor != grant.actor || live.actorId != grant.actorId || live.operation != grant.operation ||
                live.resource != grant.resource || live.until != grant.until
            ) throw PairFailure("permission_denied")
            job.ensureActive()
            if (!visible.get() || grant.until <= System.currentTimeMillis() / 1000 || !osAllowed()) {
                throw PairFailure("permission_denied")
            }
        }
        synchronized(resources) {
            if (grant.id in resources) throw PairFailure("session_busy")
            resources[grant.id] = Resource(grant.peer, job)
        }
        try {
            checkAccess()
            withTimeout(grant.until * 1000 - System.currentTimeMillis()) {
                // The inherited pipe is request/response only. Check for a lost
                // remote lease even while hardware is held without new input.
                val watcher = launch {
                    while (isActive) {
                        delay(1_000)
                        checkAccess()
                    }
                }
                try { use(::checkAccess) } finally { watcher.cancel() }
            }
        } finally {
            synchronized(resources) { resources.remove(grant.id) }
            releaseHardware()
        }
    }
}
