package ai.antigem.desktop.transport

import ai.antigem.data.remote.core.BridgeProtocol
import ai.antigem.desktop.profile.Access
import ai.antigem.desktop.profile.DesktopProfiles
import ai.antigem.desktop.profile.EndpointId
import ai.antigem.desktop.profile.SessionOwner
import ai.antigem.desktop.profile.WorkspaceId
import ai.antigem.data.devicelink.PairFailure
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

internal enum class HubMode { HTTP2, WEBSOCKET }

/** Bind both authorities explicitly. Never derive the hub destination from a status frame. */
internal class Route(
    val owner: SessionOwner,
    val endpoint: EndpointId,
    bridge: String,
    hub: String,
    val version: String,
    val mode: HubMode = HubMode.HTTP2,
) : TransportRoute {
    val bridge = authority(bridge)
    val hub = authority(hub)

    // Save this only during explicit profile setup. A route ID alone cannot authorize a new address.
    val fingerprint: String = java.util.HexFormat.of().formatHex(
        java.security.MessageDigest.getInstance("SHA-256").digest("${this.bridge}\n${this.hub}".encodeToByteArray())
    )

    init {
        require(version.isNotBlank())
        require(this.bridge.isLocal == this.hub.isLocal)
    }

    private fun authority(input: String): HttpUrl {
        val url = requireNotNull(input.toHttpUrlOrNull())
        require(url.username.isEmpty() && url.password.isEmpty() && url.query == null &&
            url.fragment == null && url.encodedPath == "/")
        require(url.isHttps || url.isLocal)
        return url
    }
}

internal val HttpUrl.isLocal get() = host == "127.0.0.1" || host == "::1" || host == "localhost"

internal enum class Fault {
    OFFLINE, UNAUTHORIZED, INCOMPATIBLE, MALFORMED, HUB_NOT_READY, HUB_AUTH, REJECTED, UNRESOLVED, ACCOUNT_CHANGED
}
internal class TransportFailure(val fault: Fault) : IOException(fault.name)
internal enum class HubState { STARTING, STOPPED, ERROR, TOKEN_REQUIRED, READY }

internal class Project(val name: String, val path: String?, val linkedId: WorkspaceId? = null)

/** Only named operations after host authorization. No arbitrary HTTP or port API. */
internal interface OwnerService {
    val owner: SessionOwner
    val endpoint: EndpointId
    val generation: Long
    val hubState: StateFlow<HubState>
    suspend fun projects(): List<Project>
    suspend fun signedIn(): Boolean
    suspend fun cancelInvocation(cascadeId: String)
    fun openCodeEvents(): Flow<String>
}

internal sealed interface Connection {
    data object Disconnected : Connection
    data object Paused : Connection
    data object Connecting : Connection
    class Blocked(val problem: Access.Problem) : Connection
    class Failed(val fault: Fault) : Connection
    class Attached(val service: OwnerService) : Connection
}

