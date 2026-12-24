package ai.antigem.data.devicelink

import ai.antigem.i18n.L
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlin.random.Random

internal const val LINK_SERVICE = "_antigem-link._udp."
private const val QR = "antigem-route-v1"
private val scopeName = Regex("[a-zA-Z0-9_.-]{1,64}")

private fun invalid(): Nothing = throw PairFailure("invalid_route")

// A route is never a peer ID or an enrollment credential. Only explicitly
// entered host names can use DNS. QR and DNS-SD supply numeric addresses.
internal class LinkRoute private constructor(
    val host: String, val port: Int, val zone: String, val until: Long,
) {
    @Volatile private var stale = false
    internal fun retire() { stale = true }
    val address get() = if (':' in host) "[$host${if (zone.isEmpty()) "" else "%$zone"}]:$port" else "$host:$port"

    fun check() {
        if (stale) throw PairFailure("address_changed")
        if (until != 0L && System.currentTimeMillis() / 1000 >= until) throw PairFailure("expired")
    }

    fun code(): PairCode {
        check()
        val expiration = minOf(until.takeIf { it > 0 } ?: Long.MAX_VALUE, System.currentTimeMillis() / 1000 + 120)
        // Interface names are local to the receiver.
        return PairCode("$QR|$expiration|$host|$port", expiration)
    }

    companion object {
        fun literal(host: String, port: Int, scope: String = "", until: Long = 0): LinkRoute {
            if (port !in 1..65535 || host.length !in 1..45) invalid()
            if (':' in host) {
                if (!host.matches(Regex("[a-fA-F0-9:.]+"))) invalid()
            } else {
                val bytes = host.split('.')
                if (bytes.size != 4 || bytes.any { it.toIntOrNull() !in 0..255 || it.toInt().toString() != it }) invalid()
            }
            val ip = try { InetAddress.getByName(host) } catch (_: UnknownHostException) { invalid() }
            if (ip.isAnyLocalAddress || ip.isMulticastAddress || ip.isLoopbackAddress ||
                host == "255.255.255.255" || (':' in host && ip !is Inet6Address)
            ) invalid()
            val linkLocal = ip is Inet6Address && ip.isLinkLocalAddress
            if (linkLocal && !scope.matches(scopeName)) throw PairFailure("scope_required")
            return LinkRoute(ip.hostAddress!!.substringBefore('%'), port, if (linkLocal) scope else "", until)
        }

        fun scan(text: String, scope: String = ""): LinkRoute {
            if (text.length > 128) invalid()
            val fields = text.split('|')
            if (fields.size != 4 || fields[0] != QR) invalid()
            val until = fields[1].toLongOrNull() ?: invalid()
            val now = System.currentTimeMillis() / 1000
            if (until !in (now + 1)..(now + 120)) throw PairFailure("expired")
            return literal(fields[2], fields[3].toIntOrNull() ?: invalid(), scope, until)
        }

        suspend fun manual(host: String, port: Int, scope: String = ""): List<LinkRoute> = withContext(Dispatchers.IO) {
            val raw = host.removeSurrounding("[", "]")
            // Explicit loopback is useful for two local owners. Never accept it from QR or discovery.
            if (raw in setOf("127.0.0.1", "::1") && port in 1..65535) {
                return@withContext listOf(LinkRoute(raw, port, "", 0))
            }
            if (':' in raw || raw.all { it.isDigit() || it == '.' }) {
                return@withContext listOf(literal(raw.substringBefore('%'), port, raw.substringAfter('%', scope)))
            }
            if (port !in 1..65535 || raw.length > 253 ||
                raw.split('.').any { !it.matches(Regex("[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")) }
            ) invalid()
            val ips = try { InetAddress.getAllByName(raw) }
                catch (_: SecurityException) { throw PairFailure("network_permission") }
                catch (_: UnknownHostException) { throw PairFailure("offline") }
            ips.take(8).mapNotNull {
                try { literal(it.hostAddress!!.substringBefore('%'), port, scope) } catch (_: PairFailure) { null }
            }.ifEmpty { throw PairFailure("offline") }
        }
    }
}

internal class LinkListener(val address: String, val fallback: Boolean) {
    internal val stopped = CompletableDeferred<Unit>()
    val port get() = address.substringAfterLast(':').toInt()
    val host get() = address.substringBeforeLast(':').removeSurrounding("[", "]")
    fun route() = LinkRoute.literal(host.substringBefore('%'), port, host.substringAfter('%', ""))
}

