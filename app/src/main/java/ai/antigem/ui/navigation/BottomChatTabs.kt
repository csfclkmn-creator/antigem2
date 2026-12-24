package ai.antigem.ui.navigation

import ai.antigem.data.preferences.BottomNavigation
import ai.antigem.domain.model.Conversation

/** One return point for the main window. Selecting another shortcut must never replace it. */
internal class BottomChatTabs {
    data class ReturnPoint(
        val target: ChatTarget,
        val draft: Conversation?,
        val shared: Boolean,
        val callers: List<String>
    )

    private var previous: ReturnPoint? = null
    var config: BottomNavigation? = null
        set(value) {
            field = value
            if (value == null) previous = null
        }

    fun pinned(target: ChatTarget): Boolean = target.team == null &&
        config?.shortcutKey(target.id, target.agent) != null

    fun remember(target: ChatTarget, draft: () -> Conversation?, shared: Boolean, callers: List<String>) {
        if (config == null || pinned(target)) return
        previous = ReturnPoint(target, draft(), shared, callers.toList())
    }

    // A previously ordinary chat may itself have been pinned while another tab was open.
    fun regular(): ReturnPoint? = previous?.takeUnless { pinned(it.target) }
}
