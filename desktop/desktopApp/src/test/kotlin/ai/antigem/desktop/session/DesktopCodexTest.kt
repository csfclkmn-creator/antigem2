package ai.antigem.desktop.session

import ai.antigem.data.agent.codex.*
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.agent.queue.QueuePause
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.transport.*
import ai.antigem.desktop.shell.ComposerPanel
import ai.antigem.desktop.shell.ApprovalsPanel
import ai.antigem.desktop.shell.QuestionCard
import ai.antigem.desktop.shell.QuestionDraft
import ai.antigem.i18n.L
import androidx.compose.foundation.layout.Column
import ai.antigem.desktop.theme.DesktopTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolType
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal class DesktopCodexTest {
    @get:Rule val temp = TemporaryFolder()
    private val bridge = MockWebServer()
    private val hub = MockWebServer()
    private val roots by lazy { DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap()) }
    private val prefs by lazy { Preferences(roots) }
    private val tokens = mutableMapOf<String, ByteArray>()
    private val vault = object : CredentialStore {
        override fun read(key: String) = tokens[key]?.let { Access.Ready(it.copyOf()) } ?: Access.Problem.CREDENTIAL_MISSING
        override fun write(key: String, bytes: ByteArray): Access<Unit> {
            tokens[key] = bytes.copyOf()
            return Access.Ready(Unit)
        }
        override fun remove(key: String) = Access.Ready(Unit)
    }
    private val profiles by lazy { DesktopProfiles(prefs) { vault } }
    private val uiDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val workerDispatcher = Dispatchers.Default.limitedParallelism(1)

    private class FakeCodexDispatcher : Dispatcher() {
        @Volatile var statusCode = 200
        @Volatile var statusBody = """{"success":true,"installed":true,"running":true,"version":"0.167"}"""
        @Volatile var providersBody = """{"success":true,"providers":[]}"""
        @Volatile var projectsBody = """[{"name":"demo","path":"/workspace/demo"}]"""
        @Volatile var rpcHandler: (String, JsonObject, Boolean) -> MockResponse = { method, _, _ -> defaultRpc(method) }
        @Volatile var replyHandler: (String, JsonObject) -> MockResponse = { _, _ -> json("""{"success":true}""") }
        @Volatile var turnsMetaHandler: (String) -> MockResponse = { _ -> json("""{"success":true,"turns":{}}""") }
        val uploads = CopyOnWriteArrayList<JsonObject>()
        @Volatile var acceptUploads = false
        val rpcCalls = CopyOnWriteArrayList<Pair<String, JsonObject>>()
        val replyCalls = CopyOnWriteArrayList<Pair<String, JsonObject>>()
        val codexSockets = CopyOnWriteArrayList<WebSocket>()
        @Volatile var wsOpenLatch = CountDownLatch(1)
        @Volatile var nextSeq = 1L

        private fun json(body: String, code: Int = 200) = MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()

        fun defaultRpc(method: String): MockResponse = when (method) {
            "account/read" -> json("""{"success":true,"result":{"account":{"type":"chatgpt","email":"dev@example.com","planType":"plus"},"requiresOpenaiAuth":true}}""")
            "account/rateLimits/read" -> json("""{"success":true,"result":{"rateLimits":{}}}""")
            "model/list" -> json(
                """{"success":true,"result":{"data":[""" +
                    """{"id":"gpt-6-luna","displayName":"GPT-6 Luna","isDefault":true,"supportedReasoningEfforts":[{"reasoningEffort":"low"},{"reasoningEffort":"medium"},{"reasoningEffort":"high"}],"defaultReasoningEffort":"medium"}""" +
                    """]}}"""
            )
            "skills/list" -> json("""{"success":true,"result":{"data":[]}}""")
            "thread/list" -> json("""{"success":true,"result":{"data":[]}}""")
            "thread/queue/list" -> json("""{"success":true,"result":{"data":[]}}""")
            "config/read" -> json("""{"success":true,"result":{"config":{"mcp_servers":{}}}}""")
            "thread/unsubscribe" -> json("""{"success":true,"result":{}}""")
            else -> json("""{"success":true,"result":{}}""")
        }

        fun sendCodexLine(dataJson: String, key: String? = null) {
            val seq = nextSeq++
            val keyField = if (key != null) ""","key":"$key"""" else ""
            val frame = """{"type":"bridge_line","seq":$seq$keyField,"data":$dataJson}"""
            codexSockets.forEach { it.send(frame) }
        }

        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            if (path == "/api/status") {
                return json("""{"status":"ok","version":"fixture","hub":{"status":"stopped"}}""")
            }
            if (path == "/ws") {
                return MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
                }).build()
            }
            if (path == "/api/upload") {
                uploads.add(CodexJson.parseToJsonElement(request.body!!.utf8()).jsonObject)
                return if (acceptUploads) json("""{"path":"/uploads/second.txt"}""") else json("{}", 500)
            }
            if (path == "/api/projects") return json(projectsBody)
            if (path == "/api/codex/status") return MockResponse.Builder().code(statusCode).body(statusBody).build()
            if (path == "/api/codex/providers") return json(providersBody)
            if (path == "/api/codex/turns-meta") {
                val thread = request.url.queryParameter("thread").orEmpty()
                return turnsMetaHandler(thread)
            }
            if (path == "/api/codex/ws") {
                if (statusCode == 503 && statusBody.contains("\"disabled\":true")) {
                    return MockResponse.Builder().code(503).body(statusBody).build()
                }
                if (statusCode == 404) return MockResponse.Builder().code(404).body("not found").build()
                return MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        codexSockets.add(webSocket)
                        webSocket.send("""{"type":"bridge_state","event":"attached","state":{"running":true,"generation":1,"buffer_start":0,"next_seq":$nextSeq,"pending":[]}}""")
                        wsOpenLatch.countDown()
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { codexSockets.remove(webSocket) }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { codexSockets.remove(webSocket) }
                }).build()
            }
            if (path == "/api/codex/rpc") {
                val bodyText = request.body?.utf8().orEmpty()
                val reqObj = CodexJson.parseToJsonElement(bodyText).obj() ?: JsonObject(emptyMap())
                val method = reqObj.str("method").orEmpty()
                val params = reqObj["params"].obj() ?: JsonObject(emptyMap())
                val preview = request.url.queryParameter("preview") == "1"
                rpcCalls.add(method to params)
                return rpcHandler(method, params, preview)
            }
            if (path.startsWith("/api/codex/requests/") && path.endsWith("/reply")) {
                val key = path.removePrefix("/api/codex/requests/").removeSuffix("/reply")
                val bodyText = request.body?.utf8().orEmpty()
                val reqObj = CodexJson.parseToJsonElement(bodyText).obj() ?: JsonObject(emptyMap())
                replyCalls.add(key to reqObj)
                return replyHandler(key, reqObj)
            }
            return MockResponse.Builder().code(404).body("not found").build()
        }
    }

    private lateinit var dispatcher: FakeCodexDispatcher

    @Before fun open() {
        DesktopCodexRegistration.enabled = true
        dispatcher = FakeCodexDispatcher()
        bridge.dispatcher = dispatcher
        bridge.start()
        hub.start()
    }

    @After fun finish() {
        DesktopCodexRegistration.enabled = true
        bridge.close()
        hub.close()
    }

    private suspend fun attachLocal(profileId: ProfileId = ProfileId.new(), create: Boolean = true): Pair<DesktopTransport, Route> {
        val owner = SessionOwner(
            ProfileOwner(profileId, InstallationId("install-1"), EnvironmentId("desktop-loopback")),
            Workspace.Projectless, Account.SignedOut, AgentKind.AGY, AgentId("agy"),
        )
        val file = prefs.profile(ProfileRef(profileId))
        val existing = (file.read() as? Access.Ready)?.value?.preferences
        val endpoint = existing?.endpoint ?: EndpointId.new()
        val route = Route(owner, endpoint, "http://127.0.0.1:${bridge.port}", "http://127.0.0.1:${hub.port}", "fixture")
        if (create && existing == null) {
            assertTrue(file.save(null, ProfilePreferences(owner.host, endpoint, endpointFingerprint = route.fingerprint)) is Access.Ready)
            assertTrue(profiles.saveBridgeToken(owner, endpoint, "abcdef123456".encodeToByteArray()) is Access.Ready)
        }
        val transport = DesktopTransport(profiles)
        transport.select(route)
        withTimeout(5_000) { transport.state.first { it is Connection.Attached } }
        return transport to route
    }

    private fun CoroutineScope.controller() =
        DesktopCodexController(this, roots, prefs, uiDispatcher, Dispatchers.IO, workerDispatcher)

    private suspend fun DesktopCodexController.await(cond: (DesktopCodexSnapshot) -> Boolean): DesktopCodexSnapshot =
        withTimeout(8_000) { state.first(cond) }

    @Test fun endToEndNewThreadStreamStopAndReopenWithoutDuplicates() = runBlocking {
        val profileId = ProfileId.new()
        val storedTurns = mutableListOf<JsonObject>()
        val turnStarted = CompletableDeferred<Unit>()
        var capturedClientId = ""
        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/start" -> {
                    assertEquals("/workspace/demo", params.str("cwd"))
                    assertEquals("untrusted", params.str("approvalPolicy"))
                    assertEquals("workspace-write", params.str("sandbox"))
                    MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"thread-1"}}}""").build()
                }
                "turn/start" -> {
                    assertEquals("thread-1", params.str("threadId"))
                    assertEquals("high", params.str("effort"))
                    assertEquals("untrusted", params.str("approvalPolicy"))
                    capturedClientId = params.str("clientUserMessageId").orEmpty()
                    assertTrue(capturedClientId.startsWith("agm_"))
                    val prompt = params["input"]!!.jsonArray.first().obj().str("text").orEmpty()
                    storedTurns.clear()
                    storedTurns += CodexJson.parseToJsonElement(
                        """{"id":"turn-1","status":"interrupted","items":[""" +
                            """{"id":"u1","type":"userMessage","clientId":"$capturedClientId","content":[{"type":"text","text":${JsonPrimitive(prompt)}}]},""" +
                            """{"id":"a1","type":"agentMessage","text":"Partial reply"}""" +
                            """]}"""
                    ).jsonObject
                    turnStarted.complete(Unit)
                    MockResponse.Builder().body("""{"success":true,"result":{"turn":{"id":"turn-1"}}}""").build()
                }
                "turn/interrupt" -> {
                    assertEquals("thread-1", params.str("threadId"))
                    assertEquals("turn-1", params.str("turnId"))
                    MockResponse.Builder().body("""{"success":true,"result":{}}""").build()
                }
                "thread/list" -> {
                    val data = if (storedTurns.isEmpty() || params["archived"]?.toString() == "true") "[]" else
                        """[{"id":"thread-1","name":"First chat","cwd":"/workspace/demo","model":"gpt-6-luna","createdAt":100,"updatedAt":200,"status":{"type":"idle"}}]"""
                    MockResponse.Builder().body("""{"success":true,"result":{"data":$data}}""").build()
                }
                "thread/read" -> MockResponse.Builder()
                    .body("""{"success":true,"result":{"thread":{"id":"thread-1","model":"gpt-6-luna","reasoningEffort":"high","status":{"type":"idle"}}}}""")
                    .build()
                "thread/turns/list" -> MockResponse.Builder()
                    .body("""{"success":true,"result":{"data":${JsonArray(storedTurns.asReversed())}}}""")
                    .build()
                else -> dispatcher.defaultRpc(method)
            }
        }
        dispatcher.turnsMetaHandler = {
            MockResponse.Builder().body(
                """{"success":true,"turns":{"turn-1":{"model":"gpt-6-luna","effort":"high","duration_ms":420,"usage":{"input_tokens":100,"cached_input_tokens":20,"output_tokens":35,"total_tokens":135}}}}"""
            ).build()
        }

        val (transport, _) = attachLocal(profileId, create = true)
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            val workspace = Project("demo", "/workspace/demo")
            controller().use { codex ->
                codex.open(attached, transport.state, workspace)
                codex.await { it.sessionReady && it.availableModels.isNotEmpty() }
                assertTrue(dispatcher.wsOpenLatch.await(5, TimeUnit.SECONDS))
                codex.selectEffort("high")
                codex.setPermissionMode(CodexPolicy.MODE_ASK)
                codex.await { it.effort == "high" && it.permissionMode == CodexPolicy.MODE_ASK }
                assertTrue(codex.flushPrefs())

                codex.newChat()
                codex.await { it.currentConversation?.id?.startsWith("codex-new-") == true }
                codex.editDraft("Hello Codex")
                codex.await { it.editor?.message?.text == "Hello Codex" }
                codex.sendDraft()
                val adopted = codex.await { it.currentConversation?.id == "thread-1" && it.messages.isNotEmpty() }
                assertEquals("Hello Codex", adopted.messages.single().content)
                assertEquals("thread-1", adopted.messages.single().conversationId)
                withTimeout(5_000) { turnStarted.await() }

                dispatcher.sendCodexLine("""{"method":"turn/started","params":{"threadId":"thread-1","turn":{"id":"turn-1","status":"inProgress"}}}""")
                dispatcher.sendCodexLine("""{"method":"item/started","params":{"threadId":"thread-1","turnId":"turn-1","item":{"id":"u1","type":"userMessage","clientId":"$capturedClientId","content":[{"type":"text","text":"Hello Codex"}]}}}""")
                dispatcher.sendCodexLine("""{"method":"item/reasoning/summaryTextDelta","params":{"threadId":"thread-1","turnId":"turn-1","itemId":"r1","summaryIndex":0,"delta":"Thinking..."}}""")
                dispatcher.sendCodexLine("""{"method":"item/agentMessage/delta","params":{"threadId":"thread-1","turnId":"turn-1","itemId":"a1","delta":"Partial reply"}}""")

                val streaming = codex.await { snap ->
                    snap.isStreaming && snap.messages.any { it.role == MessageRole.ASSISTANT && it.content.contains("Partial reply") }
                }
                assertTrue(streaming.messages.any { it.thoughtText?.contains("Thinking...") == true })

                codex.stop()
                withTimeout(5_000) {
                    while (dispatcher.rpcCalls.none { it.first == "turn/interrupt" }) delay(20)
                }
                dispatcher.sendCodexLine("""{"method":"turn/completed","params":{"threadId":"thread-1","turn":{"id":"turn-1","status":"interrupted"}}}""")
                codex.await { !it.isStreaming }
            }

            // Reopen the same profile/workspace and confirm no duplicate turns + persisted preferences.
            dispatcher.wsOpenLatch = CountDownLatch(1)
            controller().use { reopened ->
                reopened.open(attached, transport.state, workspace)
                val loaded = reopened.await { snap ->
                    snap.sessionReady && snap.currentConversation?.id == "thread-1" && snap.messages.size == 2
                }
                assertEquals(CodexPolicy.MODE_ASK, loaded.permissionMode)
                assertEquals("high", loaded.effort)
                assertEquals(1, loaded.messages.count { it.role == MessageRole.USER })
                assertEquals(1, loaded.messages.count { it.role == MessageRole.ASSISTANT })
                assertEquals("Partial reply", loaded.messages.last().content)
                assertEquals(135, loaded.messages.last().tokenUsage?.totalTokens)
            }
        } finally {
            transport.close()
        }
    }

    @Test fun pagedTurnsToolHistoryDetailPreviewAndEffortHelpers() = runBlocking {
        // Shared reasoning effort regressions on desktop JVM
        val collab = CodexChatBackend.buildCollaborationMode("@custom/gpt-6.2-sol", "medium", planMode = false)
        assertEquals(JsonPrimitive("default"), collab["mode"])
        assertEquals(JsonPrimitive("medium"), collab["settings"]!!.jsonObject["reasoning_effort"])
        assertEquals("low", CodexChatBackend.pickTitleEffort("gpt-5.6-luna", emptyList()))
        assertEquals("low", CodexChatBackend.pickTitleEffort("@p/gpt-6.2-sol", listOf("low", "medium", "high")))

        val bigFiller = "x".repeat(420_000)
        val previewPage = """{"success":true,"result":{"nextCursor":"page-2","data":[""" +
            """{"id":"turn-2","status":"completed","items":[""" +
            """{"id":"u2","type":"userMessage","content":[{"type":"text","text":"Check tools"}]},""" +
            """{"id":"cmd1","type":"commandExecution","command":"/bin/bash -lc \"ls -la\"","status":"completed","exitCode":0,"aggregatedOutput":"preview...","antigem_full_size":9999},""" +
            """{"id":"fc1","type":"fileChange","status":"completed","changes":[{"path":"/workspace/demo/App.kt","kind":{"type":"update"},"diff":"@@ -1 +1 @@\n-old\n+new"}]},""" +
            """{"id":"mcp1","type":"mcpToolCall","server":"notes","tool":"list","status":"completed","result":{"content":[{"type":"text","text":"ok"}]}},""" +
            """{"id":"ws1","type":"webSearch","query":"kotlin compose"},""" +
            """{"id":"a2","type":"agentMessage","text":${JsonPrimitive("Done $bigFiller")}}""" +
            """]}]}}"""
        val olderPage = """{"success":true,"result":{"data":[""" +
            """{"id":"turn-1","status":"completed","items":[""" +
            """{"id":"u1","type":"userMessage","content":[{"type":"text","text":"Older question"}]},""" +
            """{"id":"a1","type":"agentMessage","text":"Older answer"}""" +
            """]}]}}"""
        val fullItemPage = """{"success":true,"result":{"data":[""" +
            """{"item":{"id":"cmd1","type":"commandExecution","command":"/bin/bash -lc \"ls -la\"","status":"completed","exitCode":0,"aggregatedOutput":"FULL OUTPUT LINE 1\nFULL OUTPUT LINE 2"}}""" +
            """]}}"""

        var previewFlagSeen = false
        dispatcher.rpcHandler = { method, params, preview ->
            when (method) {
                "thread/list" -> if (params["archived"]?.toString() == "true") {
                    MockResponse.Builder().body("""{"success":true,"result":{"data":[]}}""").build()
                } else {
                    MockResponse.Builder().body("""{"success":true,"result":{"data":[{"id":"thread-tools","name":"Tools","createdAt":10,"updatedAt":20,"status":{"type":"idle"}}]}}""").build()
                }
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"thread-tools","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                "thread/turns/list" -> {
                    if (preview) previewFlagSeen = true
                    val cursor = params.str("cursor")
                    MockResponse.Builder().body(if (cursor == null) previewPage else olderPage).build()
                }
                "thread/items/list" -> MockResponse.Builder().body(fullItemPage).build()
                else -> dispatcher.defaultRpc(method)
            }
        }

        val (transport, _) = attachLocal()
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(attached, transport.state)
                codex.await { it.sessionReady }
                codex.selectConversation("thread-tools")
                val loaded = codex.await { it.currentConversation?.id == "thread-tools" && it.messages.size == 2 && !it.isLoadingConversation }
                assertTrue("history load uses ?preview=1", previewFlagSeen)
                assertTrue("older turns remain paged", loaded.hasOlderHistory)
                val tools = loaded.messages.last().toolCalls
                assertEquals(4, tools.size)
                val cmd = tools.first { it.name == "shell" }
                assertTrue(cmd.detailPending)
                assertEquals("preview...", cmd.output)
                assertTrue(tools.any { it.name == "apply_patch" && it.output.contains("+new") })
                assertTrue(tools.any { it.toolType == ToolType.MCP && it.output == "ok" })
                assertTrue(tools.any { it.toolType == ToolType.SEARCH_WEB })

                // A late viewport from a different session or thread cannot request data.
                codex.loadOlder(Any(), "thread-tools")
                codex.requestToolDetail(cmd, loaded.feedOwner, "previous-thread")
                codex.requestToolDetail(cmd)
                val detailed = codex.await { snap ->
                    snap.messages.lastOrNull()?.toolCalls?.firstOrNull { it.name == "shell" }?.detailPending == false
                }
                assertTrue(detailed.messages.last().toolCalls.first { it.name == "shell" }.output.contains("FULL OUTPUT LINE 2"))

                assertEquals(1, dispatcher.rpcCalls.count { it.first == "thread/items/list" })
                assertEquals(1, dispatcher.rpcCalls.count { it.first == "thread/turns/list" })
                codex.loadOlder()
                val withOlder = codex.await { !it.hasOlderHistory && it.messages.size == 4 }
                assertEquals("Older question", withOlder.messages.first().content)
            }
        } finally {
            transport.close()
        }
    }

    @Test fun unavailableOutdatedSignedOutAndCustomProviderReady() = runBlocking {
        val (transport, _) = attachLocal()
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                // 1. Disabled (503)
                dispatcher.statusCode = 503
                dispatcher.statusBody = """{"success":false,"disabled":true,"error":"Codex is turned off"}"""
                codex.open(attached, transport.state)
                val disabled = codex.await { !it.probing && it.codexState == CodexState.DISABLED }
                assertFalse(disabled.sessionReady)

                // 2. Outdated (404 plain text)
                dispatcher.statusCode = 404
                dispatcher.statusBody = "404 page not found"
                codex.open(attached, transport.state)
                val outdated = codex.await { !it.probing && it.codexState == CodexState.OUTDATED }
                assertFalse(outdated.sessionReady)

                // 3. Not installed
                dispatcher.statusCode = 200
                dispatcher.statusBody = """{"success":true,"installed":false,"error":"codex not found"}"""
                codex.open(attached, transport.state)
                val missing = codex.await { !it.probing && it.codexState == CodexState.NOT_INSTALLED }
                assertFalse(missing.sessionReady)

                // 4. Signed out without custom providers -> no session / no writer lock created
                dispatcher.statusBody = """{"success":true,"installed":true,"running":true}"""
                dispatcher.rpcHandler = { method, _, _ ->
                    if (method == "account/read") {
                        MockResponse.Builder().body("""{"success":true,"result":{"account":null,"requiresOpenaiAuth":true}}""").build()
                    } else dispatcher.defaultRpc(method)
                }
                codex.open(attached, transport.state)
                val signedOut = codex.await { !it.probing && it.codexState == CodexState.SIGNED_OUT }
                assertFalse(signedOut.sessionReady)
                val sessionsDir = roots.data.resolve("sessions")
                assertTrue(!Files.exists(sessionsDir) || Files.list(sessionsDir).use { it.count() == 0L })

                // 5. Signed out of ChatGPT WITH custom provider models -> ready via API provider
                dispatcher.providersBody = """{"success":true,"providers":[{"id":"custom","name":"Custom","base_url":"https://api.example/v1","models":[{"id":"sol","name":"Sol","efforts":["low","high"],"default_effort":"low"}]}]}"""
                codex.open(attached, transport.state)
                val viaApi = codex.await { it.sessionReady && it.availableModels.any { m -> m.id == "@custom/sol" } }
                assertEquals(CodexState.READY, viaApi.codexState)
            }
        } finally {
            transport.close()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun approvalsAndQuestionsNeverAutoAnswer() = runBlocking {
        dispatcher.rpcHandler = { method, _, _ ->
            when (method) {
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"thread-ap","model":"gpt-6-luna","status":{"type":"active"}}}}""").build()
                "thread/turns/list" -> MockResponse.Builder().body("""{"success":true,"result":{"data":[]}}""").build()
                else -> dispatcher.defaultRpc(method)
            }
        }
        val (transport, _) = attachLocal()
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(attached, transport.state)
                codex.await { it.sessionReady }
                assertTrue(dispatcher.wsOpenLatch.await(5, TimeUnit.SECONDS))
                codex.selectConversation("thread-ap")
                codex.await { it.currentConversation?.id == "thread-ap" && !it.isLoadingConversation }

                dispatcher.sendCodexLine("""{"method":"turn/started","params":{"threadId":"thread-ap","turn":{"id":"t1","status":"inProgress"}}}""")
                dispatcher.sendCodexLine(
                    """{"id":10,"method":"item/commandExecution/requestApproval","params":{"threadId":"thread-ap","turnId":"t1","itemId":"cmd1","command":"rm -rf tmp","proposedExecpolicyAmendment":["rm","-rf"]}}""",
                    key = "req-cmd",
                )
                dispatcher.sendCodexLine(
                    """{"id":11,"method":"item/fileChange/requestApproval","params":{"threadId":"thread-ap","turnId":"t1","itemId":"fc1","reason":"Update config"}}""",
                    key = "req-fc",
                )
                dispatcher.sendCodexLine(
                    """{"id":12,"method":"item/tool/requestUserInput","params":{"threadId":"thread-ap","turnId":"t1","questions":[{"id":"q1","question":"Pick target?","options":[{"label":"Linux"},{"label":"macOS"}]}]}}""",
                    key = "req-q",
                )

                val pending = codex.await { snap ->
                    snap.pendingApprovals.size == 2 &&
                        snap.messages.any { m -> m.toolCalls.any { it.toolType == ToolType.ASK_CHOICE && it.status == "AWAITING_CHOICE" } }
                }
                delay(200)
                assertTrue("must never auto-answer approvals or questions", dispatcher.replyCalls.isEmpty())

                // 1. Approve rule on command approval
                codex.approveRule("req-cmd")
                withTimeout(5_000) { while (dispatcher.replyCalls.none { it.first == "req-cmd" }) delay(20) }
                val cmdReply = dispatcher.replyCalls.first { it.first == "req-cmd" }.second.toString()
                assertTrue(cmdReply.contains("acceptWithExecpolicyAmendment"))

                // 2. Deny file change with feedback -> triggers reply + turn/steer
                val qTool = pending.messages.flatMap { it.toolCalls }.first { it.toolType == ToolType.ASK_CHOICE }
                val draft = QuestionDraft()
                val panel = pending.copy(pendingApprovals = pending.pendingApprovals.filter { it.key == "req-fc" })
                runComposeUiTest {
                    setContent {
                        DesktopTheme(DesktopAppearancePrefs()) {
                            Column {
                                ApprovalsPanel(panel, codex)
                                QuestionCard(panel, qTool, qTool.questionnaire!!, codex, draft)
                            }
                        }
                    }
                    onNode(hasSetTextAction()).performTextInput("Keep original config")
                    onNodeWithText(L.desktopCodex.deny).performClick()
                    onNodeWithText(L.desktopCodex.submitAnswers).assertIsNotEnabled()
                    onNodeWithText("Linux").performTouchInput { click() }
                    onNodeWithText(L.desktopCodex.submitAnswers).assertIsEnabled().performClick()
                }
                withTimeout(5_000) {
                    while (dispatcher.replyCalls.none { it.first == "req-fc" } || dispatcher.rpcCalls.none { it.first == "turn/steer" }) delay(20)
                }
                assertTrue(dispatcher.replyCalls.first { it.first == "req-fc" }.second.toString().contains("decline"))
                assertTrue(dispatcher.rpcCalls.first { it.first == "turn/steer" }.second.toString().contains("Keep original config"))

                // 3. The selected answer reached the original request.
                withTimeout(5_000) { while (dispatcher.replyCalls.none { it.first == "req-q" }) delay(20) }
                val qReply = dispatcher.replyCalls.first { it.first == "req-q" }.second.toString()
                assertTrue(qReply.contains("Linux"))
            }
        } finally {
            transport.close()
        }
    }

    @Test fun disconnectAfterSendRequiresReconciliationBeforeResend() = runBlocking {
        val profileId = ProfileId.new()
        val remoteTurns = CopyOnWriteArrayList<JsonObject>()
        var failTurnStart = true
        var recordOnDrop = true
        var turnStartCount = 0

        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"thread-rec","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                "thread/turns/list" -> MockResponse.Builder().body("""{"success":true,"result":{"data":${JsonArray(remoteTurns.reversed())}}}""").build()
                "turn/start" -> {
                    turnStartCount++
                    val cid = params.str("clientUserMessageId").orEmpty()
                    val txt = params["input"]!!.jsonArray.first().obj().str("text").orEmpty()
                    if (failTurnStart) {
                        if (recordOnDrop) {
                            remoteTurns += CodexJson.parseToJsonElement(
                                """{"id":"turn-$turnStartCount","status":"completed","items":[{"id":"u-$turnStartCount","type":"userMessage","clientId":"$cid","content":[{"type":"text","text":${JsonPrimitive(txt)}}]},{"id":"a-$turnStartCount","type":"agentMessage","text":"Received"}]}"""
                            ).jsonObject
                        }
                        MockResponse.Builder().code(500).body("dropped").build()
                    } else {
                        remoteTurns += CodexJson.parseToJsonElement(
                            """{"id":"turn-$turnStartCount","status":"completed","items":[{"id":"u-$turnStartCount","type":"userMessage","clientId":"$cid","content":[{"type":"text","text":${JsonPrimitive(txt)}}]},{"id":"a-$turnStartCount","type":"agentMessage","text":"Delivered on retry"}]}"""
                        ).jsonObject
                        MockResponse.Builder().body("""{"success":true,"result":{"turn":{"id":"turn-$turnStartCount"}}}""").build()
                    }
                }
                else -> dispatcher.defaultRpc(method)
            }
        }

        // Case A: server actually received turn/start before connection failed -> reconciliation retires item with NO resend.
        val (t1, _) = attachLocal(profileId, create = true)
        try {
            val gen1 = (t1.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(gen1, t1.state)
                codex.await { it.sessionReady }
                codex.selectConversation("thread-rec")
                codex.await { it.currentConversation?.id == "thread-rec" && !it.isLoadingConversation }
                codex.editDraft("Ship it")
                codex.await { it.editor?.message?.text == "Ship it" }
                codex.sendDraft()
                codex.await { it.queueView?.queue?.paused == QueuePause.UNCONFIRMED }
            }
        } finally {
            t1.close()
        }
        assertEquals(1, turnStartCount)

        val (t2, _) = attachLocal(profileId, create = false)
        try {
            val gen2 = (t2.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(gen2, t2.state)
                val restored = codex.await { it.sessionReady && it.queueView?.queue?.paused == QueuePause.UNCONFIRMED }
                val heldId = restored.queueView!!.queue.items.single().id
                // Attempt to send before reconciliation must be blocked
                codex.sendQueued(heldId)
                delay(150)
                assertEquals(1, turnStartCount)
                // Reconcile against remote history -> proves delivery, retires row, ZERO resends!
                codex.reconcileUnconfirmed()
                codex.await { !it.reconciling && it.queueView == null }
                assertEquals(1, turnStartCount)

                // Case B: drop BEFORE server persists turn -> reconcile moves to USER pause (no auto-send), explicit resend succeeds
                recordOnDrop = false
                failTurnStart = true
                codex.editDraft("Second try")
                codex.await { it.editor?.message?.text == "Second try" }
                codex.sendDraft()
                codex.await { it.queueView?.queue?.paused == QueuePause.UNCONFIRMED }
                assertEquals(2, turnStartCount)

                codex.reconcileUnconfirmed()
                val afterReconcile = codex.await { !it.reconciling && it.queueView?.queue?.paused == QueuePause.USER }
                delay(150)
                assertEquals("must not auto-resend after reconciliation", 2, turnStartCount)

                failTurnStart = false
                codex.sendQueued(afterReconcile.queueView!!.queue.items.single().id)
                codex.await { it.queueView == null }
                assertEquals(3, turnStartCount)
            }
        } finally {
            t2.close()
        }
    }

    @Test fun lateResponseAfterSwitchingAndRestoredUnsentDraft() = runBlocking {
        val profileId = ProfileId.new()
        val releaseThreadA = CountDownLatch(1)
        var threadAReadStarted = CountDownLatch(1)
        val historyReads = CopyOnWriteArrayList<String>()

        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/read" -> {
                    val tid = params.str("threadId").orEmpty()
                    historyReads.add(tid)
                    if (tid == "thread-A") {
                        threadAReadStarted.countDown()
                        assertTrue(releaseThreadA.await(5, TimeUnit.SECONDS))
                        MockResponse.Builder().body("""{"success":false,"error":"stale A error"}""").build()
                    } else {
                        MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"$tid","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                    }
                }
                "thread/turns/list" -> {
                    val tid = params.str("threadId").orEmpty()
                    MockResponse.Builder().body(
                        """{"success":true,"result":{"data":[{"id":"tb1","status":"completed","items":[{"id":"ub1","type":"userMessage","content":[{"type":"text","text":"Hi B"}]},{"id":"ab1","type":"agentMessage","text":"Reply from $tid"}]}]}}"""
                    ).build()
                }
                else -> dispatcher.defaultRpc(method)
            }
        }

        val (t1, _) = attachLocal(profileId, create = true)
        try {
            val gen1 = (t1.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(gen1, t1.state)
                codex.await { it.sessionReady }
                codex.newChat()
                codex.await { it.currentConversation?.id?.startsWith("codex-new-") == true }
                codex.editDraft("unsent draft text", 2, 6)
                codex.await { snap -> snap.editor?.let { it.message?.text == "unsent draft text" && it.anchor == 2 && it.cursor == 6 } == true }
                codex.flushSession()
            }
        } finally {
            t1.close()
        }

        // Reopen: unsent draft restores without calling thread/read
        historyReads.clear()
        val (t2, _) = attachLocal(profileId, create = false)
        try {
            val gen2 = (t2.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(gen2, t2.state)
                val restored = codex.await { it.sessionReady && it.editor?.message?.text == "unsent draft text" }
                assertEquals(2, restored.editor?.anchor)
                assertEquals(6, restored.editor?.cursor)
                assertTrue("unsent draft must not read remote history", historyReads.isEmpty())

                // Switch A -> B while A's thread/read is blocked, then release A's stale error
                codex.selectConversation("thread-A")
                assertTrue(threadAReadStarted.await(5, TimeUnit.SECONDS))
                codex.selectConversation("thread-B")
                codex.await { it.currentConversation?.id == "thread-B" && !it.isLoadingConversation && it.messages.size == 2 }
                releaseThreadA.countDown()
                delay(200)
                val afterLateA = codex.state.value
                assertEquals("thread-B", afterLateA.currentConversation?.id)
                assertNull("late A error must not clobber B", afterLateA.conversationError)
                assertFalse(afterLateA.isLoadingConversation)
                assertEquals("Reply from thread-B", afterLateA.messages.last().content)

                // Now disconnect the bridge mid-session -> Codex tears down cleanly to OFFLINE
                t2.close()
                val detached = codex.await { !it.sessionReady && it.codexState == CodexState.OFFLINE }
                assertFalse(detached.isStreaming)
                assertTrue(detached.messages.isEmpty())
                assertTrue(detached.pendingApprovals.isEmpty())
                assertNotSame(afterLateA.feedOwner, detached.feedOwner)
            }
        } finally {
            t2.close()
        }
    }

    @Test fun lateFailedTurnStartAfterSwitchDoesNotLeakIntoNewThread() = runBlocking {
        val turnStartStarted = CountDownLatch(1)
        val releaseTurnStart = CountDownLatch(1)
        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/read" -> {
                    val tid = params.str("threadId").orEmpty()
                    MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"$tid","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                }
                "thread/turns/list" -> {
                    val tid = params.str("threadId").orEmpty()
                    MockResponse.Builder().body(
                        """{"success":true,"result":{"data":[{"id":"t-$tid","status":"completed","items":[{"id":"u-$tid","type":"userMessage","content":[{"type":"text","text":"Prompt $tid"}]},{"id":"a-$tid","type":"agentMessage","text":"Answer $tid"}]}]}}"""
                    ).build()
                }
                "turn/start" -> {
                    turnStartStarted.countDown()
                    assertTrue(releaseTurnStart.await(5, TimeUnit.SECONDS))
                    MockResponse.Builder().body("""{"success":false,"error":"delayed A turn failure"}""").build()
                }
                else -> dispatcher.defaultRpc(method)
            }
        }

        val (transport, _) = attachLocal()
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            controller().use { codex ->
                codex.open(attached, transport.state)
                codex.await { it.sessionReady }
                codex.selectConversation("thread-A")
                codex.await { it.currentConversation?.id == "thread-A" && !it.isLoadingConversation && it.messages.size == 2 }
                codex.editDraft("Trigger slow failure")
                codex.await { it.editor?.message?.text == "Trigger slow failure" }
                codex.sendDraft()
                assertTrue(turnStartStarted.await(5, TimeUnit.SECONDS))

                // Switch to thread-B while A's turn/start is still in flight
                codex.selectConversation("thread-B")
                codex.await { it.currentConversation?.id == "thread-B" && !it.isLoadingConversation && it.messages.size == 2 }
                releaseTurnStart.countDown()
                delay(200)

                val snapB = codex.state.value
                assertEquals("thread-B", snapB.currentConversation?.id)
                assertEquals(2, snapB.messages.size)
                assertFalse("A's error card must not appear in B", snapB.messages.any { it.content.contains("delayed A turn failure") })
                assertNull(snapB.conversationError)
            }
        } finally {
            transport.close()
        }
    }

    @Test fun regenerateRetryAndRecoveryToggle() = runBlocking {
        var revertCalled = false
        var turnCount = 0
        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"thread-r","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                "thread/turns/list" -> {
                    val data = if (revertCalled) "[]" else
                        """[{"id":"t1","status":"completed","items":[{"id":"u1","type":"userMessage","content":[{"type":"text","text":"Retry me"},{"type":"localImage","path":"/images/input.png"}]},{"id":"a1","type":"agentMessage","text":"First answer"}]}]"""
                    MockResponse.Builder().body("""{"success":true,"result":{"data":$data}}""").build()
                }
                "thread/revert" -> {
                    assertEquals("thread-r", params.str("threadId"))
                    assertEquals("t1", params.str("beforeTurnId"))
                    revertCalled = true
                    MockResponse.Builder().body("""{"success":true,"result":{}}""").build()
                }
                "turn/start" -> {
                    turnCount++
                    assertEquals("Retry me", params["input"]!!.jsonArray.first().obj().str("text"))
                    assertEquals("/images/input.png", params["input"]!!.jsonArray.last().obj().str("path"))
                    MockResponse.Builder().body("""{"success":true,"result":{"turn":{"id":"t2"}}}""").build()
                }
                else -> dispatcher.defaultRpc(method)
            }
        }

        val (transport, _) = attachLocal()
        try {
            val attached = (transport.state.value as Connection.Attached).service as BridgeGeneration
            // Recovery switch disables desktop Codex without touching bridge or profiles
            DesktopCodexRegistration.enabled = false
            controller().use { disabled ->
                disabled.open(attached, transport.state)
                val snap = disabled.await { it.open && it.disabled }
                assertFalse(snap.sessionReady)
                assertTrue(dispatcher.rpcCalls.isEmpty())
            }
            DesktopCodexRegistration.enabled = true
            controller().use { codex ->
                codex.open(attached, transport.state)
                codex.await { it.sessionReady }
                codex.selectConversation("thread-r")
                val loaded = codex.await { it.currentConversation?.id == "thread-r" && it.messages.size == 2 && !it.isLoadingConversation }
                codex.editDraft("unrelated raw draft ")
                codex.flushSession()
                codex.regenerate(loaded.messages.last().id)
                withTimeout(5_000) { while (!revertCalled || turnCount < 1) delay(20) }
                assertTrue(revertCalled)
                assertEquals(1, turnCount)
                assertEquals("unrelated raw draft ", codex.state.value.editor?.message?.text)
            }
        } finally {
            transport.close()
        }
    }

    @Test fun draftSwitchRetiresStaleActionsAndFailedUploadsKeepBytesForResend() = runBlocking {
        dispatcher.rpcHandler = { method, _, _ ->
            when (method) {
                "thread/start" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"sent"}}}""").build()
                "turn/start" -> MockResponse.Builder().body("""{"success":true,"result":{"turn":{"id":"t"}}}""").build()
                else -> dispatcher.defaultRpc(method)
            }
        }
        val (transport, _) = attachLocal()
        try {
            controller().use { codex ->
                codex.open((transport.state.value as Connection.Attached).service as BridgeGeneration, transport.state)
                codex.await { it.sessionReady && it.availableModels.isNotEmpty() }
                codex.newChat()
                val first = codex.await { it.input != null && it.currentConversation != null }
                val input = first.input!!
                val a = temp.newFile("first.txt").apply { writeText("first") }
                val b = temp.newFile("second.txt").apply { writeText("second") }
                withContext(uiDispatcher) {
                    repeat(100) { codex.editDraft("raw $it") }
                    codex.editDraft("  raw\n", 4, 1)
                    codex.attach(input, AttachmentBatch(listOf(a, b)))
                    codex.sendDraft(first)
                    codex.newChat()
                }
                val second = codex.await { it.input != null && it.input !== input && it.currentConversation != first.currentConversation }
                assertNull(second.editor?.message)
                assertTrue(dispatcher.uploads.isEmpty())
                codex.selectConversation(first.editor!!.id)
                val reopened = codex.await { it.currentConversation?.id == first.editor.id && it.input !== input }
                assertEquals("  raw\n", reopened.input!!.field.text)
                assertEquals(TextRange(4, 1), reopened.input.field.selection)
                val attachments = reopened.editor!!.message!!.attachments
                assertEquals(listOf(a.name, b.name), attachments.map { it.name })
                b.writeText("unrelated later edit")
                codex.changeDraft(input, TextFieldValue("stale"))
                codex.sendDraft(first)
                codex.removeFile(reopened.input, attachments.first().id)
                codex.flushSession()
                val ready = codex.await { it.editor?.message?.attachments?.size == 1 }
                assertTrue(dispatcher.uploads.isEmpty())
                codex.sendDraft(ready)
                val failed = codex.await { it.queueView?.queue?.paused == QueuePause.UNCONFIRMED }
                assertTrue(dispatcher.rpcCalls.none { it.first == "turn/start" })
                assertEquals("  raw\n", failed.queueView!!.queue.items.single().text)
                assertEquals("c2Vjb25k", dispatcher.uploads.single().str("base64Data"))
                codex.reconcileUnconfirmed(failed)
                val reviewed = codex.await { it.queueView?.queue?.paused == QueuePause.USER && !it.reconciling }
                val id = reviewed.queueView!!.queue.items.single().id
                codex.discardQueued(id, failed)
                codex.editQueued(reviewed, id, "updated")
                val edited = codex.await { it.queueView?.queue?.items?.singleOrNull()?.text == "updated" }
                dispatcher.acceptUploads = true
                codex.sendQueued(id, edited)
                codex.await { it.queueView == null && it.currentConversation?.id == "sent" }
                assertEquals(2, dispatcher.uploads.size)
                assertEquals(dispatcher.uploads[0], dispatcher.uploads[1])
                assertTrue(dispatcher.rpcCalls.single { it.first == "turn/start" }.second.toString().contains("updated"))
            }
        } finally { transport.close() }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun desktopKeysRespectSuggestionDismissalCompositionAndMultilineInput() = runBlocking {
        val (transport, _) = attachLocal()
        try {
            controller().use { codex ->
                codex.open((transport.state.value as Connection.Attached).service as BridgeGeneration, transport.state)
                codex.await { it.sessionReady && it.availableModels.isNotEmpty() }
                codex.newChat()
                val shown = codex.await { it.input != null && it.currentConversation != null && it.suggestions.isNotEmpty() }
                val input = shown.input!!
                runComposeUiTest {
                    setContent { DesktopTheme(DesktopAppearancePrefs()) { ComposerPanel(shown, codex, null) } }
                    val field = onNodeWithTag("composer")
                    field.assertIsFocused()
                    field.performTextInput("/pl")
                    field.performKeyInput { pressKey(Key.Escape) }
                    field.assertIsFocused()
                    field.performTextReplacement("/pla")
                    field.performKeyInput { pressKey(Key.Tab) }
                    runOnIdle { assertEquals("/plan ", input.field.text) }
                    field.performTextReplacement("text\nline")
                    field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
                    runOnIdle {
                        assertEquals("text\nline\n", input.field.text)
                        codex.changeDraft(input, TextFieldValue("東京", TextRange(2), TextRange(0, 2)))
                        codex.sendDraft(shown)
                        assertFalse(input.sending)
                        assertEquals("text\nline\n", input.committed.text)
                    }
                    field.performTextReplacement("committed")
                    field.performKeyInput { pressKey(Key.Enter) }
                    waitUntil(timeoutMillis = 5_000) { dispatcher.rpcCalls.any { it.first == "thread/start" } }
                    runOnIdle { assertEquals("", input.field.text) }
                    field.assertIsFocused()
                }
                assertEquals(1, dispatcher.rpcCalls.count { it.first == "thread/start" })
            }
        } finally { transport.close() }
    }

    @Test fun forkKeepsDraftFilesAndRetiresTheSourceSelection() = runBlocking {
        dispatcher.rpcHandler = { method, params, _ ->
            when (method) {
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"${params.str("threadId")}","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                "thread/turns/list" -> MockResponse.Builder().body("""{"success":true,"result":{"data":[]}}""").build()
                "thread/fork" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"forked"}}}""").build()
                else -> dispatcher.defaultRpc(method)
            }
        }
        val (transport, _) = attachLocal()
        try {
            controller().use { codex ->
                codex.open((transport.state.value as Connection.Attached).service as BridgeGeneration, transport.state)
                codex.await { it.sessionReady }
                codex.selectConversation("original")
                val original = codex.await { it.currentConversation?.id == "original" && !it.isLoadingConversation }
                codex.editDraft(" draft ")
                codex.attach(original.input!!, AttachmentBatch(listOf(temp.newFile("document").apply { writeText("content") })))
                codex.fork(original)
                val fork = codex.await { it.currentConversation?.id == "forked" && !it.isLoadingConversation }
                assertNull(fork.editor?.message)
                codex.selectConversation("original")
                val restored = codex.await { it.currentConversation?.id == "original" && !it.isLoadingConversation }
                assertEquals(" draft ", restored.input!!.field.text)
                assertEquals("document", restored.editor?.message?.attachments?.single()?.name)
                codex.fork(original)
                codex.sendDraft(original)
                codex.flushSession()
                assertEquals(1, dispatcher.rpcCalls.count { it.first == "thread/fork" })
                assertTrue(dispatcher.uploads.isEmpty())
            }
        } finally { transport.close() }
    }

    @Test fun replacedRequestsExpiredRequestsAndOldStopsCannotAffectANewTurn() = runBlocking {
        dispatcher.rpcHandler = { method, _, _ ->
            when (method) {
                "thread/read" -> MockResponse.Builder().body("""{"success":true,"result":{"thread":{"id":"A","model":"gpt-6-luna","status":{"type":"idle"}}}}""").build()
                "thread/turns/list" -> MockResponse.Builder().body("""{"success":true,"result":{"data":[]}}""").build()
                else -> dispatcher.defaultRpc(method)
            }
        }
        val (transport, _) = attachLocal()
        try {
            controller().use { codex ->
                codex.open((transport.state.value as Connection.Attached).service as BridgeGeneration, transport.state)
                codex.await { it.sessionReady }
                assertTrue(dispatcher.wsOpenLatch.await(5, TimeUnit.SECONDS))
                codex.selectConversation("A")
                codex.await { it.currentConversation?.id == "A" && !it.isLoadingConversation }
                fun request(turn: String) {
                    dispatcher.sendCodexLine("""{"method":"turn/started","params":{"threadId":"A","turn":{"id":"$turn","status":"inProgress"}}}""")
                    dispatcher.sendCodexLine("""{"id":1,"method":"item/commandExecution/requestApproval","params":{"threadId":"A","turnId":"$turn","command":"echo $turn"}}""", "req")
                }
                request("first")
                val first = codex.await { it.pendingApprovals.isNotEmpty() && it.turn?.id == "first" }
                dispatcher.sendCodexLine("""{"method":"serverRequest/resolved","params":{}}""", "req")
                codex.await { it.pendingApprovals.isEmpty() }
                dispatcher.sendCodexLine("""{"method":"turn/completed","params":{"threadId":"A","turn":{"id":"first","status":"completed"}}}""")
                request("second")
                val second = codex.await { it.pendingApprovals.singleOrNull()?.turnId == "second" && it.turn?.id == "second" }
                codex.approve("req", shown = first)
                codex.stop(first)
                codex.deny("req", shown = second)
                withTimeout(5_000) { while (dispatcher.replyCalls.isEmpty()) delay(20) }
                assertTrue(dispatcher.replyCalls.single().second.toString().contains("decline"))
                assertTrue(dispatcher.rpcCalls.none { it.first == "turn/interrupt" })
            }
        } finally { transport.close() }
    }
}