/** One selection slot per session owner. The lifecycle adapter reports network and sleep changes. */
internal class DesktopTransport(
    private val profiles: DesktopProfiles,
    val diagnostics: TransportDiagnostics = TransportDiagnostics(),
) : AutoCloseable {
    private val mutable = MutableStateFlow<Connection>(Connection.Disconnected)
    val state = mutable.asStateFlow()
    private var selected: TransportRoute? = null
    private var online = true
    private var awake = true
    private var epoch = 0L
    private var sequence = 0L
    private var job: Job? = null
    private var active: AutoCloseable? = null

    @Synchronized fun select(route: TransportRoute?) {
        selected = route
        restart()
    }

    @Synchronized fun networkAvailable(value: Boolean) {
        if (online == value) return
        online = value
        restart()
    }

    @Synchronized fun awake(value: Boolean) {
        if (awake == value) return
        awake = value
        restart()
    }

    /** Follow reconnects for this exact selection. Never follow a window to a different owner. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun eventsFor(route: Route): Flow<String> = state.takeWhile { connection ->
        when (connection) {
            is Connection.Attached -> connection.service is BridgeGeneration && connection.service.owner == route.owner && connection.service.endpoint == route.endpoint
            Connection.Paused, Connection.Connecting -> true
            else -> false
        }
    }.flatMapLatest { connection ->
        (connection as? Connection.Attached)?.service?.openCodeEvents() ?: emptyFlow()
    }.buffer(0)

    override fun close() = select(null)

    private fun restart() {
        val ticket = ++epoch
        job?.cancel()
        active?.close()
        active = null
        val route = selected
        mutable.value = when {
            route == null -> Connection.Disconnected
            !online || !awake -> Connection.Paused
            else -> Connection.Connecting
        }
        if (route == null || !online || !awake) return
        job = CoroutineScope(Dispatchers.IO).launch {
            if (route is LinkedRoute) {
                val problem = route.validate(profiles)
                if (problem != null) {
                    publish(ticket, Connection.Blocked(problem))
                    return@launch
                }
                try {
                    synchronized(this@DesktopTransport) {
                        if (epoch != ticket) return@launch
                        route.services.checkLive()
                        val service = LinkedGeneration(route, profiles, ++sequence)
                        active = service
                        mutable.value = Connection.Attached(service)
                    }
                    route.services.awaitRetirement()
                } catch (_: PairFailure) {
                    // This endpoint never falls back to a bridge URL or another paired device.
                }
                publish(ticket, Connection.Failed(Fault.OFFLINE))
                return@launch
            }
            check(route is Route)
            var retries = 0
            while (isActive) {
                val generation = synchronized(this@DesktopTransport) {
                    if (epoch != ticket) return@launch
                    ++sequence
                }
                try {
                    val access = profiles.withConnectionInputs(route.owner, route.endpoint, route.fingerprint) { _, _, token ->
                        if (!validToken(token)) {
                            throw TransportFailure(Fault.UNAUTHORIZED)
                        }
                        val next = BridgeGeneration(route, generation, token.decodeToString(), diagnostics)
                        synchronized(this@DesktopTransport) {
                            if (epoch != ticket) {
                                next.close()
                                throw CancellationException()
                            }
                            active = next
                        }
                        next
                    }
                    when (access) {
                        is Access.Problem -> {
                            publish(ticket, Connection.Blocked(access))
                            return@launch
                        }
                        is Access.Ready -> access.value.monitor {
                            publish(ticket, Connection.Attached(access.value))
                        }
                    }
                } catch (e: TransportFailure) {
                    if (e.fault != Fault.OFFLINE || retries >= 3) {
                        publish(ticket, Connection.Failed(e.fault))
                        return@launch
                    }
                } finally {
                    synchronized(this@DesktopTransport) {
                        if (epoch == ticket) {
                            active?.close()
                            active = null
                        }
                    }
                }
                publish(ticket, Connection.Connecting)
                delay(250L shl retries++)
            }
        }
    }

    @Synchronized private fun publish(ticket: Long, value: Connection) {
        if (epoch != ticket) return
        if (value is Connection.Failed || value is Connection.Blocked) {
            // No automatic activation of a rejected identity on wake or a network change.
            selected = null
            active?.close()
            active = null
        }
        mutable.value = value
    }

    companion object {
        fun validToken(token: ByteArray) = token.size == BridgeProtocol.TOKEN_LENGTH &&
            token.all { it.toInt().toChar() in TOKEN_CHARS }

        private const val TOKEN_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    }
}

/** Numeric metadata only. No URLs, header names, request content or exception messages. */
internal class TransportDiagnostics {
    enum class Operation { STATUS, AGENT, MONITOR, PROJECTS, AUTH, CANCEL, EVENTS }
    data class Entry(val generation: Long, val operation: Operation, val code: Int)
    private val entries = ArrayDeque<Entry>()
    @Volatile private var enabled = false

    @Synchronized fun enable(value: Boolean) {
        enabled = value
        if (!value) entries.clear()
    }

    @Synchronized fun snapshot() = entries.toList()

    fun record(generation: Long, operation: Operation, code: Int) {
        if (!enabled) return
        synchronized(this) {
            if (!enabled) return
            if (entries.size == 128) entries.removeFirst()
            entries.addLast(Entry(generation, operation, code))
        }
    }
}
