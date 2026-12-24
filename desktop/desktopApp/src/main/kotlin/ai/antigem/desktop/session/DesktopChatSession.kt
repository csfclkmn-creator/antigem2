package ai.antigem.desktop.session

import ai.antigem.data.devicelink.*
import ai.antigem.data.agent.AgentChatBackend
import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.queue.*
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.transport.Connection
import ai.antigem.desktop.transport.OwnerService
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.Conversation
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The selected implementation owns its streams in scope. No global current agent. */
internal fun interface DesktopAgentFactory {
    fun create(service: OwnerService, store: ChatSessionStore, scope: CoroutineScope): AgentChatBackend
}

/**
 * One window owns the writer until disposal or generation loss. Call once outside composition.
 * A second window/process must focus the existing writer or wait for it to finish.
 */
internal suspend fun <T> withDesktopChat(
    roots: DesktopRoots,
    owner: SessionOwner,
    connection: StateFlow<Connection>,
    factory: DesktopAgentFactory,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    use: suspend DesktopChatSession.() -> T,
): T {
    val attached = connection.value as? Connection.Attached ?: throw IOException("Disconnected")
    require(attached.service.owner == owner && owner.account != Account.SignedOut)
    val paths = roots.session(owner)
    return withContext(Dispatchers.IO) {
        val lockPath = paths.prepareDrafts().resolve("writer.lock")
        FileChannel.open(lockPath, CREATE, WRITE, NOFOLLOW_LINKS).use { channel ->
            val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
            if (lock == null) throw IOException("Session busy")
            lock.use {
                paths.prepareQueues()
                val journal = SessionJournal(owner, paths) { connection.value === attached }
                journal.restore()
                withContext(dispatcher) {
                    val lifetime = Job(coroutineContext.job)
                    val sessionScope = CoroutineScope(coroutineContext + lifetime)
                    try {
                        val window = coroutineContext.job
                        sessionScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            connection.first { it !== attached }
                            window.cancel(CancellationException("Session detached"))
                        }
                        ensureActive()
                        val session = DesktopChatSession(sessionScope, roots, attached.service, journal, factory) {
                            connection.value === attached
                        }
                        session.restore()
                        val result = session.use()
                        session.flush()
                        result
                    } finally {
                        lifetime.cancel()
                    }
                }
            }
        }
    }
}