internal class NearbyLink(val instance: String, val route: LinkRoute)

// One explicit 60-second collection. Late resolution callbacks cannot revive
// removed records. Duplicate names keep distinct addresses, never inferred trust.
internal class NearbyWindow(
    val local: LinkRoute, val scope: String, private val publish: (List<NearbyLink>) -> Unit,
) {
    val name = "Link-" + UUID.randomUUID().toString().take(12)
    private val services = mutableMapOf<String, Long>()
    private val records = linkedMapOf<String, List<NearbyLink>>()
    private var next = 0L
    private var closed = false
    @Synchronized fun found(instance: String): Long? {
        if (closed || instance == name || instance.length !in 1..63 ||
            instance.any { it !in ' '..'~' } || (services.size >= 32 && instance !in services)
        ) return null
        return (++next).also { services[instance] = it }
    }
    @Synchronized fun resolved(instance: String, token: Long, port: Int, addresses: List<InetAddress>) {
        if (services[instance] != token) return
        val until = System.currentTimeMillis() / 1000 + 60
        val previous = records[instance].orEmpty()
        records[instance] = addresses.take(8).mapNotNull { ip ->
            if ((ip is Inet6Address) != (':' in local.host)) return@mapNotNull null
            val route = try { LinkRoute.literal(ip.hostAddress!!.substringBefore('%'), port, scope, until) }
                catch (_: PairFailure) { return@mapNotNull null }
            if (route.address == local.address) null else NearbyLink(instance, route)
        }.distinctBy { it.route.address }
        // Preserve the same object for unchanged answers so a later loss
        // invalidates every outstanding selection for that address.
        val current = records.getValue(instance)
        records[instance] = current.map { row -> previous.find { it.route.address == row.route.address } ?: row }
        previous.filter { old -> current.none { it.route.address == old.route.address } }
            .forEach { it.route.retire() }
        publish(records.values.flatten())
    }
    @Synchronized fun lost(instance: String) {
        services.remove(instance)
        records.remove(instance)?.let { removed ->
            removed.forEach { it.route.retire() }
            publish(records.values.flatten())
        }
    }
    @Synchronized fun close() {
        closed = true
        services.clear()
        records.clear()
    }
}

internal fun LinkListener.nearby(
    scope: String, start: (NearbyWindow, (String) -> Unit) -> AutoCloseable,
): Flow<List<NearbyLink>> = callbackFlow {
    if (stopped.isCompleted) throw PairFailure("offline")
    val window = NearbyWindow(route(), scope) { trySend(it) }
    trySend(emptyList())
    val lease = try {
        start(window) { close(PairFailure(it)) }
    } catch (_: SecurityException) { throw PairFailure("network_permission") }
      catch (e: PairFailure) { throw e }
      catch (_: Exception) { throw PairFailure("discovery_unavailable") }
    val timeout = launch { withTimeoutOrNull(60_000) { stopped.await() }; close() }
    awaitClose {
        timeout.cancel()
        window.close()
        lease.close()
    }
}.buffer(kotlinx.coroutines.channels.Channel.CONFLATED).flowOn(Dispatchers.IO)

internal fun linkDiagnostic(reason: String): String = when (reason) {
    "network_permission" -> L.deviceLink.networkPermission
    "address_changed", "scope_required" -> L.deviceLink.addressChanged
    "udp_unreachable" -> L.deviceLink.udpUnavailable + " " + L.deviceLink.isolation
    "connection_refused" -> L.deviceLink.refused
    "expired" -> L.deviceLink.routeExpired
    "isolated" -> L.deviceLink.isolation
    "offline" -> L.deviceLink.offline
    "discovery_unavailable" -> L.deviceLink.manualRoute
    "identity_changed" -> L.deviceLink.mismatch
    else -> L.deviceLink.unavailable
}

// Retry only definite reachability failures. Delay outside the IPC writer so
// a pause, profile change or offline command can interrupt the whole sequence.
internal suspend fun <T> reconnect(attempt: suspend () -> T): T {
    repeat(4) { index ->
        currentCoroutineContext().ensureActive()
        try { return attempt() } catch (e: PairFailure) {
            if (index == 3 || e.reason !in setOf("offline", "udp_unreachable")) throw e
            val base = 250L shl index
            delay(base + Random.nextLong(base))
        }
    }
    error("unreachable")
}
