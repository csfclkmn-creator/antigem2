package ai.antigem.data.agent.queue

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class QueueSettings(
    val enabled: Boolean = true,
    val automatic: Boolean = true,
    val delaySeconds: Int = 1,
    val persist: Boolean = true,
    val pauseOnStop: Boolean = true,
    val pauseOnError: Boolean = true,
    val steerCodex: Boolean = false
)

@Serializable
data class QueueKey(val agent: AgentKind, val chat: String, val server: String)

@Serializable
data class PendingMessage(
    val text: String,
    val attachments: List<ChatAttachment>,
    val id: String = UUID.randomUUID().toString(),
    val media: Map<Int, Int> = emptyMap(),
    // A composer send can steer only the turn that was active when Send was pressed.
    @kotlinx.serialization.Transient val steerTurn: QueueTurn? = null
)

internal fun canSteerMessage(text: CharSequence) = !text.trimStart().startsWith('/')

enum class QueueDecision { SEND, QUEUED, FULL }

enum class QueuePause { USER, STOPPED, ERROR, RESTORED, UNCONFIRMED, STORAGE }

@Serializable
data class ChatQueue(
    val key: QueueKey,
    val items: List<PendingMessage> = emptyList(),
    val automatic: Boolean? = null,
    val paused: QueuePause? = null,
    val sending: String? = null,
    val awaitingTurn: Boolean = true
)

/** Identity of a running reply. Never persisted. */
data class QueueTurn(val chat: String, val id: String)

data class QueueTarget(
    val key: QueueKey,
    val busy: Boolean,
    val available: Boolean,
    val failed: Boolean = false,
    val completedHistory: Boolean = false,
    val canSendNow: Boolean = false,
    val turn: QueueTurn? = null,
    val canSteer: Boolean = false
) {
    val steerTurn get() = turn.takeIf { key.agent == AgentKind.CODEX && available && busy && canSteer }

    fun accepts(steerTurn: QueueTurn?) = available && if (steerTurn == null) !busy else this.steerTurn == steerTurn
}

data class QueueView(
    val queue: ChatQueue,
    val automatic: Boolean,
    val canSend: Boolean,
    val available: Boolean,
    val canSendNow: Boolean = canSend,
    val turn: QueueTurn? = null,
    val steerTurn: QueueTurn? = null
) {
    val autoReady get() = automatic && canSend && queue.paused == null && !queue.awaitingTurn
}

internal enum class QueueDeliveryResult { ACCEPTED, UNCONFIRMED, DEFERRED }

/** Only a positive response from the backend retires the item. A timeout needs human review. */
class QueueDelivery(
    val message: PendingMessage,
    val immediate: Boolean = false,
    val steerTurn: QueueTurn? = null
) {
    internal val result = CompletableDeferred<QueueDeliveryResult>()
    fun accepted() { result.complete(QueueDeliveryResult.ACCEPTED) }
    fun rejected() { result.complete(QueueDeliveryResult.UNCONFIRMED) }
    internal fun defer() { result.complete(QueueDeliveryResult.DEFERRED) }
}

interface QueueStorage {
    /** Hosts with a transactional session index wait for a persisted reservation before dispatch. */
    val durableReservations: Boolean get() = false
    fun settings(): QueueSettings
    fun configure(settings: QueueSettings)
    suspend fun load(): List<ChatQueue>
    suspend fun save(queues: List<ChatQueue>, persist: Boolean): List<PendingMessage>
    suspend fun read(item: PendingMessage): PendingMessage = item
}

/**
 * Owned by one chat session. All mutations are on its main scope. A send reserves one immutable
 * item before any asynchronous work. The backend gets its own attachments, never the editor's.
 */
