package ai.antigem.desktop.session

import ai.antigem.data.agent.queue.*
import ai.antigem.data.devicelink.PeerConnection
import ai.antigem.data.devicelink.PeerSubscription
import kotlinx.coroutines.flow.StateFlow
import ai.antigem.desktop.profile.*
import ai.antigem.domain.model.Conversation
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** A local Conversation is retained only until adoption. A native id alone can reopen history. */
@Serializable
internal data class Editor(
    val id: String,
    val local: Conversation? = null,
    val message: PendingMessage? = null,
    val anchor: Int = 0,
    val cursor: Int = 0,
)

@Serializable
internal data class Drafts(
    val selected: String? = null,
    val entries: Map<String, Editor> = emptyMap(),
) {
    val current get() = entries[selected]
}

@Serializable
private data class SessionIndex(
    val drafts: Drafts,
    val queues: List<ChatQueue>,
    val settings: QueueSettings,
)

/** The legacy server slot holds the complete durable owner digest, never a URL or port. */
internal fun SessionOwner.queueKey(chat: String) = QueueKey(kind, chat, key)

/** A linked owner uses the verified installation fingerprint. Never derive it from a route. */
internal fun SessionOwner.subscribe(
    channels: StateFlow<Map<String, PeerConnection>>, chat: String,
): PeerSubscription {
    val channel = requireNotNull(channels.value[host.installation.value])
    require(channel.peer == host.installation.value && channel.owner.profile == host.profile.value)
    require(account != Account.SignedOut)
    return PeerSubscription(channels, channel.owner, threadKey(chat, provisional = false))
}

internal class SessionJournal(
    private val owner: SessionOwner,
    private val paths: SessionPaths,
    private val attached: () -> Boolean,
) : QueueFiles(paths.queues.toFile()) {
    private var revision: String? = null
    private var committedMedia = emptySet<String>()

    private fun SessionIndex.mediaNames() = buildSet {
        fun remember(item: PendingMessage) {
            for (slot in item.media.keys) add("${item.id}-$slot.b64")
        }
        drafts.entries.values.forEach { it.message?.let(::remember) }
        queues.forEach { it.items.forEach(::remember) }
    }

    private var prefs = QueueSettings()
    private var restored = emptyList<ChatQueue>()
    var drafts = Drafts()
    override val durableReservations = true

    private val index = PreferenceFile(
        paths.drafts.resolve("session.index"), owner.key, SessionIndex.serializer(),
        replace = { source, target ->
            if (!attached()) throw IOException("Session detached")
            Files.move(source, target, ATOMIC_MOVE, REPLACE_EXISTING)
        },
        limit = 12 * 1024 * 1024,
    ) { _, value ->
        val book = value.drafts
        val entries = book.entries.values
        val queues = value.queues
        val ids = hashSetOf<String>()
        fun unique(item: PendingMessage) = ids.add(item.id) && item.media.keys.all {
            item.attachments.getOrNull(it)?.base64 == null
        }
        (book.selected == null || book.current != null) &&
            entries.size <= 200 && entries.distinctBy { it.id }.size == entries.size &&
            book.entries.all { (key, editor) ->
                val length = editor.message?.text?.length ?: 0
                val local = editor.local
                key == owner.threadKey(editor.id, local != null) &&
                    (local == null || local.id == editor.id && local.agent == owner.kind &&
                        !local.isRunning && local.stepCount == 0) &&
                    editor.cursor in 0..length && editor.anchor in 0..length &&
                    (editor.message == null || unique(editor.message))
            } &&
            QueueLimits.valid(entries.map { ChatQueue(owner.queueKey(it.id), listOfNotNull(it.message)) }) &&
            QueueLimits.valid(queues) && queues.distinctBy { it.key }.size == queues.size &&
            queues.all { q ->
                q.key == owner.queueKey(q.key.chat) && entries.any { it.id == q.key.chat } &&
                    q.items.isNotEmpty() && q.items.all(::unique) &&
                    (q.sending == null || q.items.any { it.id == q.sending })
            }
    }

    /** Called under the lifetime lock, before constructing any backend or exposing a writer. */
    suspend fun restore() {
        // A bare Android index has no authenticated profile/account provenance. Leave it and
        // its sidecars untouched, even if a legacy address happens to match the selected route.
        if (!Files.notExists(paths.queues.resolve("index.json"), NOFOLLOW_LINKS)) throw IOException("Unbound queue")
        when (val result = index.read()) {
            Access.Problem.MISSING -> Unit
            is Access.Problem -> throw IOException(result.name)
            is Access.Ready -> {
                revision = result.value.revision
                val saved = result.value.preferences
                committedMedia = saved.mediaNames()
                drafts = saved.drafts
                prefs = saved.settings
                restored = saved.queues
            }
        }
    }

    override fun settings() = prefs
    override fun configure(settings: QueueSettings) { prefs = settings }
    override suspend fun load() = restored.also { restored = emptyList() }

    override fun replace(temp: File, target: File) {
        Files.move(temp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    override suspend fun save(queues: List<ChatQueue>, persist: Boolean): List<PendingMessage> {
        // Capture on the session dispatcher before suspending. Only immutable snapshots cross to IO.
        val book = drafts
        val settings = prefs
        val batch = Batch()
        val snapshot = withContext(Dispatchers.IO) {
            val editors = book.entries.mapValues { (_, editor) ->
                editor.copy(message = editor.message?.let { batch.stage(it, true) })
            }
            val staged = queues.map { q -> q.copy(items = q.items.map { batch.stage(it, persist) }) }
            SessionIndex(book.copy(entries = editors), if (persist) staged else emptyList(), settings)
        }
        when (val saved = index.save(revision, snapshot)) {
            is Access.Problem -> throw IOException(saved.name)
            is Access.Ready -> revision = saved.value.revision
        }
        if (drafts === book) drafts = snapshot.drafts
        // Never sweep unknown sidecars. They may be recovery evidence from an interrupted save.
        val next = snapshot.mediaNames()
        val obsolete = committedMedia - next
        committedMedia = next
        if (obsolete.isNotEmpty()) withContext(Dispatchers.IO) {
            paths.queues.toFile().listFiles()?.forEach { if (it.name in obsolete) it.delete() }
        }
        return batch.staged
    }
}
