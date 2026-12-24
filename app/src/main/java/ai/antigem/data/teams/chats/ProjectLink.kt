package ai.antigem.data.teams.chats

import android.util.Log
import ai.antigem.data.remote.PromptExpansion
import ai.antigem.data.teams.ChatLine
import ai.antigem.data.teams.Place
import ai.antigem.data.teams.TeamChat
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.TeamSession
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.data.teams.run.FinalText
import ai.antigem.data.teams.run.TurnRunner
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.MessageRole
import ai.antigem.i18n.L
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * A team in the user's own chat (docs/teams/03-conversations.md § A team in a project chat). A chat can be bound to one
 * of the user's chats ([TeamChat.nativeChatId]): that chat's agent answers in the team chat as one more speaker
 * ([SPEAKER], under [TeamChat.projectName]) while the members answer as usual, so the project's own agent and the whole
 * team share one transcript.
 *
 * The project chat stays the project agent's own chat: its turns run there with its own model, folder and tools
 * ([ai.antigem.data.teams.engine.EngineRunner.attachPlain]), and this only copies what is said into the team's lines. A
 * line remembers the project message it came from ([ChatLine.nativeId]), so the same words are never added twice, and a
 * turn that is still coming in updates its one line instead of adding more.
 */
object ProjectLink {
    /** The speaker id of the project agent's lines (the user's own chat's agent, not a member). */
    const val SPEAKER = "project"

    private const val TAG = "TeamProject"
    /** A user line the team posted and the same words in the project chat are one message for this long. */
    private const val ECHO_MS = 180_000L
    /** How many of a project chat's own messages are copied in when a team joins it. */
    private const val HISTORY = 200

    private val c get() = TeamCore

    /** The project agent's turn the team chat is following: the project message it answers and the line it writes. */
    private class Pending(val fromId: String) {
        var lineSeq: Long = 0
        var text: String = ""
    }

    /** Native chat id → the team chat that works in it (kept in memory: the open chat asks on every change). */
    @Volatile
    private var bound: Map<String, TeamChat> = emptyMap()

    private val pending = ConcurrentHashMap<String, Pending>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    /** Chat id → the last state of the project chat read (a streaming reply asks many times with nothing new). */
    private val seenSig = ConcurrentHashMap<String, String>()
    /** Chat id → the project message ids already on its lines (kept in memory: the open chat asks on every change). */
    private val knownIds = ConcurrentHashMap<String, MutableSet<String>>()

    /** Re-reads which chats are bound (after a bind, an unbind, or a start). */
    internal fun refresh() {
        bound = runCatching { c.db.chats().mapNotNull { chat -> chat.nativeChatId?.let { it to chat } }.toMap() }
            .getOrDefault(emptyMap())
        knownIds.clear()
    }

    private fun knownOf(chatId: String): MutableSet<String> = knownIds.getOrPut(chatId) {
        ConcurrentHashMap.newKeySet<String>().apply {
            addAll(runCatching { c.db.lineNativeIds(chatId) }.getOrDefault(emptySet()))
        }
    }

    /** The chat that works in the user's own chat [nativeId] (null: no team works there). */
    fun chatOf(nativeId: String?): TeamChat? = if (nativeId == null || !c.attached) null else bound[nativeId]

    /** What the project agent's lines are called: the name it was bound with, else its agent's name. */
    fun label(chat: TeamChat): String = chat.projectName.ifBlank {
        chat.projectAgent?.let { runCatching { MemberHealth.agentName(AgentKind.valueOf(it)) }.getOrNull() }.orEmpty()
    }.ifBlank { L.teams.teamChat.theProjectAgent }

    private fun agentOf(chat: TeamChat): AgentKind? =
        chat.projectAgent?.let { runCatching { AgentKind.valueOf(it) }.getOrNull() }

    // ------------------------------------------------------------------ joining and leaving

    /**
     * Copies the project chat's own messages into [chat] once, so the transcript is whole from the first day (the older
     * part stays where it was: the project chat itself).
     */
    fun importHistory(chat: TeamChat, conv: Conversation) {
        val nativeId = chat.nativeChatId ?: return
        c.scope.launch {
            locks.getOrPut(chat.id) { Mutex() }.withLock {
                if (c.db.lastLineSeq(chat.id) > 0) return@withLock
                val row = TeamSession(id = "project_" + chat.id, memberId = "", agent = conv.agent, nativeChatId = nativeId, place = Place.CHAT)
                val msgs = ArrayList<ChatMessage>()
                runCatching { c.engine.historyPages(row) { page -> msgs.addAll(page); true } }
                    .onFailure { Log.w(TAG, "history of $nativeId: ${it.message}") }
                if (msgs.isEmpty()) return@withLock
                val keep = msgs.sortedBy { it.createdAt }.takeLast(HISTORY)
                if (keep.size < msgs.size) c.db.addLine(ChatLine(chatId = chat.id, speaker = "core", level = 0,
                    text = L.teams.teamChat.earlierMessagesLeftOut))
                for (m in keep) when (m.role) {
                    MessageRole.USER -> {
                        val text = PromptExpansion.collapse(m.content).trim()
                        if (text.isNotBlank()) c.db.addLine(ChatLine(chatId = chat.id, speaker = "user", text = text,
                            nativeId = m.id, createdAt = m.createdAt))
                    }
                    MessageRole.ASSISTANT -> {
                        val said = FinalText.ofRaw(m.content).text.trim()
                        if (said.isNotBlank()) c.db.addLine(ChatLine(chatId = chat.id, speaker = SPEAKER, text = said,
                            nativeId = m.id, createdAt = m.createdAt))
                    }
                    else -> {}
                }
                c.db.putChat(chat.copy(updatedAt = System.currentTimeMillis()))
                knownIds.remove(chat.id)
                c.bump()
            }
        }
    }

