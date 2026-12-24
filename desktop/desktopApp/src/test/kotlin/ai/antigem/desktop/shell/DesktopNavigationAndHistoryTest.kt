package ai.antigem.desktop.shell

import ai.antigem.AppViewMode
import ai.antigem.data.agent.codex.CodexJson
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.session.DesktopCodexController
import ai.antigem.desktop.theme.DesktopTheme
import ai.antigem.desktop.transport.HubMode
import ai.antigem.desktop.transport.Project
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.navigation.SavedVisitRecord
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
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

internal class DesktopNavigationAndHistoryTest {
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

    private class FakeBridgeDispatcher : Dispatcher() {
        @Volatile var projectsJson = """[{"name":"alpha","path":"/workspace/alpha"},{"name":"beta","path":"/workspace/beta"}]"""
        val threads = CopyOnWriteArrayList<MutableMap<String, Any?>>()
        val turnsByThread = mutableMapOf<String, String>()
        val rpcMethods = CopyOnWriteArrayList<String>()

        init {
            threads.add(
                mutableMapOf(
                    "id" to "t-1",
                    "name" to "Initial Thread",
                    "cwd" to "/workspace/alpha",
                    "updatedAt" to 1_760_000_000L,
                    "archived" to false,
                )
            )
            threads.add(
                mutableMapOf(
                    "id" to "t-2",
                    "name" to "Second Thread",
                    "cwd" to "/workspace/beta",
                    "updatedAt" to 1_760_000_100L,
                    "archived" to false,
                )
            )
            turnsByThread["t-1"] = """[{"id":"turn-1","status":"completed","items":[{"type":"userMessage","id":"u1","content":[{"type":"text","text":"Find the secret needle"}]},{"type":"agentMessage","id":"a1","text":"Needle located in module"}]}]"""
            turnsByThread["t-2"] = """[{"id":"turn-2","status":"completed","items":[{"type":"userMessage","id":"u2","content":[{"type":"text","text":"Hello beta"}]},{"type":"agentMessage","id":"a2","text":"Beta ready"}]}]"""
        }

        private fun json(body: String, code: Int = 200) = MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()

