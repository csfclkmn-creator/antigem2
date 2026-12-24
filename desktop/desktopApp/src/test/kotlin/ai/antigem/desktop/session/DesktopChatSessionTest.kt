package ai.antigem.desktop.session

import ai.antigem.data.devicelink.*
import ai.antigem.data.agent.AgentChatBackend
import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.queue.*
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.transport.*
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.Conversation
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal class DesktopChatSessionTest {
    @get:Rule val temp = TemporaryFolder()
    private val roots get() = DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap())
    private val owner = fixture()
    private val draft = Conversation(id = "local-id", agent = owner.kind)
    private val image = ChatAttachment(name = "preview", path = "", base64 = "YWJj")
    private val ref = ChatAttachment(name = "file", path = "/project/file", reference = true)
    private val files = listOf(ref, image)
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)

    @Test fun linkedOwnersWithIdenticalProjectsAndThreads() {
        fun channel(hex: String) = PeerConnection(
            PeerScope(owner.host.profile.value, "a".repeat(64), hex.repeat(64), "d".repeat(64)),
            hex.repeat(64), "quic", false, Long.MAX_VALUE, PeerRole.PAIRED, true,
        )
        val a = channel("b")
        val b = channel("c")
        val channels = MutableStateFlow(mapOf(a.peer to a, b.peer to b))
        fun linked(c: PeerConnection) = owner.copy(host = owner.host.copy(installation = InstallationId(c.peer)))
        val first = linked(a)
        val second = linked(b)
        val chat = "same"
        assertNotEquals(first.queueKey(chat), second.queueKey(chat))
        assertNotEquals(roots.session(first).cache, roots.session(second).cache)
        assertNotEquals(roots.session(first).queues, roots.session(second).queues)
        val one = first.subscribe(channels, chat)
        val two = second.subscribe(channels, chat)
        assertNotEquals(one.resume(a).resource, two.resume(b).resource)
        assertThrows(PairFailure::class.java) { one.resume(b) }
        channels.value = mapOf(b.peer to b)
        assertThrows(PairFailure::class.java) { one.resume(a) }
        assertTrue(two.accept(b, 10, true) {})
        assertThrows(IllegalArgumentException::class.java) {
            second.copy(host = second.host.copy(profile = ProfileId.new())).subscribe(channels, chat)
        }
    }

    private class Service(override val owner: SessionOwner) : OwnerService {
        override val generation = 1L
        override val endpoint = EndpointId.new()
        override val hubState = MutableStateFlow(HubState.READY)
        override suspend fun projects() = emptyList<Project>()
        override suspend fun signedIn() = true
        override suspend fun cancelInvocation(cascadeId: String) = Unit
        override fun openCodeEvents() = emptyFlow<String>()
    }

    private class Backend(val store: ChatSessionStore, val scope: CoroutineScope) : AgentChatBackend {
        override val kind = ai.antigem.domain.model.AgentKind.CODEX
        override val conversations = store.conversations
        override val currentConversation = store.currentConversation
        override val messages = store.messages
        override val conversationError = store.conversationError
        override val isStreaming = MutableStateFlow(false)
        override val queueTurn = MutableStateFlow<QueueTurn?>(null)
        override val isLoadingConversation = MutableStateFlow(false)
        val reads = mutableListOf<String>()
        val sent = Channel<QueueDelivery>(Channel.UNLIMITED)
        val stops = mutableListOf<QueueTurn?>()
        override fun startNewChat(draft: Conversation?) { currentConversation.value = requireNotNull(draft) }
        override fun selectConversation(id: String) {
            reads += id
            currentConversation.value = Conversation(id = id, agent = kind)
        }
        override fun sendMessage(content: String, delivery: QueueDelivery?) {
            sent.trySend(requireNotNull(delivery))
        }
        override fun stopStreaming() { stops += queueTurn.value }
        override suspend fun interruptForQueue(turn: QueueTurn, message: PendingMessage): Boolean {
            if (turn != queueTurn.value) return false
            stopStreaming()
            return true
        }
        override fun deleteConversation(id: String) = error("unexpected")
        override fun forkConversation(id: String) = error("unexpected")
        override fun retryConnections() = error("unexpected")
        override fun onAppForegrounded() = Unit
    }

    private class Window(val owner: SessionOwner) {
        val state = MutableStateFlow<Connection>(Connection.Attached(Service(owner)))
        lateinit var backend: Backend
        var created = 0
        val factory = DesktopAgentFactory { _, store, scope ->
            created++
            Backend(store, scope).also { backend = it }
        }
    }

    private suspend fun open(window: Window, block: suspend DesktopChatSession.() -> Unit) =
        withTimeout(10_000) { withDesktopChat(roots, window.owner, window.state, window.factory, dispatcher, block) }

    @Test fun unsentDraftRestoresCursorAndMediaWithoutReadingHistory() = runBlocking {
        open(Window(owner)) {
            select(draft.id, draft)
            edit(draft.id, "hello", files, 4, 1)
            select("native")
            select(draft.id)
        }
        val window = Window(owner)
        open(window) {
            assertEquals(draft, currentConversation.value)
            assertTrue(window.backend.reads.isEmpty())
            val saved = editor.value!!
            assertEquals(4, saved.anchor)
            assertEquals(1, saved.cursor)
            val chips = saved.message!!.attachments
            assertNull(chips.last().base64)
            edit(draft.id, "changed", chips)
            assertFalse(submit(saved))
            edit(draft.id, "changed", chips.reversed())
            val edited = editor.value!!
            assertTrue(submit(edited))
            assertFalse(submit(edited))
            val delivery = window.backend.sent.receive()
            assertEquals(files.reversed(), delivery.message.attachments)
            assertEquals("changed", delivery.message.text)
            delivery.accepted()
            queue.view.first { it == null }
            assertTrue(window.backend.sent.tryReceive().isFailure)
        }
    }

    @Test fun disconnectBeforeAckRetainsReservationAndIgnoresOldCompletion() = runBlocking {
        val first = Window(owner)
        lateinit var delivery: QueueDelivery
        val job = launch {
            open(first) {
                select(draft.id, draft)
                edit(draft.id, "review", files)
                submit(editor.value!!)
                delivery = first.backend.sent.receive()
                first.state.value = Connection.Attached(Service(owner))
                awaitCancellation()
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(first.backend.scope.isActive)
        val second = Window(owner)
        open(second) {
            delivery.accepted()
            first.backend.store.onThreadMoved(owner.kind, draft.id, "wrong")
            first.backend.store.onTurnEnded(owner.kind, draft.id, false, false)
            assertEquals(draft.id, editor.value!!.id)
            val q = queue.view.value!!.queue
            assertEquals(QueuePause.UNCONFIRMED, q.paused)
            assertEquals(delivery.message.id, q.items.single().id)
            queue.pause(q.key, false)
            queue.send(q.key, q.items.single().id)
            assertEquals(QueuePause.UNCONFIRMED, queue.view.value!!.queue.paused)
            assertFalse(queue.view.value!!.autoReady)
            queue.reconciled(q.key, q.items, setOf(delivery.message.id))
            assertNull(queue.view.value)
            assertTrue(second.backend.sent.tryReceive().isFailure)
        }
    }

    @Test fun adoptionMovesSelectionDraftAndOrderedQueueOnce() = runBlocking {
        val first = Window(owner)
        open(first) {
            select(draft.id, draft)
            first.backend.isStreaming.value = true
            for (text in listOf("one", "two")) {
                edit(draft.id, text, files)
                assertTrue(submit(editor.value!!))
            }
            edit(draft.id, "next", files)
            val before = roots.session(owner).queues.toFile().listFiles()!!.associate { it.name to it.lastModified() }
            val q = queue.view.value!!.queue
            queue.move(q.key, q.items.last().id, -1)
            repeat(2) { first.backend.store.onThreadMoved(owner.kind, draft.id, "native") }
            editor.first { it?.id == "native" }
            flush()
            assertEquals(before, roots.session(owner).queues.toFile().listFiles()!!.associate { it.name to it.lastModified() })
        }
        val second = Window(owner)
        open(second) {
            assertEquals(listOf("native"), second.backend.reads)
            assertEquals("next", editor.value!!.message!!.text)
            val q = queue.view.value!!.queue
            assertEquals(owner.queueKey("native"), q.key)
            assertEquals(listOf("two", "one"), q.items.map { it.text })
            assertEquals(QueuePause.RESTORED, q.paused)
            queue.send(q.key, q.items.first().id)
            val sent = second.backend.sent.receive()
            assertEquals(files, sent.message.attachments)
            sent.rejected()
            queue.view.first { it?.queue?.paused == QueuePause.UNCONFIRMED }
        }
    }

    @Test fun competingWriterRefusedAndOtherAccountsAndHostsStayIndependent() = runBlocking {
        val first = Window(owner)
        open(first) {
            select(draft.id, draft)
            edit(draft.id, "private", files)
            val duplicate = Window(owner)
            assertTrue(runCatching { open(duplicate) {} }.exceptionOrNull() is IOException)
            assertEquals(0, duplicate.created)
            for (other in listOf(
                owner.copy(account = Account.Provider("provider", AccountId("two"))),
                owner.copy(host = owner.host.copy(installation = InstallationId("second"))),
                owner.copy(host = owner.host.copy(profile = ProfileId.new())),
            )) {
                val otherWindow = Window(other)
                open(otherWindow) {
                    assertNull(editor.value)
                    select(draft.id, draft)
                    assertNull(editor.value!!.message)
                    assertNull(queue.view.value)
                }
                assertFalse(otherWindow.backend.scope.isActive)
                assertTrue(first.backend.scope.isActive)
            }
            assertEquals(1, first.created)
        }
    }

    @Test fun ambiguousLegacyIndexAndCopiedSnapshotAreQuarantined() = runBlocking {
        val legacy = roots.session(owner).prepareQueues().resolve("index.json")
        val body = """[{"key":{"agent":"CODEX","chat":"id","server":"local"}}]"""
        Files.writeString(legacy, body)
        val window = Window(owner)
        assertTrue(runCatching { open(window) {} }.exceptionOrNull() is IOException)
        assertEquals(body, Files.readString(legacy))
        assertEquals(0, window.created)
        val source = fixture()
        open(Window(source)) { select("one") }
        val destination = fixture()
        val copy = roots.session(destination).prepareDrafts().resolve("session.index")
        val original = roots.session(source).drafts.resolve("session.index")
        Files.copy(original, copy)
        assertTrue(runCatching { open(Window(destination)) {} }.exceptionOrNull() is IOException)
        assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(copy))
    }

    @Test fun storageFailurePreventsDispatch() = runBlocking {
        val window = Window(owner)
        val result = runCatching {
            open(window) {
                select("chat")
                edit("chat", "keep", files)
                val path = roots.session(owner).drafts.resolve("session.index")
                Files.move(path, path.resolveSibling("backup"))
                Files.createDirectory(path)
                try {
                    submit(editor.value!!)
                } finally {
                    assertTrue(window.backend.sent.tryReceive().isFailure)
                }
            }
        }
        assertTrue(result.exceptionOrNull() is IOException)
        val path = roots.session(owner).drafts.resolve("session.index")
        Files.delete(path)
        Files.move(path.resolveSibling("backup"), path)
        open(Window(owner)) { assertEquals("keep", editor.value!!.message!!.text) }
    }

    @Test fun stopRequiresExactLiveTurnAndAuxiliaryCallbacksAreIsolated() = runBlocking {
        val window = Window(owner)
        open(window) {
            select("chat")
            val token = QueueTurn("chat", "reply")
            window.backend.queueTurn.value = token
            edit("chat", "queued", files)
            submit(editor.value!!)
            ChatSessionStore().onTurnEnded(owner.kind, "chat", false, false)
            assertTrue(queue.view.value!!.queue.awaitingTurn)
            stop(token.copy(id = "previous"))
            assertTrue(window.backend.stops.isEmpty())
            stop(token)
            assertEquals(listOf(token), window.backend.stops)
            assertEquals(QueuePause.STOPPED, queue.view.value!!.queue.paused)
        }
    }

    @Test fun staleBindingOrSignedOutOwnerCannotConstructAgent() = runBlocking {
        val stale = Window(owner)
        stale.state.value = Connection.Attached(Service(fixture()))
        val signedOut = Window(owner.copy(account = Account.SignedOut))
        for (window in listOf(stale, signedOut)) {
            assertTrue(runCatching { open(window) {} }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(0, window.created)
        }
    }

    @Test fun lostConnectionDuringInterruptDoesNotReplayStopOrReplacement() = runBlocking {
        val first = Window(owner)
        val turn = QueueTurn("native", "running")
        val job = launch {
            open(first) {
                select(turn.chat)
                first.backend.queueTurn.value = turn
                edit(turn.chat, "replacement", files)
                assertTrue(submit(editor.value!!))
                val q = queue.view.value!!.queue
                queue.send(q.key, q.items.single().id, confirmedTurn = turn)
                while (first.backend.stops.isEmpty()) yield()
                first.state.value = Connection.Disconnected
                awaitCancellation()
            }
        }
        job.join()
        assertEquals(listOf(turn), first.backend.stops)
        assertTrue(first.backend.sent.tryReceive().isFailure)
        val second = Window(owner)
        open(second) {
            val view = queue.view.value!!
            assertEquals(QueuePause.UNCONFIRMED, view.queue.paused)
            assertNull(view.turn)
            assertFalse(view.canSendNow)
            assertTrue(second.backend.stops.isEmpty())
            assertTrue(second.backend.sent.tryReceive().isFailure)
        }
    }
}