class MessageQueueManager(
    private val scope: CoroutineScope,
    private val storage: QueueStorage,
    private val target: () -> QueueTarget?,
    private val deliver: (QueueKey, QueueDelivery) -> Unit,
    private val storageError: () -> Unit,
    private val interrupt: suspend (QueueKey, QueueTurn, PendingMessage) -> Boolean = { _, _, _ -> false }
) {
    private val prefs = MutableStateFlow(storage.settings())
    val settings = prefs.asStateFlow()
    private val queues = mutableMapOf<QueueKey, ChatQueue>()
    private val visible = MutableStateFlow<QueueView?>(null)
    val view = visible.asStateFlow()
    private val composerCanSteer = MutableStateFlow(false)
    val canSteerFromComposer = composerCanSteer.asStateFlow()
    private var open: QueueKey? = null
    private var returning = false
    private var editing: String? = null
    private var loaded = false
    private val forgotten = mutableSetOf<QueueKey>()
    private val writes = Channel<Unit>(Channel.CONFLATED)
    private var timer: Job? = null
    private val mediaRead = Mutex()
    private val currentTarget = MutableStateFlow<QueueTarget?>(null)
    private val interrupting = mutableMapOf<QueueKey, String>()

    private val restoredSignal = if (storage.durableReservations) CompletableDeferred<Boolean>() else null
    private var pendingCommit: CompletableDeferred<Boolean>? = null

    internal suspend fun awaitRestore() = restoredSignal?.await() ?: loaded

    /** Include host metadata edits in the next atomic queue snapshot. */
    internal fun checkpoint(): Deferred<Boolean> {
        check(loaded && restoredSignal != null)
        val commit = pendingCommit ?: CompletableDeferred<Boolean>().also { pendingCommit = it }
        writes.trySend(Unit)
        return commit
    }

    init {
        scope.launch {
            val restored = try {
                storage.load()
            } catch (e: java.io.IOException) {
                storageError()
                restoredSignal?.complete(false)
                return@launch
            }
            if (prefs.value.persist) for (q in restored) {
                if (q.key in forgotten || q.items.isEmpty()) continue
                val added = queues[q.key]?.items.orEmpty()
                queues[q.key] = q.copy(
                    items = q.items + added, sending = null, awaitingTurn = false,
                    paused = when {
                        q.sending != null || q.paused == QueuePause.UNCONFIRMED -> QueuePause.UNCONFIRMED
                        restoredSignal != null && q.paused != null -> q.paused
                        else -> QueuePause.RESTORED
                    }
                )
            }
            forgotten.clear()
            loaded = true
            restoredSignal?.complete(true)
            refresh()
            for (signal in writes) {
                val commit = pendingCommit
                pendingCommit = null
                val snapshot = queues.values.toList()
                try {
                    val staged = storage.save(snapshot, prefs.value.persist).associateBy { it.id }
                    // Edits may have happened while writing. Only swap the immutable attachment payloads.
                    if (staged.isNotEmpty()) {
                        queues.entries.forEach { entry ->
                            val q = entry.value
                            entry.setValue(q.copy(items = q.items.map { item ->
                                staged[item.id]?.let { item.copy(attachments = it.attachments, media = it.media) } ?: item
                            }))
                        }
                        refresh()
                    }
                    commit?.complete(true)
                } catch (e: java.io.IOException) {
                    commit?.complete(false)
                    storageError()
                    queues.keys.toList().forEach { key ->
                        queues[key]?.let {
                            if (it.paused != QueuePause.UNCONFIRMED) queues[key] = it.copy(paused = QueuePause.STORAGE)
                        }
                    }
                    refresh()
                }
            }
        }
    }

    fun configure(value: QueueSettings) {
        require(restoredSignal == null || value.persist) { "Durable sessions require a reservation journal" }
        val old = prefs.value
        prefs.value = value.copy(delaySeconds = value.delaySeconds.coerceIn(0, 10))
        storage.configure(prefs.value)
        if (value.automatic != old.automatic || !value.enabled) {
            queues.keys.toList().forEach { key -> queues[key] = queues.getValue(key).copy(automatic = null) }
        }
        if (old.enabled && old.steerCodex && (!value.enabled || !value.steerCodex)) {
            queues.replaceAll { _, queue ->
                queue.copy(items = queue.items.map { if (it.steerTurn != null) it.copy(steerTurn = null) else it })
            }
        }
        timer?.cancel()
        changed()
    }

    /** Called by the composer before expansion, uploads have already finished. */
    fun enqueueIfNeeded(text: String, attachments: List<ChatAttachment>): QueueDecision {
        if (!prefs.value.enabled || (text.isBlank() && attachments.isEmpty())) return QueueDecision.SEND
        val t = target() ?: return QueueDecision.SEND
        val q = queues[t.key]
        if (q == null && !t.busy) return QueueDecision.SEND
        if (!loaded || attachments.size > 32) return QueueDecision.FULL
        val steer = t.steerTurn.takeIf { prefs.value.steerCodex && q?.paused == null && canSteerMessage(text) }
        val item = PendingMessage(text, attachments.toList(), steerTurn = steer)
        if (!append(t.key, item)) return QueueDecision.FULL
        changed()
        return QueueDecision.QUEUED
    }

    private fun append(key: QueueKey, item: PendingMessage): Boolean {
        val current = queues[key] ?: ChatQueue(key)
        val next = current.copy(items = current.items + item)
        if (!fits(next)) return false
        queues[key] = next
        return true
    }

    /** Transfer the composer entry and reserve even the first idle send in the same snapshot. */
    internal fun submit(key: QueueKey, item: PendingMessage, consume: () -> Unit): Boolean {
        val t = target() ?: return false
        if (restoredSignal == null || !loaded || !t.available || t.key != key || !prefs.value.persist ||
            (item.text.isBlank() && item.attachments.isEmpty())) return false
        val immediate = !t.busy && queues[key] == null
        if ((!immediate && !prefs.value.enabled) || editing != null || !append(key, item)) return false
        consume()
        changed()
        if (immediate) send(key, item.id)
        return true
    }

    /** Keep a recoverable copy before a destructive thread revert. Only the caller can resume it. */
    internal suspend fun stageRetry(item: PendingMessage): Boolean {
        val t = target() ?: return false
        if (restoredSignal == null || !loaded || !t.available || t.busy || queues[t.key] != null ||
            !prefs.value.persist || !append(t.key, item)) return false
        pause(t.key, true)
        return checkpoint().await() && target()?.key == t.key
    }

    internal fun hasQueue(key: QueueKey) = key in queues

    private fun fits(q: ChatQueue) = QueueLimits.valid(queues.values.filter { it.key != q.key } + q)

    private fun changed() {
        writes.trySend(Unit)
        refresh()
    }

    /** Re-read the selected backend, including on the last instruction before dispatch. */
    fun refresh() {
        val t = if (queues.isNotEmpty() || prefs.value.steerCodex) target() else null
        composerCanSteer.value = loaded && prefs.value.enabled && prefs.value.steerCodex &&
            t != null && t.steerTurn != null && queues[t.key]?.paused == null
        if (queues.isEmpty()) {
            currentTarget.value = null
            visible.value = null
            timer?.cancel()
            return
        }
        currentTarget.value = t
        if (open != t?.key) {
            open?.let { interrupting.remove(it) }
            open = t?.key
            editing = null
            returning = t?.busy != true
        }
        var q = queues[t?.key]
        if (t == null || q == null) {
            returning = false
            visible.value = null
            timer?.cancel()
            return
        }
        // Detached chats can miss the terminal event. Only a loaded, finished reply is evidence.
        if (returning && t.available && !t.busy) {
            returning = false
            if ((t.completedHistory || t.failed) && q.awaitingTurn && q.sending == null) {
                q = q.copy(awaitingTurn = false, paused = if (t.failed && prefs.value.pauseOnError) QueuePause.ERROR else q.paused)
                queues[t.key] = q
            }
        }
        val held = restoredSignal != null && q.paused == QueuePause.UNCONFIRMED
        val ready = loaded && !held && t.available && q.sending == null && editing == null
        val steer = t.steerTurn.takeIf { ready }
        if (steer != null && composerCanSteer.value && q.paused == null) {
            val item = q.items.firstOrNull { it.steerTurn == steer }
            if (item != null) {
                dispatch(t.key, item.id, auto = false, confirmedTurn = null, steerTurn = steer, fromComposer = true)
                return
            }
        }
        val v = QueueView(q, prefs.value.enabled && (q.automatic ?: prefs.value.automatic),
            ready && !t.busy, t.available, ready && (!t.busy || t.canSendNow), t.turn, steer)
        val previous = visible.value
        visible.value = v
        if (!v.autoReady) {
            timer?.cancel()
        } else if (timer?.isActive != true || previous?.queue?.items?.firstOrNull() != q.items.first()) {
            timer?.cancel()
            val item = q.items.first()
            timer = scope.launch {
                // Always allow the backend's terminal event and the last transcript frame to settle.
                delay(maxOf(250L, prefs.value.delaySeconds * 1000L))
                if (visible.value?.autoReady == true && queues[t.key]?.items?.firstOrNull() == item)
                    send(t.key, item.id, auto = true)
            }
        }
    }

    fun finished(agent: AgentKind, chat: String, failed: Boolean = false, stopped: Boolean = false, userStop: Boolean = false) {
        val key = queues.keys.singleOrNull { it.agent == agent && it.chat == chat } ?: return
        // The old reply ending is part of Stop and send. Only the replacement releases the next row.
        if (userStop) interrupting.remove(key)
        else if (key in interrupting) {
            refresh()
            return
        }
        val q = queues.getValue(key)
        val reason = when {
            stopped && prefs.value.pauseOnStop -> QueuePause.STOPPED
            !stopped && failed && prefs.value.pauseOnError -> QueuePause.ERROR
            else -> null
        }
        queues[key] = q.copy(awaitingTurn = false, paused = q.paused ?: reason)
        changed()
    }

    fun rekey(agent: AgentKind, old: String, new: String) {
        val key = queues.keys.singleOrNull { it.chat == old && it.agent == agent } ?: return
        val moved = key.copy(chat = new)
        val q = queues.remove(key) ?: return
        queues[moved] = q.copy(key = moved, items = q.items + queues[moved]?.items.orEmpty())
        changed()
    }

    fun forget(key: QueueKey) {
        if (!loaded) forgotten += key
        queues.remove(key)
        changed()
    }

    private fun update(key: QueueKey, action: (ChatQueue) -> ChatQueue) {
        val q = queues[key] ?: return
        val next = action(q)
        if (next.items.isEmpty()) queues.remove(key) else queues[key] = next
        changed()
    }

    fun mode(key: QueueKey, automatic: Boolean) = update(key) { it.copy(automatic = automatic) }
    fun pause(key: QueueKey, pause: Boolean) = update(key) {
        if (restoredSignal != null && it.paused == QueuePause.UNCONFIRMED) it
        else if (pause) it.copy(paused = QueuePause.USER)
        else it.copy(paused = null, awaitingTurn = target()?.busy == true)
    }

    /** Only after matching the held rows against history. Keep the queue paused for explicit action. */
    internal fun reconciled(key: QueueKey, reviewed: List<PendingMessage>, delivered: Set<String>) {
        val q = queues[key] ?: return
        if (key != target()?.key || q.paused != QueuePause.UNCONFIRMED || q.items != reviewed || q.sending != null) return
        update(key) { it.copy(items = it.items.filterNot { item -> item.id in delivered }, paused = QueuePause.USER) }
    }

    fun editing(id: String?) {
        editing = id
        refresh()
    }

    fun edit(key: QueueKey, id: String, text: String): Boolean {
        val q = queues[key] ?: return false
        val next = q.copy(items = q.items.map {
            if (it.id == id && id != q.sending && (text.isNotBlank() || it.attachments.isNotEmpty())) it.copy(text = text, steerTurn = null)
            else it
        })
        if (!fits(next)) return false
        update(key) { next }
        return true
    }

    fun remove(key: QueueKey, id: String? = null) = update(key) { q ->
        q.copy(items = q.items.filter { it.id == q.sending || (id != null && it.id != id) })
    }

    fun move(key: QueueKey, id: String, delta: Int) = update(key) { q ->
        val from = q.items.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in q.items.indices || q.sending != null) q
        else q.copy(items = q.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun send(key: QueueKey, id: String, auto: Boolean = false, confirmedTurn: QueueTurn? = null, steerTurn: QueueTurn? = null) =
        dispatch(key, id, auto, confirmedTurn, steerTurn, fromComposer = false)

    private fun dispatch(key: QueueKey, id: String, auto: Boolean, confirmedTurn: QueueTurn?, steerTurn: QueueTurn?, fromComposer: Boolean) {
        val t = target() ?: return
        val q = queues[key] ?: return
        if (!loaded || key != t.key || !t.available || q.sending != null || editing != null) return
        if (restoredSignal != null && q.paused == QueuePause.UNCONFIRMED) return
        if (steerTurn != null) {
            if (auto || !t.accepts(steerTurn)) return
        } else if (t.busy && (auto || !t.canSendNow || confirmedTurn != t.turn)) return
        if (auto && (visible.value?.autoReady != true || q.items.first().id != id)) return
        val item = q.items.firstOrNull { it.id == id } ?: return
        if (steerTurn != null && !canSteerMessage(item.text)) return
        queues[key] = q.copy(
            sending = id, awaitingTurn = q.awaitingTurn || steerTurn == null,
            items = if (item.steerTurn == null) q.items else q.items.map { if (it.id == id) it.copy(steerTurn = null) else it }
        )
        val reservation = if (restoredSignal != null) checkpoint() else null
        changed()
        scope.launch {
            if (reservation?.await() == false) {
                queues.values.firstOrNull { it.sending == id }?.key?.let { actual ->
                    update(actual) { it.copy(sending = null, paused = QueuePause.STORAGE) }
                }
                return@launch
            }
            val message = try {
                mediaRead.withLock { storage.read(item) }
            } catch (e: java.io.IOException) {
                storageError()
                queues.values.firstOrNull { it.sending == id }?.key?.let { actual ->
                    update(actual) { it.copy(sending = null, paused = QueuePause.STORAGE) }
                }
                return@launch
            }
            val current = queues.values.firstOrNull { it.sending == id } ?: return@launch
            val now = target()
            if (current.key != key || now?.key != key || !now.available ||
                (steerTurn != null && (!now.accepts(steerTurn) ||
                    (fromComposer && (current.paused != null || !prefs.value.enabled || !prefs.value.steerCodex)))) ||
                (steerTurn == null && now.busy && (auto || !t.busy || !now.canSendNow || now.turn != confirmedTurn)) ||
                (auto && (current.paused != null || !prefs.value.enabled || !(current.automatic ?: prefs.value.automatic)))) {
                update(current.key) {
                    it.copy(sending = null, awaitingTurn = if (steerTurn == null) now?.busy == true else it.awaitingTurn)
                }
                return@launch
            }
            val delivery = QueueDelivery(message, immediate = steerTurn == null && now.busy, steerTurn = steerTurn)
            try {
                if (delivery.immediate && confirmedTurn != null) {
                    interrupting[key] = id
                    val ready = try {
                        withTimeoutOrNull(20_000) {
                            if (!interrupt(key, confirmedTurn, message)) return@withTimeoutOrNull false
                            refresh()
                            currentTarget.first {
                                it?.key != key || !it.busy || (it.turn != null && it.turn != confirmedTurn)
                            }
                            val after = target()
                            interrupting[key] == id && queues[key]?.sending == id &&
                                after?.key == key && after.available && !after.busy
                        } == true
                    } finally {
                        interrupting.remove(key)
                    }
                    if (!ready) delivery.rejected()
                }
                if (!delivery.result.isCompleted) {
                    // A natural completion during attachment loading may have cleared this flag.
                    if (steerTurn == null && queues[key]?.awaitingTurn == false) update(key) { it.copy(awaitingTurn = true) }
                    deliver(key, delivery)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                delivery.rejected()
            }
            val outcome = withTimeoutOrNull(120_000) { delivery.result.await() }
            if (outcome == null) delivery.rejected()
            // Codex may have replaced the temporary chat id while starting a thread.
            val actual = queues.values.firstOrNull { it.sending == id }?.key ?: return@launch
            update(actual) {
                when (outcome) {
                    QueueDeliveryResult.ACCEPTED -> it.copy(sending = null, items = it.items.filterNot { m -> m.id == id })
                    QueueDeliveryResult.DEFERRED -> it.copy(sending = null)
                    else -> it.copy(sending = null, paused = QueuePause.UNCONFIRMED, awaitingTurn = false)
                }
            }
        }
    }
}