        private fun threadJson(t: Map<String, Any?>): String =
            """{"id":"${t["id"]}","name":"${t["name"]}","cwd":"${t["cwd"]}","updatedAt":${t["updatedAt"]},"createdAt":${t["updatedAt"]}}"""

        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            return when {
                path == "/api/status" -> json("""{"status":"ok","version":"fixture","hub":{"status":"stopped"}}""")
                path == "/api/projects" -> json(projectsJson)
                path == "/api/codex/status" -> json("""{"success":true,"installed":true,"running":true,"version":"0.167"}""")
                path == "/api/codex/providers" -> json("""{"success":true,"providers":[]}""")
                path == "/ws" || path == "/api/codex/events" -> MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(code, reason)
                    }
                }).build()
                path.startsWith("/api/codex/turns-meta/") -> json("""{"success":true,"turns":{}}""")
                path == "/api/codex/rpc" -> {
                    val body = CodexJson.parseToJsonElement(request.body!!.utf8()).jsonObject
                    val method = body.str("method").orEmpty()
                    val params = body.o("params") ?: buildJsonObject { }
                    rpcMethods.add(method)
                    when (method) {
                        "account/read" -> json("""{"success":true,"result":{"account":{"type":"chatgpt","email":"dev@example.com","planType":"plus"},"requiresOpenaiAuth":true}}""")
                        "account/rateLimits/read" -> json("""{"success":true,"result":{"rateLimits":{}}}""")
                        "model/list" -> json("""{"success":true,"result":{"data":[{"id":"gpt-6-luna","displayName":"GPT-6 Luna","isDefault":true,"supportedReasoningEfforts":[{"reasoningEffort":"medium"}],"defaultReasoningEffort":"medium"}]}}""")
                        "skills/list" -> json("""{"success":true,"result":{"data":[]}}""")
                        "config/read" -> json("""{"success":true,"result":{"config":{"mcp_servers":{}}}}""")
                        "thread/queue/list" -> json("""{"success":true,"result":{"data":[]}}""")
                        "thread/list" -> {
                            val wantArchived = params["archived"]?.jsonPrimitive?.booleanOrNull == true
                            val list = threads.filter { (it["archived"] as? Boolean ?: false) == wantArchived }
                                .joinToString(",") { threadJson(it) }
                            json("""{"success":true,"result":{"data":[$list]}}""")
                        }
                        "thread/read" -> {
                            val id = params.str("threadId").orEmpty()
                            val t = threads.firstOrNull { it["id"] == id }
                            val turns = turnsByThread[id] ?: "[]"
                            if (t == null) json("""{"success":false,"error":"Not found"}""", 404)
                            else json("""{"success":true,"result":{"thread":{"id":"$id","name":"${t["name"]}","cwd":"${t["cwd"]}","updatedAt":${t["updatedAt"]},"turns":$turns}}}""")
                        }
                        "thread/turns/list" -> {
                            val id = params.str("threadId").orEmpty()
                            val turns = turnsByThread[id] ?: "[]"
                            json("""{"success":true,"result":{"data":$turns}}""")
                        }
                        "thread/name/set" -> {
                            val id = params.str("threadId").orEmpty()
                            val name = params.str("name").orEmpty()
                            threads.firstOrNull { it["id"] == id }?.set("name", name)
                            json("""{"success":true,"result":{}}""")
                        }
                        "thread/archive" -> {
                            val id = params.str("threadId").orEmpty()
                            threads.firstOrNull { it["id"] == id }?.set("archived", true)
                            json("""{"success":true,"result":{}}""")
                        }
                        "thread/unarchive" -> {
                            val id = params.str("threadId").orEmpty()
                            threads.firstOrNull { it["id"] == id }?.set("archived", false)
                            json("""{"success":true,"result":{}}""")
                        }
                        "thread/fork" -> {
                            val id = params.str("threadId").orEmpty()
                            val src = threads.firstOrNull { it["id"] == id }
                            val forkId = "fork-$id"
                            if (threads.none { it["id"] == forkId }) {
                                threads.add(
                                    mutableMapOf(
                                        "id" to forkId,
                                        "name" to ((src?.get("name") as? String ?: "Fork") + " (Fork)"),
                                        "cwd" to (src?.get("cwd") as? String ?: "/workspace/alpha"),
                                        "updatedAt" to 1_760_000_200L,
                                        "archived" to false,
                                    )
                                )
                                turnsByThread[forkId] = turnsByThread[id] ?: "[]"
                            }
                            json("""{"success":true,"result":{"thread":{"id":"$forkId"}}}""")
                        }
                        "thread/delete" -> {
                            val id = params.str("threadId").orEmpty()
                            threads.removeAll { it["id"] == id }
                            json("""{"success":true,"result":{}}""")
                        }
                        else -> json("""{"success":true,"result":{}}""")
                    }
                }
                else -> json("""{"error":"unexpected $path"}""", 404)
            }
        }
    }

    private lateinit var dispatcher: FakeBridgeDispatcher

    @Before fun open() {
        dispatcher = FakeBridgeDispatcher()
        bridge.dispatcher = dispatcher
        bridge.start()
        hub.start()
    }

    @After fun finish() {
        bridge.close()
        hub.close()
    }

    private fun token() = "abcdef123456".encodeToByteArray()

    @Test fun oldPhase09WindowPrefsUpgradesCleanlyWithoutLosingProfileOrBounds() = runBlocking {
        val profileId = ProfileId.new()
        val endpointId = EndpointId.new()
        // Write a legacy Phase 09 window.prefs payload containing only x, y, width, height, profile, endpoint.
        val body = """{"scope":"desktop-window","revision":"rev-1","preferences":{"x":120,"y":80,"width":1060,"height":720,"profile":"${profileId.value}","endpoint":"${endpointId.value}"}}""".encodeToByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(body)
        val buffer = ByteBuffer.allocate(4 + 32 + body.size).putInt(1).put(hash).put(body).array()
        val target = roots.config.resolve("window.prefs")
        Files.createDirectories(target.parent)
        Files.write(target, buffer)

        val loaded = prefs.window(Placement.serializer()).read()
        assertTrue(loaded is Access.Ready)
        val restored = (loaded as Access.Ready).value.preferences
        assertEquals(profileId, restored.profile)
        assertEquals(endpointId, restored.endpoint)
        assertEquals(1060, restored.width)
        assertTrue(restored.navigation.isEmpty())
        assertTrue(restored.workspacePanels.isEmpty())
    }

    @Test fun storedBrowserMiniAppsAndOrdinalRoutesResetSafelyWhileKeepingProfile() = runBlocking {
        val profileId = ProfileId.new()
        val endpointId = EndpointId.new()
        val bad = Placement(
            x = 100, y = 100, width = 1000, height = 700,
            profile = profileId, endpoint = endpointId,
            navigation = listOf(
                SavedVisitRecord(1L, "BROWSER"),
                SavedVisitRecord(2L, "MINI_APPS"),
                SavedVisitRecord(3L, "3"), // ordinal rejected
                SavedVisitRecord(4L, "CHAT", settingsSection = "MINI_APPS"),
                SavedVisitRecord(5L, "CHAT", settingsSection = "BROWSER"),
            ),
            workspacePanels = mapOf("default" to WorkspacePanelState(sidebarWidthDp = 9999, inspectorWidthDp = 12)),
        )
        val sanitized = bad.sanitized(
            DesktopNavigationController.DEFAULT_ENABLED_MODES,
            DesktopNavigationController.DEFAULT_SETTINGS_SECTIONS,
            DesktopNavigationController.DEFAULT_ENABLED_AGENTS,
        )
        assertTrue(sanitized.layoutReset)
        assertTrue(sanitized.placement.navigation.isEmpty())
        assertEquals(profileId, sanitized.placement.profile)
        assertEquals(endpointId, sanitized.placement.endpoint)
        assertEquals(WorkspacePanelState.MAX_SIDEBAR_WIDTH_DP, sanitized.placement.panelFor("default").sidebarWidthDp)
        assertEquals(WorkspacePanelState.MIN_INSPECTOR_WIDTH_DP, sanitized.placement.panelFor("default").inspectorWidthDp)

        val nav = DesktopNavigationController(this, prefs, WorkspaceController(this, roots, profiles, "fixture"), bad)
        assertEquals(AppViewMode.CHAT, nav.stack.activeMode)
        assertNotNull(nav.layoutResetNotice)
    }

    @Test fun deletedProjectFallsBackCleanlyWithMissingWorkspaceNotice() = runBlocking {
        val workspace = WorkspaceController(this, roots, profiles, "fixture")
        try {
            val target = AttachTarget.Local(ProfileId.new(), bridge.port, hub.port, create = true, mode = HubMode.WEBSOCKET)
            workspace.attach(target, token())
            withTimeout(6000) { workspace.state.first { it.attached } }

            // Request a project that no longer exists in /api/projects
            workspace.openCodex(Project(name = "deleted-repo", path = "/workspace/deleted-repo"))
            val ready = withTimeout(8000) { workspace.codex.state.first { it.sessionReady } }
            assertNull("Deleted project must fall back to Projectless", ready.selectedWorkspace)
            assertEquals(L.desktopNav.missingWorkspace, ready.missingWorkspaceNotice)
        } finally {
            workspace.close()
        }
    }

    @Test fun concurrentWindowWriterLockExternalThreadEditAndPinnedConflictMerge() = runBlocking {
        val profileId = ProfileId.new()
        val workspace1 = WorkspaceController(this, roots, profiles, "fixture")
        val workspace2 = WorkspaceController(this, roots, profiles, "fixture")
        try {
            val target = AttachTarget.Local(profileId, bridge.port, hub.port, create = true, mode = HubMode.WEBSOCKET)
            workspace1.attach(target, token())
            withTimeout(6000) { workspace1.state.first { it.attached } }
            workspace1.openCodex()
            withTimeout(8000) { workspace1.codex.state.first { it.sessionReady && it.conversations.size == 2 } }

            // Window 1 selects t-1 and types an unsent draft
            workspace1.codex.selectConversation("t-1")
            withTimeout(6000) { workspace1.codex.state.first { it.currentConversation?.id == "t-1" && it.input != null } }
            workspace1.codex.editDraft("Unsent local buffer")
            workspace1.codex.flushSession()

            // Window 2 attaches to the exact same profile & tries to open Codex -> hits writer.lock cleanly
            val savedProfile = (prefs.profile(profileId).read() as Access.Ready).value.preferences
            val target2 = AttachTarget.Local(profileId, bridge.port, hub.port, create = false, mode = HubMode.WEBSOCKET, expected = savedProfile.endpoint)
            workspace2.attach(target2)
            withTimeout(6000) { workspace2.state.first { it.attached } }
            workspace2.openCodex()
            val busySnap = withTimeout(8000) { workspace2.codex.state.first { it.sessionBusy } }
            assertTrue(busySnap.sessionBusy)
            assertFalse(busySnap.sessionReady)

            // Meanwhile another client renames t-1 on the bridge; Window 1 refreshes and preserves its unsent draft
            dispatcher.threads.first { it["id"] == "t-1" }["name"] = "Externally Renamed Thread"
            workspace1.codex.refreshThreads()
            val refreshed = withTimeout(6000) {
                workspace1.codex.state.first { s -> s.conversations.any { it.id == "t-1" && it.title == "Externally Renamed Thread" } }
            }
            assertEquals("Unsent local buffer", refreshed.input?.committed?.text)

            // Concurrent history.prefs revision conflict merges pins from both windows without losing either
            val ref = ProfileRef(profileId)
            val file = prefs.history(ref)
            val firstSave = (file.save(null, DesktopHistoryPrefs(pinnedIds = setOf("t-1"))) as Access.Ready).value
            val nav = DesktopNavigationController(this, prefs, workspace1, Placement.initial())
            nav.bindProfile(ref)
            withTimeout(4000) { nav.pinnedStore.ids.first { "t-1" in it } }
            // Simulate a second window writing t-2 concurrently before nav saves t-3
            assertTrue(file.save(firstSave.revision, DesktopHistoryPrefs(pinnedIds = setOf("t-1", "t-2"))) is Access.Ready)
            nav.pinnedStore.setPinned("t-3", true)
            withTimeout(4000) {
                while (true) {
                    val current = (file.read() as? Access.Ready)?.value?.preferences?.pinnedIds.orEmpty()
                    if (setOf("t-1", "t-2", "t-3").all { it in current }) break
                    delay(40)
                }
            }
            val merged = (file.read() as Access.Ready).value.preferences.pinnedIds
            assertTrue(setOf("t-1", "t-2", "t-3").all { it in merged })
        } finally {
            workspace2.close()
            workspace1.close()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun resizeAcrossCompactSplitWidePreservesOneSessionDraftPerWorkspacePanelsSettingsCallerAndBlocksBrowserLinks() = runDesktopComposeUiTest(width = 1360, height = 800) {
        val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
        val workspace = WorkspaceController(scope, roots, profiles, "fixture")
        val nav = DesktopNavigationController(scope, prefs, workspace, Placement.initial())
        try {
            runBlocking {
                val target = AttachTarget.Local(ProfileId.new(), bridge.port, hub.port, create = true, mode = HubMode.WEBSOCKET)
                workspace.attach(target, token())
                withTimeout(6000) { workspace.state.first { it.attached } }
                workspace.openCodex()
                withTimeout(8000) { workspace.codex.state.first { it.sessionReady && it.conversations.size == 2 } }
                workspace.codex.selectConversation("t-1")
                withTimeout(6000) { workspace.codex.state.first { it.currentConversation?.id == "t-1" && it.input != null } }
                workspace.codex.editDraft("Keep across resize")
                workspace.codex.flushSession()
            }

            val initialFeedOwner = workspace.codex.state.value.feedOwner
            var widthDp by mutableStateOf(1320.dp)
            nav.resizeSidebar(340)

            setContent {
                DesktopTheme(prefs = DesktopAppearancePrefs(), effectsAvailableOverride = false) {
                    Box(Modifier.size(width = widthDp, height = 760.dp)) {
                        DesktopShell(
                            parent = null,
                            controller = workspace,
                            nav = nav,
                            preferences = prefs,
                            restored = Placement.initial(),
                            warning = null,
                            selected = { _, _ -> },
                            quit = {},
                        )
                    }
                }
            }
            waitForIdle()

            // WIDE layout shows docked sidebar + chat stage
            onNodeWithTag("layout-wide").assertIsDisplayed()
            onNodeWithTag("desktop-history-sidebar").assertIsDisplayed()
            assertEquals(340, nav.panelState().sidebarWidthDp)

            // Resize WIDE -> SPLIT -> COMPACT -> WIDE; session, draft and selection survive unchanged
            runOnIdle { widthDp = 900.dp }
            waitForIdle()
            onNodeWithTag("layout-split").assertIsDisplayed()
            assertSame(initialFeedOwner, workspace.codex.state.value.feedOwner)
            assertEquals("t-1", workspace.codex.state.value.currentConversation?.id)
            assertEquals("Keep across resize", workspace.codex.state.value.input?.committed?.text)

            runOnIdle { widthDp = 540.dp }
            waitForIdle()
            onNodeWithTag("layout-compact").assertIsDisplayed()
            assertSame(initialFeedOwner, workspace.codex.state.value.feedOwner)
            assertEquals("t-1", workspace.codex.state.value.currentConversation?.id)
            assertEquals("Keep across resize", workspace.codex.state.value.input?.committed?.text)

            // Open compact drawer, open Settings from sidebar, navigate into Appearance, then Back -> Settings -> Back -> exact drawer caller
            onNodeWithTag("header-sidebar-toggle").performClick()
            waitForIdle()
            assertTrue(nav.compactDrawerOpen)
            onNodeWithTag("sidebar-open-settings").performClick()
            waitForIdle()
            onNodeWithTag("desktop-settings-pane-MAIN").assertIsDisplayed()
            onNodeWithTag("settings-link-appearance").performClick()
            waitForIdle()
            onNodeWithTag("desktop-settings-pane-APPEARANCE").assertIsDisplayed()

            onNodeWithTag("settings-back-button").performClick()
            waitForIdle()
            onNodeWithTag("desktop-settings-pane-MAIN").assertIsDisplayed()
            onNodeWithTag("settings-back-button").performClick()
            waitForIdle()
            // Returning from Settings restores the exact caller (CHAT with compact drawer open!)
            assertFalse(nav.isSettingsOpen)
            assertTrue(nav.compactDrawerOpen)

            // Close drawer with Escape
            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertFalse(nav.compactDrawerOpen)

            // Deep links: reject Browser and Mini Apps, accept valid Codex chat link
            runOnIdle {
                assertFalse(nav.handleDeepLink("antigem://page/browser"))
                assertEquals(L.desktopNav.deepLinkBrowserBlocked, nav.deepLinkNotice)
                assertFalse(nav.handleDeepLink("antigem://miniapps"))
                assertEquals(L.desktopNav.deepLinkMiniAppsBlocked, nav.deepLinkNotice)
                assertEquals(AppViewMode.CHAT, nav.stack.activeMode)
                assertTrue(nav.handleDeepLink("antigem://chat/codex/t-2"))
            }
            waitUntil(timeoutMillis = 5000L) { workspace.codex.state.value.currentConversation?.id == "t-2" }

            // Back returns to t-1 caller
            runOnIdle { assertTrue(nav.back(nav.visitId)) }
            waitUntil(timeoutMillis = 5000L) { workspace.codex.state.value.currentConversation?.id == "t-1" }

            // Workspace switch with unsaved draft triggers unsaved buffer guard
            runOnIdle {
                nav.requestWorkspaceSwitch(Project(name = "beta", path = "/workspace/beta"))
            }
            waitForIdle()
            assertNotNull(nav.pendingGuard)
            onNodeWithTag("guard-stay").performClick()
            waitForIdle()
            assertNull(nav.pendingGuard)
            assertEquals("Keep across resize", workspace.codex.state.value.input?.committed?.text)

            // Resize back to WIDE and exercise inline search, advanced search, rename, archive, fork, delete
            runOnIdle { widthDp = 1320.dp }
            waitForIdle()
            onNodeWithTag("layout-wide").assertIsDisplayed()

            // Per-workspace panel widths stay independent per workspace key
            runOnIdle {
                nav.resizeSidebar(340, workspaceKey = "/workspace/alpha")
                nav.resizeSidebar(260, workspaceKey = "/workspace/beta")
                assertEquals(340, nav.panelState("/workspace/alpha").sidebarWidthDp)
                assertEquals(260, nav.panelState("/workspace/beta").sidebarWidthDp)
            }

            // Inline search filters history list, and closing restores original list
            onNodeWithTag("sidebar-search-activate").performClick()
            waitForIdle()
            onNodeWithTag("sidebar-search-input").performTextInput("Second")
            waitUntil(timeoutMillis = 5000L) {
                nav.searchList?.snapshot?.count == 1
            }
            onNodeWithTag("sidebar-advanced-search").performClick()
            waitForIdle()
            onNodeWithTag("desktop-search-dialog").assertIsDisplayed()
            onNodeWithTag("advanced-search-input").performTextClearance()
            onNodeWithTag("advanced-search-input").performTextInput("needle")
            waitForIdle()
            onNodeWithTag("advanced-search-messages-btn").performClick()
            waitUntil(timeoutMillis = 5000L) {
                dispatcher.rpcMethods.contains("thread/turns/list")
            }
            onNodeWithTag("advanced-search-close").performClick()
            waitForIdle()
            onNodeWithTag("sidebar-search-close").performClick()
            waitForIdle()
            assertNull(nav.searchList)

            runBlocking {
                workspace.codex.renameConversation("t-1", "Renamed via Desktop")
                withTimeout(5000) {
                    workspace.codex.state.first { s -> s.conversations.any { it.id == "t-1" && it.title == "Renamed via Desktop" } }
                }
                workspace.codex.forkConversation("t-1")
                withTimeout(5000) {
                    workspace.codex.state.first { it.currentConversation?.id == "fork-t-1" }
                }
                workspace.codex.setArchived("t-2", true)
                withTimeout(5000) {
                    workspace.codex.state.first { s -> s.conversations.any { it.id == "t-2" && it.archived } }
                }
                workspace.codex.deleteConversation("fork-t-1")
                withTimeout(5000) {
                    workspace.codex.state.first { s -> s.conversations.none { it.id == "fork-t-1" } }
                }
            }
        } finally {
            workspace.close()
            scope.cancel()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun settingsAppearanceControlsReflectLiveUpdatesInsideMovablePrimaryPane() = runDesktopComposeUiTest(width = 1360, height = 800) {
        val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
        val workspace = WorkspaceController(scope, roots, profiles, "fixture")
        val nav = DesktopNavigationController(scope, prefs, workspace, Placement.initial())
        try {
            var appearance by mutableStateOf(DesktopAppearancePrefs())
            nav.openSettings(DesktopNavigationController.SETTINGS_APPEARANCE, fromDrawer = false)

            setContent {
                DesktopTheme(prefs = appearance, effectsAvailableOverride = false) {
                    DesktopShell(
                        parent = null,
                        controller = workspace,
                        nav = nav,
                        preferences = prefs,
                        restored = Placement.initial(),
                        warning = null,
                        appearance = appearance,
                        onAppearanceChange = { appearance = it.normalized() },
                        selected = { _, _ -> },
                        quit = {},
                    )
                }
            }
            waitForIdle()

            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.SYSTEM}").assertIsSelected()
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.DARK}").assertIsNotSelected()

            // Selecting Dark must visibly select Dark and keep Dark selected when toggling Monet afterward
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.DARK}").performClick()
            waitForIdle()
            assertEquals(DesktopThemeMode.DARK, appearance.themeMode)
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.DARK}").assertIsSelected()
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.SYSTEM}").assertIsNotSelected()

            onNodeWithTag("settings-monet-switch").performClick()
            waitForIdle()
            assertTrue(appearance.monet)
            assertEquals(DesktopThemeMode.DARK, appearance.themeMode)
            onNodeWithTag("settings-monet-switch").assertIsOn()
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.DARK}").assertIsSelected()

            // Selecting Light updates selection again without losing Monet
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.LIGHT}").performClick()
            waitForIdle()
            assertEquals(DesktopThemeMode.LIGHT, appearance.themeMode)
            assertTrue(appearance.monet)
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.LIGHT}").assertIsSelected()
            onNodeWithTag("settings-theme-mode-${DesktopThemeMode.DARK}").assertIsNotSelected()
        } finally {
            workspace.close()
            scope.cancel()
        }
    }
}
