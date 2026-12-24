package ai.antigem.desktop.shell

import ai.antigem.desktop.compatibleVersion
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.transport.*
import ai.antigem.domain.model.AgentKind
import java.awt.Rectangle
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

internal class WorkspaceTest {
    @get:Rule val temp = TemporaryFolder()
    private val bridge = MockWebServer()
    private val hub = MockWebServer()
    private val roots by lazy { DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap()) }
    private val prefs by lazy { Preferences(roots) }
    private val tokens = mutableMapOf<String, ByteArray>()
    private var locked = false
    private val vault = object : CredentialStore {
        override fun read(key: String): Access<ByteArray> = when {
            locked -> Access.Problem.LOCKED
            else -> tokens[key]?.let { Access.Ready(it.copyOf()) } ?: Access.Problem.CREDENTIAL_MISSING
        }
        override fun write(key: String, bytes: ByteArray): Access<Unit> {
            tokens[key] = bytes.copyOf()
            return Access.Ready(Unit)
        }
        override fun remove(key: String) = error("unexpected sign-out")
    }
    private val profiles by lazy { DesktopProfiles(prefs) { vault } }
    private fun token() = "abcdef123456".encodeToByteArray()
    private fun CoroutineScope.window() = WorkspaceController(this, roots, profiles, "fixture")
    private fun local() = AttachTarget.Local(ProfileId.new(), bridge.port, hub.port, true, HubMode.WEBSOCKET)

    @Before fun open() { bridge.start(); hub.start() }
    @After fun finish() { bridge.close(); hub.close() }

    private fun json(body: String) = MockResponse.Builder().body(body).build()

    private fun monitor(online: Boolean = false): CompletableDeferred<Unit> {
        val gone = CompletableDeferred<Unit>()
        val state = if (online) "online" else "stopped"
        bridge.enqueue(json("""{"status":"ok","version":"fixture","hub":{"status":"$state","csrf_token":"private"}}"""))
        bridge.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { gone.complete(Unit) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { gone.complete(Unit) }
        }).build())
        return gone
    }

    private suspend fun WorkspaceController.await(condition: (WorkspaceState) -> Boolean) =
        withTimeout(9000) { state.first(condition) }

    @Test fun goHandlersRejectWrongTokenAndSurviveClientExit() = runBlocking {
        val binary = System.getenv("DL03_GO_TEST")
        Assume.assumeNotNull(binary)
        val fixture = ProcessBuilder(binary, "-test.run=^TestDesktopHTTPFixture$").apply {
            environment()["ANTIGEM_TEST_HTTP_PIPE"] = "1"
        }.start()
        try {
            val pipe = java.io.DataInputStream(fixture.inputStream)
            val target = AttachTarget.Local(ProfileId.new(), pipe.readUnsignedShort(), 1235, create = true)
            val correct = ByteArray(12).also(pipe::readFully)
            val wrong = correct.copyOf().also { it[0] = if (it[0] == 48.toByte()) 49 else 48 }
            window().use { shell ->
                shell.attach(target, wrong)
                val refused = shell.await { !it.loading }
                assertEquals(Issue.UNAUTHORIZED, refused.issue)
                val saved = refused.target as AttachTarget.Local
                shell.attach(saved, correct)
                assertEquals(HubState.STOPPED, shell.await { it.attached }.hub)
                shell.check(AgentKind.CODEX)
                assertEquals(Availability.UNAVAILABLE, shell.await { it.checking == null }.agents[AgentKind.CODEX])
                window().use { other ->
                    other.attach(saved)
                    other.await { it.attached }
                    shell.disconnect()
                    shell.close()
                    other.check()
                    assertEquals(listOf("example"), other.await { !it.listing }.projects)
                }
                assertTrue(fixture.isAlive)
            }
        } finally {
            fixture.outputStream.close()
            if (!fixture.waitFor(5, TimeUnit.SECONDS)) fixture.destroyForcibly()
            assertEquals(0, fixture.waitFor())
        }
    }

    @Test fun signedInAgentAndRawProjectListAreIndependent() = runBlocking {
        window().use { shell ->
            val gone = monitor(true)
            hub.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val id = JSONObject(text).getString("streamId")
                    webSocket.send("""{"streamId":"$id","type":"data","payload":{"authResult":{"hasValidAuth":true}}}""")
                    webSocket.send("""{"streamId":"$id","type":"end","statusCode":200}""")
                }
            }).build())
            val secret = token()
            shell.attach(local(), secret)
            val state = shell.await { it.auth == Authentication.SIGNED_IN }
            assertTrue(secret.all { it == 0.toByte() })
            assertEquals(HubState.READY, state.hub)
            assertTrue(state.agents.isEmpty())
            bridge.enqueue(json("""{"success":true,"installed":true,"running":false,"logs":["private"]}"""))
            shell.check(AgentKind.CODEX)
            assertEquals(Availability.INSTALLED, shell.await { it.checking == null }.agents[AgentKind.CODEX])
            bridge.enqueue(json("""{"success":true,"installed":false}"""))
            shell.check(AgentKind.CLAUDE)
            assertEquals(Availability.MISSING, shell.await { it.checking == null }.agents[AgentKind.CLAUDE])
            bridge.enqueue(json("""[{"name":"demo","path":"/private"}]"""))
            shell.check()
            val result = shell.await { !it.listing }
            assertEquals(listOf("demo"), result.projects)
            assertFalse(result.toString().contains("private"))
            assertFalse(result.toString().contains(token().decodeToString()))
            assertEquals(listOf("/api/status", "/ws", "/api/codex/status", "/api/claude/status", "/api/projects"),
                List(5) { bridge.takeRequest().url.encodedPath })
            shell.disconnect()
            withTimeout(3000) { gone.await() }
            assertEquals(WorkspaceState(), shell.state.value)
        }
    }

    @Test fun reportedPortConflictNeverForwardsCredentials() = runBlocking {
        window().use { shell ->
            bridge.enqueue(json("""{"version":"fixture","status":"ok","hub":{"port":"0","status":"online","csrf_token":"private"}}"""))
            shell.attach(local(), token())
            shell.await { it.issue == Issue.RESPONSE }
            assertEquals(0, hub.requestCount)
            assertEquals(1, bridge.requestCount)
        }
    }

    @Test fun readyHubRotationRechecksAuthAndClearsStaleSignIn() = runBlocking {
        window().use { shell ->
            val socket = CompletableDeferred<WebSocket>()
            bridge.enqueue(json("""{"version":"fixture","status":"ok","hub":{"status":"online","csrf_token":"one"}}"""))
            bridge.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { socket.complete(webSocket) }
            }).build())
            for (valid in listOf(true, false)) {
                hub.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val id = JSONObject(text).getString("streamId")
                        webSocket.send("""{"streamId":"$id","type":"data","payload":{"authResult":{"hasValidAuth":$valid}}}""")
                        webSocket.send("""{"streamId":"$id","type":"end","statusCode":200}""")
                    }
                }).build())
            }
            shell.attach(local(), token())
            shell.await { it.auth == Authentication.SIGNED_IN }
            socket.await().send("""{"type":"hub_status","status":"online","csrf_token":"two"}""")
            shell.await { it.auth == Authentication.SIGNED_OUT }
            socket.await().send("""{"type":"hub_status","status":"stopped"}""")
            assertEquals(Authentication.UNKNOWN, shell.await { it.hub == HubState.STOPPED }.auth)
            assertEquals(2, hub.requestCount)
        }
    }

    @Test fun restartDoesNotDialOrSubstituteAnEndpoint() = runBlocking {
        val target = local()
        window().use { shell ->
            monitor()
            shell.attach(target, token())
            val connected = shell.await { it.attached }
            assertEquals(HubState.STOPPED, connected.hub)
            assertEquals(Authentication.UNKNOWN, connected.auth)
            assertEquals(0, hub.requestCount)
        }
        window().use { shell ->
            val saved = target.copy(create = false)
            assertEquals(WorkspaceState(), shell.state.value)
            locked = true
            shell.attach(saved)
            shell.await { it.issue == Issue.LOCKED }
            locked = false
            shell.attach(saved.copy(bridge = hub.port, hub = bridge.port))
            shell.await { it.issue == Issue.CHANGED }
            shell.attach(saved.copy(profile = ProfileId.new()))
            shell.await { it.issue == Issue.MISSING }
            assertEquals(2, bridge.requestCount)
            assertEquals(0, hub.requestCount)
            monitor()
            shell.attach(saved)
            shell.await { it.attached }
            tokens.clear()
            shell.attach(saved)
            shell.await { it.issue == Issue.CREDENTIAL }
            assertEquals(4, bridge.requestCount)
        }
    }

    @Test fun refusedIncompatibleOfflineAndRetry() = runBlocking {
        window().use { shell ->
            val target = local()
            bridge.enqueue(MockResponse.Builder().code(401).body("abcdef123456").build())
            shell.attach(target, token())
            val refused = shell.await { it.issue == Issue.UNAUTHORIZED }
            assertFalse(refused.toString().contains("abcdef123456"))
            val retry = target.copy(create = false)
            bridge.enqueue(json("""{"status":"ok","version":"older"}"""))
            shell.attach(retry)
            shell.await { it.issue == Issue.INCOMPATIBLE }
            repeat(4) { bridge.enqueue(MockResponse.Builder().code(503).build()) }
            shell.attach(retry)
            shell.await { it.issue == Issue.OFFLINE }
            monitor()
            shell.attach(retry)
            shell.await { it.attached }
            assertEquals(8, bridge.requestCount)
        }
    }

    @Test fun switchAndCancelDuringReadLeaveSiblingAlive() = runBlocking {
        window().use { first ->
            window().use { sibling ->
                val target = local()
                val firstGone = monitor()
                first.attach(target, token())
                first.await { it.attached }
                val otherGone = monitor()
                sibling.attach(target.copy(create = false))
                sibling.await { it.attached }
                bridge.enqueue(MockResponse.Builder().body("[]").bodyDelay(5, TimeUnit.SECONDS).build())
                first.check()
                withContext(Dispatchers.IO) { repeat(5) { assertNotNull(bridge.takeRequest(2, TimeUnit.SECONDS)) } }
                val second = local()
                monitor()
                first.attach(second, token())
                assertEquals(second.profile, first.await { it.attached }.target?.profile)
                withTimeout(3000) { firstGone.await() }
                assertNull(first.state.value.projects)
                first.close()
                assertFalse(otherGone.isCompleted)
                bridge.enqueue(json("null"))
                sibling.check()
                assertEquals(emptyList<String>(), sibling.await { !it.listing }.projects)
                assertEquals(8, bridge.requestCount)
                assertEquals(listOf("/api/status", "/ws", "/api/projects"), List(3) { bridge.takeRequest().url.encodedPath })
            }
        }
    }

    @Test fun switchedVaultPromptCannotOpenThePreviousEndpoint() = runBlocking {
        val original = local()
        window().use { shell ->
            monitor()
            shell.attach(original, token())
            shell.await { it.attached }
        }
        val pending = CompletableDeferred<Unit>()
        val resume = java.util.concurrent.CountDownLatch(1)
        val borrowed = token()
        val delayed = object : CredentialStore by vault {
            override fun read(key: String): Access<ByteArray> {
                pending.complete(Unit)
                check(resume.await(5, TimeUnit.SECONDS))
                return Access.Ready(borrowed)
            }
        }
        val late = DesktopProfiles(prefs) { delayed }
        WorkspaceController(this, roots, late, "fixture").use { shell ->
            shell.attach(original.copy(create = false))
            withTimeout(3000) { pending.await() }
            shell.attach(original.copy(create = false, profile = ProfileId.new()))
            shell.await { it.issue == Issue.MISSING }
            resume.countDown()
            withTimeout(3000) { while (borrowed.any { it != 0.toByte() }) delay(10) }
            assertEquals(Issue.MISSING, shell.state.value.issue)
            assertEquals(2, bridge.requestCount)
        }
    }

    @Test fun cancelLoadingAndQuitRejectLateWork() = runBlocking {
        val shell = window()
        bridge.enqueue(MockResponse.Builder().body("{}").bodyDelay(2, TimeUnit.SECONDS).build())
        shell.attach(local(), token())
        withTimeout(3000) { withContext(Dispatchers.IO) { bridge.takeRequest() } }
        shell.disconnect()
        assertEquals(WorkspaceState(), shell.state.value)
        shell.close()
        val secret = token()
        shell.attach(local(), secret)
        assertTrue(secret.all { it == 0.toByte() })
        assertEquals(1, bridge.requestCount)
    }

    @Test fun clampingAndPersistenceUseOnlyIdsAndBounds() = runBlocking {
        assertTrue(compatibleVersion().isNotBlank())
        val left = Rectangle(-1600, 20, 1600, 880)
        val right = Rectangle(0, 0, 1920, 1040)
        val saved = Placement(-1700, 600, 900, 700, ProfileId.new(), EndpointId.new())
        assertEquals(saved.copy(x = -1600, y = 200), saved.clamp(listOf(right, left)))
        assertEquals(saved.copy(x = 510, y = 170), saved.clamp(listOf(right)))
        assertEquals(Placement(0, 0, 320, 240), Placement.initial().clamp(listOf(Rectangle(320, 240))))
        val file = prefs.window(Placement.serializer())
        assertTrue(file.save(null, saved) is Access.Ready)
        assertEquals(Access.Problem.STALE, file.save(null, saved))
        assertEquals(saved, (Preferences(roots).window(Placement.serializer()).read() as Access.Ready).value.preferences)
    }
}