    /** The team leaves the chat: its lines stay, nothing more is copied and the project agent is no longer a speaker. */
    fun forget(chatId: String) {
        pending.remove(chatId)
        seenSig.remove(chatId)
        knownIds.remove(chatId)
    }

    // ------------------------------------------------------------------ the user writes in the team chat

    /**
     * The user's line [userSeq] in the team chat: when the chat is bound, the project agent answers it in the project chat
     * too ([fromProject]: the project chat already sent it, so nothing is sent twice).
     */
    fun onUserSpoke(chat: TeamChat, userSeq: Long, text: String, fromProject: Boolean) {
        val nativeId = chat.nativeChatId ?: return
        val agent = agentOf(chat) ?: return
        if (agent == AgentKind.LOCAL) return
        if (fromProject) return
        pending.remove(chat.id)
        c.scope.launch {
            locks.getOrPut(chat.id) { Mutex() }.withLock {
                val session = runCatching { c.engine.attachPlain(agent, nativeId) }
                    .onFailure { Log.w(TAG, "attach $nativeId: ${it.message}") }
                    .getOrNull() ?: return@withLock note(chat, label(chat), null)
                try {
                    val before = runCatching { session.messages() }.getOrDefault(emptyList())
                    val out = TurnRunner.run(session, text)
                    val msgs = runCatching { session.messages() }.getOrDefault(emptyList())
                    // the project chat's own copy of this message: one message, one line
                    msgs.getOrNull(before.size)?.takeIf { it.role == MessageRole.USER }?.let { c.db.setLineNative(userSeq, it.id) }
                    val said = out.text.trim()
                    if (out.status == "done" && said.isNotBlank()) {
                        val last = msgs.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
                        val seq = c.db.addLine(ChatLine(chatId = chat.id, speaker = SPEAKER, text = said, level = 2,
                            round = userSeq, nativeId = last?.id, createdAt = System.currentTimeMillis()))
                        if (seq > 0) c.db.putChat(c.db.chat(chat.id)?.copy(updatedAt = System.currentTimeMillis()) ?: chat)
                        c.bump()
                    } else {
                        note(chat, label(chat), out.error ?: out.status)
                    }
                } finally {
                    runCatching { session.release() }
                }
            }
        }
    }

    private fun note(chat: TeamChat, who: String, why: String?) {
        val text = L.teams.teamChat.projectCouldNotAnswer(who, why?.take(160)?.ifBlank { null } ?: L.teams.teamChat.noAnswer)
        c.db.addLine(ChatLine(chatId = chat.id, speaker = "core", text = text, level = 1))
        c.bump()
    }

    // ------------------------------------------------------------------ the user writes in the project chat

    /**
     * The chat on screen changed (see ChatViewModel): when a team works in it, the user's messages reach the team and the
     * project agent's answers are copied into the team chat, one line per answer, as it comes in.
     */
    fun observe(messages: List<ChatMessage>) {
        if (messages.isEmpty() || !c.attached || bound.isEmpty()) return
        val nativeId = messages.last().conversationId
        val chat = chatOf(nativeId) ?: return
        val last = messages.last()
        val sig = "${messages.size}:${last.id}:${last.content.length}"
        if (seenSig[chat.id] == sig) return
        seenSig[chat.id] = sig
        val known = knownOf(chat.id)
        for (m in messages) {
            if (m.id in known) continue
            when (m.role) {
                MessageRole.USER -> {
                    val text = PromptExpansion.collapse(m.content).trim()
                    if (text.isBlank()) continue
                    // the team's own message, read back from the project chat
                    val echo = c.db.lines(chat.id, 0, 40).lastOrNull {
                        it.speaker == "user" && it.nativeId == null && it.text.trim() == text &&
                            System.currentTimeMillis() - it.createdAt < ECHO_MS
                    }
                    if (echo != null) {
                        c.db.setLineNative(echo.seq, m.id)
                        known += m.id
                        continue
                    }
                    pending[chat.id] = Pending(m.id)
                    ChatEngine.postUser(chat.id, text, nativeId = m.id)
                }
                MessageRole.ASSISTANT -> {
                    if (m.isStreaming || m.content.isBlank() || m.content.contains("<!-- error -->")) continue
                    val p = pending[chat.id] ?: continue
                    val from = messages.indexOfFirst { it.id == p.fromId }
                    if (from < 0) continue
                    val said = FinalText.of(messages, from).text.trim()
                    if (said.isNotBlank()) write(chat, p, said, m.id)
                }
                else -> {}
            }
        }
    }

    /** One line per project answer: written when the first words are there, kept up to date while the turn goes on. */
    private fun write(chat: TeamChat, p: Pending, text: String, nativeId: String) {
        val known = knownOf(chat.id)
        if (p.lineSeq > 0) {
            if (p.text != text) {
                c.db.updateLineText(p.lineSeq, text)
                p.text = text
                c.bump()
            }
            c.db.setLineNative(p.lineSeq, nativeId)
            known += nativeId
            return
        }
        val seq = c.db.addLine(ChatLine(chatId = chat.id, speaker = SPEAKER, text = text, level = 2,
            nativeId = nativeId, createdAt = System.currentTimeMillis()))
        p.lineSeq = seq
        p.text = text
        known += nativeId
        c.db.putChat(c.db.chat(chat.id)?.copy(updatedAt = System.currentTimeMillis()) ?: chat)
        c.bump()
    }
}
