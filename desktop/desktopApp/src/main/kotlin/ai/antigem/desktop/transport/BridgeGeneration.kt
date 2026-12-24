package ai.antigem.desktop.transport

import ai.antigem.data.agent.codex.CodexBridgeTransport
import ai.antigem.domain.model.AgentKind
import ai.antigem.data.remote.core.BridgeProtocol
import ai.antigem.data.remote.core.TransportPolicy
import ai.antigem.desktop.transport.TransportDiagnostics.Operation
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal enum class Availability { MISSING, INSTALLED, STARTING, RUNNING, UNAVAILABLE, STOPPED }

/** Never shared across a switch. Socket callbacks only enqueue into their own generation. */
internal class BridgeGeneration(
    private val route: Route,
    override val generation: Long,
    token: String,
    private val diagnostics: TransportDiagnostics,
) : OwnerService, AutoCloseable {
    override val owner = route.owner
    override val endpoint = route.endpoint
    private val lifetime = SupervisorJob()
    private val rejected = CompletableDeferred<Fault>()
    private val scope = CoroutineScope(lifetime + Dispatchers.IO)
    private val header = BridgeProtocol.framedHeader(token)
    private val remote = !route.bridge.isLocal
    private val hub = GenerationHub(route, header, generation, diagnostics)
    override val hubState = hub.state
    val hubObservation = hub.observation

    private fun OkHttpClient.Builder.bridgeClient() = pin(route.bridge).addInterceptor { chain ->
        if (!lifetime.isActive) throw IOException("Disconnected")
        chain.proceed(chain.request().newBuilder().header(header, "true").build())
    }.build()

    private val fast = TransportPolicy.fast(remote).bridgeClient()
    private val client = TransportPolicy.bridge(remote).bridgeClient()
    private val ws = TransportPolicy.monitor(remote).bridgeClient()
    private val stream = client.newBuilder().readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).build()

    suspend fun monitor(connected: () -> Unit) {
        val json = get(fast, "api/status", Operation.STATUS)
        if (json.optString("version") != route.version) throw TransportFailure(Fault.INCOMPATIBLE)
        if (json.optString("status") != "ok") throw TransportFailure(Fault.MALFORMED)
        hub.update(json.optJSONObject("hub") ?: throw TransportFailure(Fault.MALFORMED))
        val request = Request.Builder().url(BridgeProtocol.wsEndpoint(route.bridge.toString(), hubCsrf = true)).build()
        callbackFlow<Unit> {
            val revocation = launch { close(TransportFailure(rejected.await())) }
            val handshake = launch {
                delay(if (remote) 15_000L else 5_000L)
                close(TransportFailure(Fault.OFFLINE))
            }
            val socket = ws.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    handshake.cancel()
                    diagnostics.record(generation, Operation.MONITOR, response.code)
                    trySend(Unit)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!lifetime.isActive) return
                    try {
                        val frame = JSONObject(text)
                        when (frame.getString("type")) {
                            "hub_status" -> hub.update(frame)
                            "agy_account_changed" -> close(TransportFailure(Fault.ACCOUNT_CHANGED))
                        }
                    } catch (_: JSONException) {
                        close(TransportFailure(Fault.MALFORMED))
                    } catch (e: TransportFailure) {
                        close(e)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    close(TransportFailure(Fault.OFFLINE))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    close(TransportFailure(response?.let { httpFault(it.code) } ?: Fault.OFFLINE))
                }
            })
            awaitClose {
                handshake.cancel()
                revocation.cancel()
                socket.cancel()
            }
        }.collect { connected() }
    }

    private fun requireSuccess(response: Response) {
        if (response.isSuccessful) return
        val fault = httpFault(response.code)
        if (fault == Fault.UNAUTHORIZED) rejected.complete(fault)
        throw TransportFailure(fault)
    }

    // Status only. In particular, never use the lazy-start /x/ proxy or an agent RPC.
    suspend fun availability(kind: AgentKind): Availability = owned {
        val path = when (kind) {
            AgentKind.CLAUDE -> "api/claude/status"
            AgentKind.OPENCODE -> "api/opencode/status"
            AgentKind.CODEX -> "api/codex/status"
            AgentKind.DSH -> "api/dsh/status"
            else -> throw TransportFailure(Fault.REJECTED)
        }
        val result = try {
            get(client, path, Operation.AGENT)
        } catch (error: TransportFailure) {
            // A compatible bridge omits the entire route for a disabled manager.
            if (error.fault == Fault.INCOMPATIBLE) return@owned Availability.UNAVAILABLE
            throw error
        }
        if (result.opt("success") != true) throw TransportFailure(Fault.MALFORMED)
        when {
            result.opt("installed") == false -> Availability.MISSING
            result.opt("installed") != true -> throw TransportFailure(Fault.MALFORMED)
            result.opt("starting") == true -> Availability.STARTING
            result.opt("running") == true -> Availability.RUNNING
            else -> Availability.INSTALLED
        }
    }

    override suspend fun projects(): List<Project> = owned {
        retryRead {
            val array = get(client, "api/projects", Operation.PROJECTS).getJSONArray("projects")
            BridgeProtocol.projects(array, ::Project)
        }
    }

    override suspend fun signedIn() = owned { retryRead { hub.signedIn() } }

    override suspend fun cancelInvocation(cascadeId: String) = owned(write = true) { hub.cancel(cascadeId) }

    /** Pinned, credentialed Codex client transport bound strictly to this generation's lifetime. */
    internal fun codexTransport(): CodexBridgeTransport {
        val watchAuth = Interceptor { chain ->
            val response = chain.proceed(chain.request())
            if (response.code == 401 || response.code == 403) rejected.complete(Fault.UNAUTHORIZED)
            response
        }
        val codexHttp = client.newBuilder().addInterceptor(watchAuth).build()
        val codexWs = ws.newBuilder().addInterceptor(watchAuth).build()
        val base = route.bridge.toString().trimEnd('/')
        return object : CodexBridgeTransport {
            override val httpClient: OkHttpClient = codexHttp
            override val wsClient: OkHttpClient = codexWs
            override fun baseHttpUrl(): String = base
            override fun openWebSocket(request: Request, listener: WebSocketListener): WebSocket {
                lateinit var socket: WebSocket
                var handle: DisposableHandle? = null
                val wrapped = object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen(webSocket, response)
                    override fun onMessage(webSocket: WebSocket, text: String) = listener.onMessage(webSocket, text)
                    override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) = listener.onMessage(webSocket, bytes)
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = listener.onClosing(webSocket, code, reason)
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        handle?.dispose()
                        listener.onClosed(webSocket, code, reason)
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        handle?.dispose()
                        listener.onFailure(webSocket, t, response)
                    }
                }
                socket = codexWs.newWebSocket(request, wrapped)
                handle = lifetime.invokeOnCompletion { socket.cancel() }
                if (!lifetime.isActive) socket.cancel()
                return socket
            }
        }
    }

    // The generation and the caller can both cancel an operation. Never return another owner's reply.
    private suspend fun <T> owned(write: Boolean = false, block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        lifetime.ensureActive()
        val task = scope.async { block() }
        return try {
            task.await().also { lifetime.ensureActive() }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (write) throw TransportFailure(Fault.UNRESOLVED)
            throw e
        } catch (_: JSONException) {
            throw TransportFailure(Fault.MALFORMED)
        } finally {
            task.cancel()
        }
    }

    private suspend fun <T> retryRead(block: suspend () -> T): T {
        var retries = 0
        while (true) {
            try {
                return block()
            } catch (e: TransportFailure) {
                if (e.fault != Fault.OFFLINE || retries >= 2) throw e
                delay(250L shl retries++)
            }
        }
    }

    private suspend fun get(client: OkHttpClient, path: String, operation: Operation): JSONObject =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(Request.Builder().url(route.bridge.newBuilder().addPathSegments(path).build()).build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(TransportFailure(Fault.OFFLINE))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use {
                            diagnostics.record(generation, operation, it.code)
                            requireSuccess(it)
                            val source = it.body.source()
                            if (source.request(8L * 1024 * 1024 + 1)) throw TransportFailure(Fault.MALFORMED)
                            val body = source.readUtf8().trimStart()
                            // The live Go ProjectsHandler writes the slice directly (nil becomes null).
                            when {
                                operation == Operation.PROJECTS && body.startsWith("[") ->
                                    JSONObject().put("projects", JSONArray(body))
                                operation == Operation.PROJECTS && body.trimEnd() == "null" ->
                                    JSONObject().put("projects", JSONArray())
                                else -> JSONObject(body)
                            }
                        }
                    } catch (e: Exception) {
                        val error = when (e) {
                            is TransportFailure -> e
                            is IOException -> TransportFailure(Fault.OFFLINE)
                            else -> TransportFailure(Fault.MALFORMED)
                        }
                        continuation.resumeWithException(error)
                        return
                    }
                    continuation.resume(result)
                }
            })
        }

    // One subscription per owner, even with multiple observers. Only a live subscriber starts the reader.
    private val events = callbackFlow {
        val request = Request.Builder().url(route.bridge.newBuilder().addPathSegments("api/opencode/x/event").build())
            .header("Accept", "text/event-stream").build()
        val call = stream.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(TransportFailure(Fault.OFFLINE))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        diagnostics.record(generation, Operation.EVENTS, it.code)
                        requireSuccess(it)
                        val source = it.body.source()
                        val data = StringBuilder()
                        while (lifetime.isActive && !call.isCanceled()) {
                            val line = source.readUtf8LineStrict(MAX_EVENT)
                            if (line.isEmpty() && data.isNotEmpty()) {
                                if (trySendBlocking(data.toString()).isFailure) return
                                data.setLength(0)
                            } else if (line.startsWith("data:")) {
                                if (data.isNotEmpty()) data.append('\n')
                                data.append(line.removePrefix("data:").removePrefix(" "))
                                if (data.length > MAX_EVENT) throw TransportFailure(Fault.MALFORMED)
                            }
                        }
                    }
                } catch (e: IOException) {
                    close(e as? TransportFailure ?: TransportFailure(Fault.OFFLINE))
                }
            }
        })
        awaitClose { call.cancel() }
    }.buffer(0).retryWhen { cause, attempt ->
        if ((cause as? TransportFailure)?.fault != Fault.OFFLINE || attempt >= 3) return@retryWhen false
        delay(1000L shl attempt.toInt())
        true
    }.map { Event(it, null) }.catch { emit(Event(null, (it as? TransportFailure)?.fault ?: Fault.OFFLINE)) }
        .buffer(0).shareIn(scope, SharingStarted.WhileSubscribed(), replay = 0)

    private class Event(val data: String?, val failure: Fault?)

    override fun openCodeEvents(): Flow<String> = channelFlow {
        val subscription = launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect {
                lifetime.ensureActive()
                it.failure?.let { fault -> throw TransportFailure(fault) }
                send(requireNotNull(it.data))
            }
        }
        val handle = lifetime.invokeOnCompletion { close() }
        awaitClose { handle.dispose(); subscription.cancel() }
    }.buffer(0)

    override fun close() {
        lifetime.cancel()
        hub.close()
        listOf(client, fast, ws).forEach {
            it.dispatcher.cancelAll()
            it.connectionPool.evictAll()
            it.dispatcher.executorService.shutdown()
        }
    }

    private companion object { const val MAX_EVENT = 8L * 1024 * 1024 }
}

internal fun httpFault(code: Int) = when (code) {
    401, 403 -> Fault.UNAUTHORIZED
    404, 426, 501 -> Fault.INCOMPATIBLE
    408, 502, 503, 504 -> Fault.OFFLINE
    else -> Fault.REJECTED
}

internal fun OkHttpClient.Builder.pin(authority: HttpUrl): OkHttpClient.Builder {
    if (authority.host == "localhost") dns { listOf(InetAddress.getLoopbackAddress()) }
    return addInterceptor { chain ->
        val url = chain.request().url
        if (url.scheme != authority.scheme || url.host != authority.host || url.port != authority.port) {
            throw TransportFailure(Fault.REJECTED)
        }
        chain.proceed(chain.request())
    }
}
