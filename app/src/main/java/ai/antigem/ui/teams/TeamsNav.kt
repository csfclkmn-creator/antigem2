package ai.antigem.ui.teams

import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamCore
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.chat.isEmptyDraft
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.i18n.L
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** One external request has one destination, even if Teams is already retained. */
data class TeamsEntry(val kind: Kind, val id: String? = null) {
    enum class Kind { HOME, MEMBER, EDIT, CHAT, TASK, NEEDS }
}

object TeamsNav {
    private val pending = MutableStateFlow<TeamsEntry?>(null)
    val request = pending.asStateFlow()
    fun consume(entry: TeamsEntry) = pending.compareAndSet(entry, null)

    fun open(memberId: String? = null) {
        pending.value = if (memberId == null) TeamsEntry(TeamsEntry.Kind.HOME)
            else TeamsEntry(TeamsEntry.Kind.MEMBER, memberId)
    }

    fun openEdit(memberId: String) { pending.value = TeamsEntry(TeamsEntry.Kind.EDIT, memberId) }
    fun openChat(chatId: String) { pending.value = TeamsEntry(TeamsEntry.Kind.CHAT, chatId) }
    fun openTask(taskId: String) { pending.value = TeamsEntry(TeamsEntry.Kind.TASK, taskId) }
    fun openNeeds() { pending.value = TeamsEntry(TeamsEntry.Kind.NEEDS) }

    private val _mainChatId = MutableStateFlow<String?>(null)
    val mainChatId = _mainChatId.asStateFlow()
    fun openChatInMain(chatId: String) { _mainChatId.value = chatId }
    fun closeMainChat() { _mainChatId.value = null }

    private val _viewing = MutableStateFlow<Set<String>>(emptySet())
    /** Team chats on screen now (no notifications for them). */
    val viewingChats: StateFlow<Set<String>> = _viewing.asStateFlow()

    fun viewing(chatId: String) { _viewing.value = _viewing.value + chatId }

    fun notViewing(chatId: String) { _viewing.value = _viewing.value - chatId }

    fun showUnsupportedAgent() = AppToastHelper.showToast(L.teams.picker.chooseSupportedAgent, ChatToastType.INFO)

    /** Link the draft without replacing the user's agent, model or typed message. */
    suspend fun startChatWith(vm: ChatViewModel, m: Member): Boolean {
        closeMainChat()
        val cur = vm.currentConversation.value
        val agent = cur?.agent ?: vm.newChatAgent.value
        if (agent == AgentKind.LOCAL) {
            showUnsupportedAgent()
            return false
        }
        if (cur != null && cur.isEmptyDraft(vm.messages.value, vm.dmHandoff.value) && TeamCore.sessionIdOfNative(cur.id) == null) {
            TeamCore.linkEmptyChat(cur.id, m.id)
            return true
        }
        val before = cur?.id
        vm.startNewChat(agent)
        val conv = withTimeoutOrNull(4_000L) {
            vm.currentConversation.first { it != null && it.id != before && it.agent == agent }
        } ?: return false
        TeamCore.linkEmptyChat(conv.id, m.id)
        return true
    }
}
