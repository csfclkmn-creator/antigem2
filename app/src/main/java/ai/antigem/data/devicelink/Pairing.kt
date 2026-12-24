package ai.antigem.data.devicelink

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyPair
import java.security.MessageDigest
import java.security.Signature
import kotlin.io.encoding.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal enum class IdentityAction { LOAD, CREATE, RESET }
internal fun interface IdentityVault {
    // Only explicit setup and recovery may write a key. Called on IO.
    fun key(action: IdentityAction): KeyPair
}

internal fun ByteArray.hexText() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
internal fun KeyPair.identity() = MessageDigest.getInstance("SHA-256").digest(public.encoded).hexText()

internal class PairFailure(val reason: String) : IOException(reason)
internal class PairReview(
    val localName: String, val local: String, val remoteName: String, val remote: String,
    val host: Boolean, val until: Long, val guest: Long, internal val decision: String,
)
internal class PeerPin(val id: String, val alias: String, val state: String, val guest: Long, internal val revision: String)
internal enum class PeerEdit { RENAME, PAUSE, RESUME, REVOKE, FORGET }

/** A short-lived display value. Never put into saved state, logs, URLs or the clipboard automatically. */
internal class PairCode(val text: String, val until: Long) {
    init { if (text.length !in 1..1536) throw PairFailure("invalid_enrollment") }
    fun matrix() = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)

    companion object {
        fun scan(width: Int, height: Int, pixels: IntArray): String {
            if (width !in 1..2048 || height !in 1..2048 || pixels.size != width * height) {
                throw PairFailure("invalid_enrollment")
            }
            return try {
                val source = RGBLuminanceSource(width, height, pixels)
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
                    .takeIf { it.length in 1..1536 } ?: throw PairFailure("invalid_enrollment")
            } catch (_: ReaderException) {
                throw PairFailure("invalid_enrollment")
            }
        }
    }
}

private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
private fun JsonObject.seconds(key: String) = get(key)?.jsonPrimitive?.long ?: 0L

