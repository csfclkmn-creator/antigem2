package ai.antigem.desktop.transport

import ai.antigem.data.remote.core.LocalDirectProxySelector
import ai.antigem.data.remote.core.TransportPolicy
import ai.antigem.desktop.profile.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.*
import okhttp3.Headers.Companion.headersOf
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit

internal class TransportTest {
    @get:Rule val temp = TemporaryFolder()
    private val bridge = MockWebServer()
    private val hub = MockWebServer()
    private val owner = fixture()
    private val endpoint = EndpointId.new()
    private val header = "x-agabcdef123456_9qx"
    private val vault = object : CredentialStore {
        override fun read(key: String) = Access.Ready("abcdef123456".encodeToByteArray())
        override fun write(key: String, bytes: ByteArray) = error("unexpected write")
        override fun remove(key: String) = error("unexpected removal")
    }
    private val prefs by lazy { Preferences(DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap())) }
    private val slot by lazy { DesktopTransport(DesktopProfiles(prefs) { vault }) }

    @get:Rule val name = org.junit.rules.TestName()

    @Before fun start() = runBlocking {
        bridge.start()
        if (name.methodName.startsWith("binary")) hub.protocols = listOf(Protocol.H2_PRIOR_KNOWLEDGE)
        hub.start()
        save(route())
    }

    @After fun stop() {
        slot.close()
        bridge.close()
        hub.close()
    }

    private suspend fun save(route: Route) {
        val value = ProfilePreferences(route.owner.host, route.endpoint, endpointFingerprint = route.fingerprint)
        assertTrue(prefs.profile(route.owner.host.profile).save(null, value) is Access.Ready)
    }

    private fun route(mode: HubMode = HubMode.HTTP2) = Route(owner, endpoint, bridge.url("/").toString(),
        hub.url("/").toString(), "fixture", mode)

    private fun status(version: String = "fixture") = MockResponse.Builder().body(
        """{"status":"ok","version":"$version","hub":{"status":"online","csrf_token":"fixture-csrf"}}"""
    ).build()

    private val monitor = CompletableDeferred<WebSocket>()
    private fun enqueueAttach() {
        bridge.enqueue(status())
        bridge.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { monitor.complete(webSocket) }
        }).build())
    }

    private suspend inline fun <reified T : Connection> await(): T =
        withTimeout(6000) { slot.state.filterIsInstance<T>().first() }

    private suspend fun attach(mode: HubMode = HubMode.HTTP2): OwnerService {
        enqueueAttach()
        slot.select(route(mode))
        return await<Connection.Attached>().service
    }

    private suspend fun expect(fault: Fault, call: suspend () -> Unit) {
        try {
            call()
            fail("expected $fault")
        } catch (e: TransportFailure) {
            assertEquals(fault, e.fault)
        }
    }

    @Test fun policiesAndAuthorityValidation() {
        assertEquals(500, TransportPolicy.fast(false).build().connectTimeoutMillis)
        assertEquals(10000, TransportPolicy.fast(true).build().readTimeoutMillis)
        assertEquals(15000, TransportPolicy.monitor(true).build().pingIntervalMillis)
        assertEquals(30000, TransportPolicy.bridge(false).build().writeTimeoutMillis)
        assertEquals(listOf(Proxy.NO_PROXY), LocalDirectProxySelector.select(URI("http://[::1]/")))
        assertEquals(listOf(Protocol.H2_PRIOR_KNOWLEDGE), TransportPolicy.hub(false, false).build().protocols)
        for (input in listOf("http://example.org", "http://user:pass@localhost", "https://example.org/?secret",
            "https://example.org/path", "http://192.168.1.1")) {
            assertThrows(IllegalArgumentException::class.java) { Route(owner, endpoint, input, input, "fixture") }
        }
    }

    @Test fun refusesAuthoritySubstitutionAndRedirects() = runBlocking {
        val other = hub.url("/").toString()
        slot.select(Route(owner, endpoint, other, other, "fixture"))
        assertEquals(Access.Problem.STALE, await<Connection.Blocked>().problem)
        bridge.enqueue(MockResponse.Builder().code(302).addHeader("Location", other).build())
        slot.select(route())
        assertEquals(Fault.REJECTED, await<Connection.Failed>().fault)
        assertEquals(0, hub.requestCount)
    }

    @Test fun expiryBadVersionAndMalformedStatusAreTerminal() = runBlocking {
        for ((response, fault) in listOf(
            MockResponse.Builder().code(401).build() to Fault.UNAUTHORIZED,
            status("older") to Fault.INCOMPATIBLE,
            MockResponse.Builder().body("{").build() to Fault.MALFORMED,
        )) {
            bridge.enqueue(response)
            slot.select(route())
            assertEquals(fault, await<Connection.Failed>().fault)
        }
        assertEquals(3, bridge.requestCount)
    }

    @Test fun attachRetryGzipAndDisconnect() = runBlocking {
        val service = attach()
        val status = bridge.takeRequest()
        assertEquals("/api/status", status.url.encodedPath)
        assertEquals("true", status.headers[header])
        assertNull(status.url.query)
        val ws = bridge.takeRequest()
        assertEquals("hub_csrf=1", ws.url.query)
        assertEquals("true", ws.headers[header])
        assertTrue(slot.diagnostics.snapshot().isEmpty())
        slot.diagnostics.enable(true)
        bridge.enqueue(MockResponse.Builder().code(503).build())
        val gzip = Buffer()
        GzipSink(gzip).buffer().use { it.writeUtf8("""{"projects":[{"name":"demo","path":"/private"}]}""") }
        bridge.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(gzip).build())
        assertEquals("demo", service.projects().single().name)
        assertEquals(listOf(503, 200), slot.diagnostics.snapshot().map { it.code })
        repeat(200) { slot.diagnostics.record(1, TransportDiagnostics.Operation.STATUS, it) }
        assertEquals(128, slot.diagnostics.snapshot().size)
        slot.diagnostics.enable(false)
        assertTrue(slot.diagnostics.snapshot().isEmpty())
        slot.close()
        assertEquals(Connection.Disconnected, slot.state.value)
        assertEquals(HubState.STOPPED, service.hubState.value)
    }

    @Test fun suspendOfflineResumeOnceAndRejectOldCalls() = runBlocking {
        val first = attach()
        slot.awake(false)
        slot.networkAvailable(false)
        slot.awake(true)
        assertEquals(Connection.Paused, slot.state.value)
        enqueueAttach()
        slot.networkAvailable(true)
        slot.networkAvailable(true)
        val second = await<Connection.Attached>().service
        assertTrue(first.generation < second.generation)
        try { first.projects(); fail() } catch (_: CancellationException) {}
        assertEquals(4, bridge.requestCount)
    }

    @Test fun statusUpdatesAndMalformedFrame() = runBlocking {
        val service = attach()
        withTimeout(5000) {
            monitor.await().send("""{"type":"hub_status","status":"stopped","csrf_token":"stale"}""")
            service.hubState.first { it == HubState.STOPPED }
            expect(Fault.HUB_NOT_READY) { service.signedIn() }
            monitor.await().send("""{"type":"hub_status","status":"online","csrfToken":"next"}""")
            service.hubState.first { it == HubState.READY }
            monitor.await().send("broken")
            assertEquals(Fault.MALFORMED, await<Connection.Failed>().fault)
        }
    }
    @Test fun binaryHubAuthAndExpiry() = runBlocking {
        val service = attach()
        fun grpc(status: String) = MockResponse.Builder()
            .addHeader("Content-Type", "application/grpc")
            .body(Buffer().writeByte(0).writeInt(0))
            .trailers(headersOf("grpc-status", status)).build()
        hub.enqueue(grpc("0"))
        assertFalse(service.signedIn())
        val request = hub.takeRequest()
        assertEquals("fixture-csrf", request.headers[header])
        assertTrue(request.url.encodedPath.endsWith("/GetAuthStatus"))
        hub.enqueue(grpc("16"))
        expect(Fault.HUB_AUTH) { service.signedIn() }
        assertEquals(HubState.TOKEN_REQUIRED, service.hubState.value)
        expect(Fault.HUB_NOT_READY) { service.signedIn() }
        assertEquals(2, hub.requestCount)
    }

    @Test fun websocketWireAndAmbiguousWriteAreNeverReplayed() = runBlocking {
        val received = mutableListOf<JSONObject>()
        hub.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = JSONObject(text)
                received.add(frame)
                val id = frame.getString("streamId")
                if (frame.getString("procedure").endsWith("/GetAuthStatus")) {
                    webSocket.send("""{"streamId":"$id","type":"data","payload":{"authResult":{"hasValidAuth":true}}}""")
                    webSocket.send("""{"streamId":"$id","type":"end","statusCode":200}""")
                } else webSocket.close(1000, "lost acknowledgement")
            }
        }).build())
        val service = attach(HubMode.WEBSOCKET)
        withTimeout(6000) {
            assertTrue(service.signedIn())
            expect(Fault.UNRESOLVED) { service.cancelInvocation("test-thread") }
        }
        assertEquals(2, received.size)
        assertEquals("fixture-csrf", received.first().getJSONObject("headers").getJSONArray(header).getString(0))
        val upgrade = hub.takeRequest()
        assertEquals("/connect-websocket", upgrade.url.encodedPath)
        assertNull(upgrade.headers[header])
        assertEquals(1, hub.requestCount)
    }

    @Test fun lateRejectionCannotClearNewToken() = runBlocking {
        val started = CompletableDeferred<Unit>()
        hub.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { started.complete(Unit) }
        }).build())
        val service = attach(HubMode.WEBSOCKET)
        withTimeout(6000) {
            val pending = async { runCatching { service.cancelInvocation("test-thread") } }
            started.await()
            monitor.await().send("""{"type":"hub_status","status":"online","csrf_token":"rotated"}""")
            assertEquals(Fault.UNRESOLVED, (pending.await().exceptionOrNull() as TransportFailure).fault)
            assertEquals(HubState.READY, service.hubState.value)
            assertEquals(1, hub.requestCount)
        }
    }

    @Test fun switchDuringSseEndsCollectorsAndDropsLateEvents() = runBlocking {
        val old = attach()
        val first = "data: first\ndata: line\n\n"
        bridge.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream")
            .body(first + "data: late\n\n").throttleBody(first.length.toLong(), 1, TimeUnit.SECONDS).build())
        val seen = mutableListOf<String>()
        val arrived = CompletableDeferred<Unit>()
        withTimeout(6000) {
            val collector = launch { old.openCodeEvents().collect { seen.add(it); arrived.complete(Unit) } }
            arrived.await()
            val replacement = Route(fixture(), EndpointId.new(), bridge.url("/").toString(),
                hub.url("/").toString(), "fixture")
            save(replacement)
            enqueueAttach()
            slot.select(replacement)
            assertEquals(replacement.owner, await<Connection.Attached>().service.owner)
            collector.join()
            assertEquals(listOf("first\nline"), seen)
            assertEquals(5, bridge.requestCount)
        }
    }

    @Test fun monitorReconnectsOncePerGeneration() = runBlocking {
        val old = attach()
        enqueueAttach()
        monitor.await().close(1000, "restart")
        withTimeout(6000) {
            val next = slot.state.filterIsInstance<Connection.Attached>().first { it.service.generation != old.generation }
            assertEquals(old.generation + 1, next.service.generation)
        }
        assertEquals(4, bridge.requestCount)
    }
    @Test fun sseReattachesOnceAfterMonitorReconnect() = runBlocking {
        attach()
        fun event(value: String) = MockResponse.Builder().addHeader("Content-Type", "text/event-stream")
            .body("data: $value\n\n").build()
        bridge.enqueue(event("before"))
        enqueueAttach()
        bridge.enqueue(event("after"))
        withTimeout(6000) {
            val seen = slot.eventsFor(route()).onEach {
                if (it == "before") monitor.await().close(1000, "restart")
            }.take(2).toList()
            assertEquals(listOf("before", "after"), seen)
            assertEquals(6, bridge.requestCount)
        }
    }

    @Test fun websocketUpgradeCompatibilityFailureIsTerminalForTheRead() = runBlocking {
        hub.enqueue(MockResponse.Builder().code(404).build())
        val service = attach(HubMode.WEBSOCKET)
        expect(Fault.INCOMPATIBLE) { service.signedIn() }
        assertEquals(1, hub.requestCount)
    }
    @Test fun accountChangeRequiresExplicitReselection() = runBlocking {
        attach()
        monitor.await().send("""{"type":"agy_account_changed"}""")
        assertEquals(Fault.ACCOUNT_CHANGED, await<Connection.Failed>().fault)
        slot.awake(false)
        slot.awake(true)
        assertEquals(Connection.Disconnected, slot.state.value)
        assertEquals(2, bridge.requestCount)
    }

    @Test fun revokedBridgeCredentialStopsExistingGeneration() = runBlocking {
        val service = attach()
        bridge.enqueue(MockResponse.Builder().code(401).build())
        try {
            service.projects()
            fail()
        } catch (failure: TransportFailure) {
            assertEquals(Fault.UNAUTHORIZED, failure.fault)
        } catch (_: CancellationException) {
            // The monitor can close the owning scope before the HTTP callback returns.
            currentCoroutineContext().ensureActive()
        }
        assertEquals(Fault.UNAUTHORIZED, await<Connection.Failed>().fault)
        assertEquals(HubState.STOPPED, service.hubState.value)
        slot.networkAvailable(false)
        slot.networkAvailable(true)
        assertEquals(Connection.Disconnected, slot.state.value)
        assertEquals(3, bridge.requestCount)
    }
}
