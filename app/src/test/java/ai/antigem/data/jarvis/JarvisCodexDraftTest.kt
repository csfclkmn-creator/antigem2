package ai.antigem.data.jarvis

import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.codex.AndroidCodexBackendHost
import ai.antigem.data.agent.codex.CodexBackendHost
import ai.antigem.data.agent.codex.CodexBridgeClient
import ai.antigem.data.agent.codex.CodexBridgeTransport
import ai.antigem.data.agent.codex.CodexChatBackend
import ai.antigem.data.agent.codex.CodexJson
import ai.antigem.data.agent.codex.CodexPolicy
import ai.antigem.data.agent.codex.CodexSettings
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.remote.PromptExpansion
import ai.antigem.domain.model.AgentKind
import android.app.Application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JarvisCodexDraftTest {
    private val thread = "01912345-1234-7123-8123-123456789abc"

    private val settings = object : CodexSettings {
        override val model = MutableStateFlow("")
        override val effort = MutableStateFlow("")
        override val permissionMode = MutableStateFlow(CodexPolicy.MODE_AUTO)
        override fun setModel(id: String) { model.value = id }
        override fun setEffort(effort: String) { this.effort.value = effort }
        override fun setPermissionMode(mode: String) { permissionMode.value = mode }
    }

    @Test
    fun regularCodexDraftStaysOutsideJarvis() = runTest {
        val draft = "codex-new-regular"
        val host = AndroidCodexBackendHost(Application())
        var published = false
        host.publishDraft(draft, thread) { published = true }
        assertTrue(published)
        assertFalse(JarvisManagers.isTextManager(thread))
        assertFalse(JarvisPreferences.isJarvisChat(thread))
        val prompt = PromptExpansion.hidden("Example $draft") + "Message"
        assertEquals(prompt, host.promptForThread(draft, thread, prompt))
    }

    @Test
    fun fastFollowUpUsesOneThreadAndKeepsJarvisOwnership() = runTest {
        val calls = mutableListOf<JsonObject>()
        val transport = object : CodexBridgeTransport {
            override fun baseHttpUrl() = "http://localhost"
            override val httpClient = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val call = request.body?.let { body ->
                    val buffer = Buffer()
                    body.writeTo(buffer)
                    CodexJson.parseToJsonElement(buffer.readUtf8()).obj()!!.also { calls.add(it) }
                }
                val result = when (call.str("method")) {
                    "thread/start" -> """{"thread":{"id":"$thread"}}"""
                    "turn/start" -> """{"turn":{"id":"first"}}"""
                    else -> """{"data":[]}"""
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("""{"success":true,"result":$result}""".toResponseBody()).build()
            }.build()
            override val wsClient = httpClient
        }
        val store = ChatSessionStore()
        val android = AndroidCodexBackendHost(Application())
        val host = object : CodexBackendHost {
            override suspend fun publishDraft(draftId: String, threadId: String, publish: () -> Unit) {
                android.publishDraft(draftId, threadId) {
                    assertTrue(JarvisManagers.isTextManager(threadId))
                    publish()
                }
            }
            override fun promptForThread(draftId: String, threadId: String, prompt: String) =
                android.promptForThread(draftId, threadId, prompt)
        }
        val worker = StandardTestDispatcher(testScheduler)
        val client = CodexBridgeClient(transport, StandardTestDispatcher(testScheduler))
        val backend = CodexChatBackend(backgroundScope, store, settings, client, host, worker = worker)
        backend.startNewChat()
        val draft = store.currentConversation.value!!.id
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            JarvisManagers.registerTextChat(draft, AgentKind.CODEX, speak = true)
            JarvisManagers.update(draft) { it.copy(bootFor = "guide", lastSentAt = 10L) }
            JarvisManagers.setStatus(draft, "Working")
            val manager = JarvisManagers.of(draft)
            val note = PromptExpansion.hidden("manager_id=$draft\n<mission_brief manager_id=\"$draft\">")
            // Both messages capture the draft before the worker gets a thread/start response.
            backend.sendMessage(note + "First")
            backend.sendMessage(note + "Keep this literal $draft")
            assertTrue(backend.loadMessages(draft).isEmpty())
            assertTrue(client.rpc("thread/turns/list", buildJsonObject { put("threadId", draft) }).isFailure)
            assertTrue(calls.isEmpty())
            runCurrent()

            assertEquals(thread, store.currentConversation.value?.id)
            assertEquals(manager.copy(key = thread), JarvisManagers.get(thread))
            assertEquals("Working", JarvisManagers.status.value[thread])
            assertFalse(JarvisManagers.isTextManager(draft))
            assertFalse(JarvisPreferences.isJarvisChat(draft))
            assertTrue(JarvisPreferences.isJarvisChat(thread))
            assertEquals(JarvisManagers.Caller(thread, true), JarvisManagers.resolveCaller(thread))
            backend.loadMessages(draft)
            assertEquals(listOf("thread/start", "turn/start", "thread/queue/add", "thread/queue/list", "thread/turns/list"),
                calls.map { it.str("method") })
            calls.drop(1).forEach { assertEquals(thread, it.o("params").str("threadId")) }
            val prompts = calls.mapNotNull { it.o("params").a("input")?.first().obj().str("text") }
            val realNote = note.replace(draft, thread)
            assertEquals(listOf(realNote + "First", realNote + "Keep this literal $draft"), prompts)
        } finally {
            Dispatchers.resetMain()
            for (id in listOf(draft, thread)) {
                JarvisManagers.remove(id)
                JarvisPreferences.removeChatId(id)
            }
        }
    }
}