internal class Pairing(
    private val name: String, private val vault: IdentityVault,
    private val service: suspend (ByteArray) -> ByteArray = { throw PairFailure("unsupported_capability") },
    private val send: suspend (ByteArray) -> ByteArray,
) {
    private val serial = Mutex()
    private var local = ""
    private var closed = false
    private var listener: LinkListener? = null
    private val channels = PeerChannels()
    val connections = channels.active
    private val recovering = mutableMapOf<String, Job>()
    private var previous = ""

    private suspend fun call(action: String, fields: JsonObjectBuilder.() -> Unit = {}): JsonObject {
        if (closed) throw LinkFailure(LinkFault.STALE)
        val data = buildJsonObject { put("Action", action); fields() }.toString().encodeToByteArray()
        if (data.size > 4096) throw PairFailure("invalid_enrollment")
        val reply = try { send(data) } finally { data.fill(0) }
        val json = try {
            Json.parseToJsonElement(reply.decodeToString()).jsonObject
        } catch (_: IllegalArgumentException) {
            throw PairFailure("invalid_enrollment")
        } finally { reply.fill(0) }
        if ("Error" in json) throw PairFailure(when (val code = json.text("Error")) {
            "expired", "permission_denied", "trust_unavailable", "identity_changed", "already_known",
            "unsupported_version", "unsupported_capability", "session_busy", "transport_unavailable",
            "network_permission", "connection_refused", "address_changed", "udp_unreachable", "offline" -> code
            else -> "invalid_enrollment"
        })
        if (json.text("Local") != local) throw PairFailure("identity_changed")
        if ("Sessions" in json) {
            val previous = connections.value
            channels.replace(json)
            for ((id, channel) in previous) {
                if (connections.value[id] != channel) permissions.release(peer = id)
            }
        }
        return json
    }

    // Only the current owner may delegate a live, permanent channel. No
    // listener or grant follows from enrollment, startup or profile selection.
    internal suspend fun lendDesktop(channel: PeerConnection, key: ByteArray) = onWorker {
        require(key.size == 32 && channel.role == PeerRole.PAIRED)
        if (connections.value[channel.peer] != channel) throw PairFailure("identity_changed")
        currentKey()
        call("lendDesktop") {
            put("Peer", channel.peer)
            put("Revision", channel.owner.revision)
            put("Generation", channel.generation)
            put("Key", key.hexText())
        }
        Unit
    }

    internal suspend fun withdrawDesktop() = onWorker { call("withdrawDesktop"); Unit }

    fun linked(channel: PeerConnection, version: String): LinkedServices =
        LinkedServices(channel, connections, version) { request ->
            onWorker {
                if (closed || listener == null || connections.value[channel.peer] != channel)
                    throw PairFailure("identity_changed")
                service(request)
            }
        }.also { it.checkLive() }

    val permissions = HostPermissions { action, fields ->
        onWorker {
            if (action == "foreground" || action == "reviewStatus" || action == "reviewService" || action == "decide") currentKey()
            call(action, fields)
        }
    }

    internal suspend fun open() = serial.withLock {
        val pair = vault.key(IdentityAction.LOAD)
        local = pair.identity()
        call("open") { put("Name", name); put("Key", pair.public.encoded.hexText()) }
        Unit
    }

    internal suspend fun close() = withContext(NonCancellable) {
        serial.withLock {
            try {
                stopRoutes()
                if (listener != null) call("offline")
                if (local.isNotEmpty()) call("cancel")
            } catch (_: IOException) {
                // The owner may have already torn down this generation.
            } finally { closed = true }
        }
    }

    private fun currentKey(): KeyPair = vault.key(IdentityAction.LOAD).also {
        if (it.identity() != local) throw PairFailure("identity_changed")
    }

    private suspend fun sign(input: JsonObject, role: String, guest: Long, until: Long? = null): PairCode {
        val message = input.text("Sign")
        // Only the typed Go enrollment state machine may supply signing input.
        if (message.length !in 1..1400 || !message.startsWith(HEADER) || message.count { it == '.' } != 1) {
            throw PairFailure("invalid_enrollment")
        }
        val key = currentKey()
        val valid = try {
            val bytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).decode(message.removePrefix(HEADER))
            val claims = Json.parseToJsonElement(bytes.decodeToString()).jsonObject
            claims.size == 7 && claims.text("Role") == role && claims.text("Name") == name &&
                claims.text("Key") == key.public.encoded.hexText() && claims.text("Nonce").length == 64 &&
                claims.text("Previous") == (if (role == "offer") "" else previous) &&
                claims.seconds("Guest") == guest && claims.seconds("Until") == input.seconds("Until") &&
                (until == null || until == input.seconds("Until"))
        } catch (_: Exception) { false }
        if (!valid) throw PairFailure("invalid_enrollment")
        val signature = signature(key, message)
        val response = call("signed") { put("Signature", signature.hexText()) }
        return PairCode(response.text("Token"), response.seconds("Until"))
    }

    private suspend fun signature(key: KeyPair, message: String): ByteArray {
        currentCoroutineContext().ensureActive()
        return try {
            Signature.getInstance("SHA256withECDSA").run {
                initSign(key.private)
                update(message.encodeToByteArray())
                sign()
            }
        } catch (_: GeneralSecurityException) {
            throw PairFailure("identity_unavailable")
        }
    }

    suspend fun listen(allowTcp: Boolean = false): LinkListener = onWorker {
        val message = call("prepare").text("Sign")
        val parts = message.split('.')
        val now = System.currentTimeMillis() / 1000
        if (parts.size != 3 || parts[0] != "AntiGem-Link-TLS-v1" ||
            (parts[1].toLongOrNull() ?: 0L) !in (now + 1)..(now + 3600) ||
            !parts[2].matches(Regex("[0-9a-f]{64}"))
        ) throw PairFailure("identity_changed")
        val signed = signature(currentKey(), message)
        val result = call("listen") { put("Signature", signed.hexText()); put("Fallback", allowTcp) }
        LinkListener(result.text("Address"), result["Fallback"]?.jsonPrimitive?.boolean == true).also { listener = it }
    }

    private fun stopRoutes() {
        channels.clear()
        permissions.release()
        listener?.stopped?.complete(Unit)
        recovering.values.forEach { it.cancel() }
        recovering.clear()
    }

    suspend fun offline() = onWorker {
        stopRoutes()
        call("offline")
        listener = null
    }

    suspend fun refreshConnections() = onWorker {
        if (!closed && listener != null) {
            try { call("sessions") } catch (e: IOException) {
                channels.clear()
                permissions.release()
                throw e
            }
        }
        connections.value
    }

    private suspend fun resolve(action: String, peer: PeerPin, address: String? = null) = onWorker {
        try {
            if (action != "connection") currentKey()
            val result = call(action) {
                put("Peer", peer.id)
                put("Revision", peer.revision)
                if (address != null) put("Address", address)
            }
            if (result.text("Remote") != peer.id) throw PairFailure("identity_changed")
            connections.value[peer.id]?.takeIf {
                it.owner.revision == peer.revision && it.generation == result.text("Generation")
            } ?: throw PairFailure("identity_changed")
        } catch (e: IOException) {
            if (connections.value[peer.id]?.owner?.revision == peer.revision) {
                channels.remove(peer.id)
                permissions.release(peer = peer.id)
            }
            throw e
        }
    }

    suspend fun connect(peer: PeerPin, address: String) = resolve("connect", peer, address)
    suspend fun connection(peer: PeerPin) = resolve("connection", peer)

    suspend fun connect(peer: PeerPin, route: LinkRoute): PeerConnection {
        route.check()
        return connect(peer, route.address)
    }

    // Supply only the explicitly selected route. A null event suspends it.
    // Reconcile against the new owner generation without replaying operations.
    suspend fun follow(
        peer: PeerPin, routes: Flow<LinkRoute?>, reconcile: suspend (PeerConnection) -> Unit,
    ) = coroutineScope {
        val owner = coroutineContext.job
        serial.withLock {
            if (closed || listener == null) throw PairFailure("offline")
            if (recovering.size >= 4 || peer.id in recovering) throw PairFailure("session_busy")
            recovering[peer.id] = owner
        }
        var active: PeerConnection? = null
        var reconciled: String? = null
        try {
            routes.collectLatest { route ->
                if (route == null) {
                    active?.let { retire(it) }
                    active = null
                    reconciled = null
                    return@collectLatest
                }
                route.check()
                val live = try {
                    resolve("probe", peer)
                } catch (e: PairFailure) {
                    if (e.reason != "offline") throw e
                    reconnect { connect(peer, route) }
                }
                active = live
                if (reconciled != live.generation) {
                    reconcile(live)
                    reconciled = live.generation
                }
            }
        } catch (e: PairFailure) {
            if (e.reason == "address_changed") active?.let { retire(it) }
            throw e
        } finally {
            withContext(NonCancellable) {
                serial.withLock { if (recovering[peer.id] === owner) recovering.remove(peer.id) }
            }
        }
    }

    // Only a cursor and a status query go to the service on reconnect.
    suspend fun follow(
        peer: PeerPin, routes: Flow<LinkRoute?>, subscription: PeerSubscription,
        resume: suspend (PeerConnection, ResumePoint) -> Unit,
    ) = follow(peer, routes) { channel -> resume(channel, subscription.resume(channel)) }

    private suspend fun retire(session: PeerConnection) = onWorker {
        try {
            stopChannel(session)
        } catch (e: PairFailure) {
            if (e.reason != "offline" && e.reason != "identity_changed") throw e
        }
    }

    private suspend fun stopChannel(session: PeerConnection) {
        if (connections.value[session.peer] == session) {
            channels.remove(session.peer)
            permissions.release(peer = session.peer)
        }
        call("disconnect") { put("Peer", session.peer); put("Generation", session.generation) }
    }

    suspend fun disconnect(session: PeerConnection) = onWorker {
        stopChannel(session)
        recovering.remove(session.peer)?.cancel()
        Unit
    }

    suspend fun invite(guestUntil: Long = 0): PairCode = onWorker {
        sign(call("invite") { put("Guest", guestUntil) }, "offer", guestUntil)
    }

    suspend fun review(text: String): PairReview = onWorker {
        if (text.length !in 1..1536) throw PairFailure("invalid_enrollment")
        val r = call("review") { put("Token", text) }
        previous = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).hexText()
        PairReview(name, local, r.text("Name"), r.text("Remote"), r.text("Direction") == "host",
            r.seconds("Until"), r.seconds("Guest"), r.text("Decision"))
    }

    suspend fun confirm(review: PairReview): PairCode = onWorker {
        sign(call(if (review.host) "approve" else "accept") {
            put("Decision", review.decision)
            put("Peer", review.remote)
        }, if (review.host) "approval" else "request", review.guest, review.until)
    }

    suspend fun complete(text: String) = onWorker {
        if (text.length !in 1..1536) throw PairFailure("invalid_enrollment")
        currentKey()
        call("complete") { put("Token", text) }
        Unit
    }

    suspend fun cancel() = onWorker { call("cancel"); Unit }
    suspend fun peers(): List<PeerPin> = onWorker {
        call("list")["Peers"]?.jsonArray.orEmpty().map {
            val p = it.jsonObject
            PeerPin(p.text("ID"), p.text("Alias"), p.text("State"), p.seconds("Guest"), p.text("Revision"))
        }
    }
    suspend fun edit(peer: PeerPin, action: PeerEdit, alias: String = "") = onWorker {
        if (action != PeerEdit.RENAME) {
            channels.remove(peer.id)
            permissions.release(peer = peer.id)
            recovering.remove(peer.id)?.cancel()
        }
        call(action.name.lowercase()) { put("Peer", peer.id); put("Name", alias) }
        Unit
    }

    private suspend fun <T> onWorker(block: suspend () -> T) =
        withContext(Dispatchers.IO) { serial.withLock { block() } }

    private companion object {
        const val HEADER = "eyJhbGciOiJFUzI1NiIsInR5cCI6ImFudGlnZW0tbGluay1wYWlyLXYxIn0."
    }
}
