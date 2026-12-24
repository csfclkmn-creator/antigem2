package ai.antigem.desktop.transport

import ai.antigem.data.remote.core.BridgeProtocol
import ai.antigem.data.remote.core.TransportPolicy
import ai.antigem.data.remote.core.hubws.HubBindings
import ai.antigem.data.remote.core.hubws.HubWebSocket
import ai.antigem.data.remote.core.hubws.WebSocketGrpcClient
import ai.antigem.desktop.transport.TransportDiagnostics.Operation
import com.squareup.wire.GrpcClient
import com.squareup.wire.GrpcException
import com.squareup.wire.GrpcStatus
import exa.language_server_pb.CancelCascadeInvocationRequest
import exa.language_server_pb.GetAuthStatusRequest
import exa.language_server_pb.GrpcLanguageServerServiceClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Protocol
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Rotate the hub client on a CSRF change. An old rejection cannot clear a newer token. */
internal class GenerationHub(
    private val route: Route,
    private val header: String,
    private val generation: Long,
    private val diagnostics: TransportDiagnostics,
) {
    private val mutable = MutableStateFlow(HubState.STOPPED)
    val state = mutable.asStateFlow()
    // A rotation can leave the readiness enum unchanged. Publish an opaque
    // generation so an old account check cannot survive a new hub session.
    data class Observation(val state: HubState, val revision: Long, val authRejected: Boolean)
    private val observations = MutableStateFlow(Observation(HubState.STOPPED, 0, false))
    val observation = observations.asStateFlow()
    private var revision = 0L

    private fun publish(next: HubState, authRejected: Boolean = false) {
        mutable.value = next
        observations.value = Observation(next, revision, authRejected)
    }

    private var current: Session? = null
    private var closed = false
    private var rejected: String? = null

    @Synchronized fun update(frame: JSONObject) {
        if (closed) return
        val status = BridgeProtocol.status(frame)
        if (route.bridge.isLocal && frame.has("port") && frame.optString("port") != route.hub.port.toString()) {
            // Never send the framed header or CSRF to an unrelated local listener.
            throw TransportFailure(Fault.REJECTED)
        }
        val csrf = (frame.opt("csrf_token") as? String ?: frame.opt("csrfToken") as? String)
            ?.takeIf { it.length in 1..4096 && it.all { c -> c.code in 33..126 } }
        val next = when (status) {
            "idle", "starting" -> HubState.STARTING
            "error" -> HubState.ERROR
            "stopped" -> HubState.STOPPED
            "online" -> if (csrf == null || csrf == rejected) HubState.TOKEN_REQUIRED else HubState.READY
            else -> throw TransportFailure(Fault.MALFORMED)
        }
        if (next != HubState.READY || current?.token != csrf) {
            current?.close()
            if (next == HubState.READY) revision++
            current = if (next == HubState.READY) Session(requireNotNull(csrf)) else null
        }
        publish(next, csrf != null && csrf == rejected)
    }

    suspend fun signedIn(): Boolean = rpc(Operation.AUTH) {
        val call = it.GetAuthStatus()
        call.timeout.timeout(15, TimeUnit.SECONDS)
        call.execute(GetAuthStatusRequest()).auth_result?.has_valid_auth == true
    }

    suspend fun cancel(id: String) = rpc(Operation.CANCEL) {
        require(id.isNotBlank())
        val call = it.CancelCascadeInvocation()
        call.timeout.timeout(30, TimeUnit.SECONDS)
        call.execute(CancelCascadeInvocationRequest(cascade_id = id, kill_background_tasks = true))
        Unit
    }

    private suspend fun <T> rpc(operation: Operation, execute: suspend (GrpcLanguageServerServiceClient) -> T): T {
        val session = synchronized(this) { current } ?: throw TransportFailure(Fault.HUB_NOT_READY)
        val write = operation == Operation.CANCEL
        try {
            val result = execute(session.service)
            if (synchronized(this) { current !== session }) {
                throw TransportFailure(if (write) Fault.UNRESOLVED else Fault.HUB_NOT_READY)
            }
            diagnostics.record(generation, operation, 0)
            return result
        } catch (e: IOException) {
            if (e is TransportFailure) throw e
            val status = (e as? GrpcException)?.grpcStatus
            diagnostics.record(generation, operation, status?.code ?: -1)
            val fault = when (status) {
                GrpcStatus.UNAUTHENTICATED, GrpcStatus.PERMISSION_DENIED -> {
                    invalidate(session)
                    Fault.HUB_AUTH
                }
                GrpcStatus.UNIMPLEMENTED -> Fault.INCOMPATIBLE
                GrpcStatus.INVALID_ARGUMENT, GrpcStatus.FAILED_PRECONDITION -> Fault.REJECTED
                else -> if (write) Fault.UNRESOLVED else if (status == GrpcStatus.INTERNAL) Fault.MALFORMED else Fault.OFFLINE
            }
            throw TransportFailure(fault)
        }
    }

    @Synchronized private fun invalidate(session: Session) {
        if (current !== session) return
        rejected = session.token
        current = null
        session.close()
        publish(HubState.TOKEN_REQUIRED, authRejected = true)
    }

    @Synchronized fun close() {
        closed = true
        rejected = null
        current?.close()
        current = null
        publish(HubState.STOPPED)
    }

    private inner class Session(val token: String) : HubBindings {
        override val userAgent = "AntiGem-Desktop"
        override val framedHeader = header
        override fun csrf() = token
        @Volatile private var retired = false
        private val http = TransportPolicy.hub(route.hub.isHttps, !route.hub.isLocal)
            .pin(route.hub)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                if (retired) throw IOException("Disconnected")
                val request = chain.request().newBuilder().header("User-Agent", userAgent)
                    .header("X-Grpc-Web", "1").header(header, token).build()
                val response = chain.proceed(request)
                if (response.code == 401 || response.code == 403 || response.header("grpc-status") == "16") {
                    response.close()
                    throw GrpcException(GrpcStatus.UNAUTHENTICATED, "Hub authentication rejected", null, null)
                }
                response
            }.build()
        private val socket = if (route.mode == HubMode.WEBSOCKET) {
            val ws = http.newBuilder().apply {
                interceptors().clear()
                pin(route.hub)
                protocols(listOf(Protocol.HTTP_1_1))
            }.build()
            HubWebSocket(route.hub.toString(), ws, this)
        } else null
        val service = GrpcLanguageServerServiceClient(
            socket?.let { WebSocketGrpcClient(it) }
                ?: GrpcClient.Builder().client(http).baseUrl(route.hub.toString()).build()
        )

        fun close() {
            retired = true
            socket?.close()
            http.dispatcher.cancelAll()
            http.connectionPool.evictAll()
            http.dispatcher.executorService.shutdown()
        }
    }
}