/** Commands run on the injected serial UI dispatcher. Backend work shares this generation only. */
internal class DesktopChatSession(
    private val scope: CoroutineScope,
    private val roots: DesktopRoots,
    private val service: OwnerService,
    private val journal: SessionJournal,
    factory: DesktopAgentFactory,
    private val attached: () -> Boolean,
) {
    private val owner = service.owner
    /** Explicit window action only. The writer and transport generation must both still be live. */
    suspend fun <T> withDeviceLink(bridge: java.nio.file.Path, port: Int, bind: String = "127.0.0.1", use: suspend LinkSession.() -> T): T =
        coroutineScope {
            val window = coroutineContext.job
            val watcher = scope.coroutineContext.job.invokeOnCompletion { window.cancel() }
            try {
                val binding = LinkBinding(
                    java.util.UUID.fromString(owner.host.profile.value),
                    java.util.HexFormat.of().parseHex(owner.credentialKey(service.endpoint)),
                    service.generation,
                )
                LinkOwner.bind(binding, ::live, {
                    val state = roots.data.resolve("device-link")
                    privateDirectory(state)
                    LinkLaunch(bridge.toFile(), state.toFile(), port, bind).start(binding)
                }, use)
            } finally {
                watcher.dispose()
            }
        }

    private val store = ChatSessionStore()
    private val backend = factory.create(service, store, scope).also { require(it.kind == owner.kind) }
    private val fault = MutableStateFlow(false)
    private val composer = MutableStateFlow<Editor?>(null)
    val storageError = fault.asStateFlow()
    val editor = composer.asStateFlow()
    val activeAgent = store.activeAgent(scope, owner.kind)
    val currentConversation = backend.currentConversation
    val conversations = backend.conversations
    val messages = backend.messages
    val streaming = backend.isStreaming
    val error = backend.conversationError
    private fun live() = scope.isActive && attached()
    private fun checkLive() {
        if (!live()) throw CancellationException("Session detached")
    }

    private fun target(): QueueTarget? {
        val chat = currentConversation.value ?: return null
        if (!live() || chat.agent != owner.kind || chat.readOnly || journal.drafts.current?.id != chat.id) return null
        val turn = backend.queueTurn.value?.takeIf { it.chat == chat.id }
        return QueueTarget(
            owner.queueKey(chat.id), busy = streaming.value || chat.isRunning || turn != null,
            available = !backend.isLoadingConversation.value && !fault.value,
            failed = error.value != null, canSendNow = turn != null, turn = turn,
        )
    }

    val queue = MessageQueueManager(
        scope, journal, ::target,
        deliver = { key, delivery ->
            val now = target()
            if (now?.key == key && now.available && !now.busy)
                backend.sendMessage(delivery.message.text, delivery)
            else delivery.rejected()
        },
        storageError = { fault.value = true },
        interrupt = { key, turn, message ->
            val now = target()
            now?.key == key && now.turn == turn && backend.interruptForQueue(turn, message)
        },
    )

    internal suspend fun restore() {
        if (!queue.awaitRestore()) throw IOException("Cannot restore queue")
        checkLive()
        store.bindQueue(scope, { agent, id, failed, stopped ->
            if (live() && agent == owner.kind) queue.finished(agent, id, failed, stopped)
        }, ::adopt)
        scope.launch {
            merge(currentConversation, streaming, backend.queueTurn, backend.isLoadingConversation, error, fault)
                .conflate().collect { queue.refresh() }
        }
        journal.drafts.current?.let { activate(it) }
    }

    internal suspend fun flush() {
        checkLive()
        if (!queue.checkpoint().await()) throw IOException("Cannot save session")
        checkLive()
    }

    var input: DesktopComposer? = null
        private set

    private fun activate(entry: Editor) {
        input = DesktopComposer(entry)
        composer.value = entry
        store.newChatDraftId.value = entry.local?.id
        if (entry.local != null) backend.startNewChat(entry.local)
        else backend.selectConversation(entry.id)
        queue.refresh()
    }

    fun savedDrafts() = journal.drafts.entries.values.filter { it.message != null || it.local != null }

    /** Rename an unsent local draft in the owner journal without touching remote state. */
    suspend fun renameLocal(id: String, title: String): Boolean {
        checkLive()
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return false
        val book = journal.drafts
        val match = book.entries.entries.singleOrNull { it.value.id == id && it.value.local != null } ?: return false
        val updatedLocal = match.value.local!!.copy(title = trimmed)
        val updatedEntry = match.value.copy(local = updatedLocal)
        journal.drafts = book.copy(entries = book.entries + (match.key to updatedEntry))
        if (book.selected == match.key) {
            composer.value = updatedEntry
            val cur = store.currentConversation.value
            if (cur?.id == id) store.currentConversation.value = cur.copy(title = trimmed)
        }
        flush()
        return true
    }

    /** Remove a local unsent draft from the owner journal. */
    suspend fun deleteLocal(id: String): Boolean {
        checkLive()
        val book = journal.drafts
        val match = book.entries.entries.singleOrNull { it.value.id == id && it.value.local != null } ?: return false
        val remaining = book.entries - match.key
        val wasSelected = book.selected == match.key
        journal.drafts = Drafts(if (wasSelected) null else book.selected, remaining)
        if (wasSelected) {
            input = null
            composer.value = null
            if (store.newChatDraftId.value == id) store.newChatDraftId.value = null
            if (store.currentConversation.value?.id == id) store.currentConversation.value = null
        }
        flush()
        return true
    }

    /** Explicitly discard unsent text and attachments on the active draft (guarded by user confirmation). */
    suspend fun clearCurrentDraft() {
        checkLive()
        val book = journal.drafts
        val key = book.selected ?: return
        val entry = book.current ?: return
        val cleared = entry.copy(message = null, anchor = 0, cursor = 0)
        journal.drafts = book.copy(entries = book.entries + (key to cleared))
        composer.value = cleared
        input?.consumed()
        flush()
    }

    /** Suspend an unsent draft under its original local id. Only explicit native selections read history. */
    suspend fun select(id: String, local: Conversation? = null) {
        checkLive()
        require(local == null || local.id == id && local.agent == owner.kind && !local.isRunning && local.stepCount == 0)
        val book = journal.drafts
        val existing = book.entries.values.singleOrNull { it.id == id }
        require(local == null || existing == null || existing.local != null)
        val entry = existing ?: Editor(id, local)
        val key = owner.threadKey(id, entry.local != null)
        if (book.selected == key) return
        val retained = book.entries.filterValues {
            it.local != null || it.message != null || queue.hasQueue(owner.queueKey(it.id))
        }
        require(key in retained || retained.size < 200)
        journal.drafts = Drafts(key, retained + (key to entry))
        activate(entry)
        flush()
    }

    suspend fun edit(id: String, text: String, files: List<ChatAttachment>, anchor: Int = text.length, cursor: Int = anchor) {
        checkLive()
        val book = journal.drafts
        val entry = requireNotNull(book.current)
        require(entry.id == id && anchor in 0..text.length && cursor in 0..text.length)
        val previous = entry.message
        val item = when {
            files.isEmpty() && text.isEmpty() -> null
            previous == null -> PendingMessage(text, files.toList())
            previous.attachments == files -> previous.copy(text = text)
            else -> {
                // A restored chip can refer to spooled bytes. Re-index retained previews by
                // attachment id when chips move, never by their old position or filename.
                val chips = files.toList()
                val retained = previous.media.keys.map { previous.attachments[it].id }.toSet()
                val needsBytes = chips.any { it.id in retained && it.base64 == null }
                val originals = if (needsBytes) journal.read(previous).attachments.associateBy { it.id } else emptyMap()
                checkLive()
                if (journal.drafts !== book) {
                    // Thread adoption or a journal checkpoint can race the sidecar read.
                    val current = requireNotNull(journal.drafts.current)
                    require(current.message?.id == previous.id)
                    return edit(current.id, text, files, anchor, cursor)
                }
                PendingMessage(text, chips.map { chip ->
                    if (chip.base64 == null && chip.id in retained) chip.copy(base64 = originals.getValue(chip.id).base64)
                    else chip
                })
            }
        }
        val next = entry.copy(message = item, anchor = anchor, cursor = cursor)
        val entries = book.entries + (requireNotNull(book.selected) to next)
        require(QueueLimits.valid(entries.values.map { ChatQueue(owner.queueKey(it.id), listOfNotNull(it.message)) }))
        journal.drafts = book.copy(entries = entries)
        composer.value = next
        flush()
        if (composer.value === next) composer.value = journal.drafts.current
    }

    /** Use the revision shown in the composer. A second click cannot consume a newer draft. */
    suspend fun submit(expected: Editor): Boolean {
        checkLive()
        val book = journal.drafts
        val entry = book.current ?: return false
        if (expected != composer.value || entry.id != expected.id) return false
        val item = entry.message ?: return false
        val consumed = queue.submit(owner.queueKey(entry.id), item) {
            val cleared = entry.copy(message = null, anchor = 0, cursor = 0)
            journal.drafts = book.copy(entries = book.entries + (requireNotNull(book.selected) to cleared))
            composer.value = cleared
        }
        if (consumed) flush()
        return consumed
    }

    fun stop(turn: QueueTurn) {
        checkLive()
        if (target()?.turn != turn) return
        store.stop(queue, backend)
    }

    /** Stops the active reply on screen even before a turn token arrives or while awaiting approval. */
    fun stopActive() {
        checkLive()
        if (!streaming.value && currentConversation.value?.isRunning != true) return
        store.stop(queue, backend)
    }

    private fun adopt(agent: AgentKind, from: String, to: String) {
        if (!live() || agent != owner.kind) return
        val book = journal.drafts
        val old = book.entries.entries.singleOrNull { it.value.id == from } ?: return
        val key = owner.threadKey(to, false)
        if (old.key == key) return
        if (book.entries.any { it.key != old.key && it.value.id == to }) {
            fault.value = true
            return
        }
        // Message ids own the sidecars. Moving the reference leaves large files untouched.
        val next = old.value.copy(id = to, local = null)
        val selected = book.selected == old.key
        journal.drafts = Drafts(if (selected) key else book.selected, book.entries - old.key + (key to next))
        if (selected) {
            composer.value = next
            store.newChatDraftId.value = null
            val current = store.currentConversation.value
            if (current?.id == from) store.currentConversation.compareAndSet(current, current.copy(id = to, sessionId = to))
        }
        queue.rekey(agent, from, to)
        queue.checkpoint()
    }
}
