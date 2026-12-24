// Measurements reconciled with Mangi-11/Eta 0fbbd4b (AgentAppShell.kt, AgentChatBody.kt,
// AgentChatInputBar.kt), GPL-3.0. AntiGem retains its taller 120 dp composer baseline.
package ai.antigem.ui.chat

import ai.antigem.ui.components.ChatActionSlot
import ai.antigem.ui.components.ChatTitleGap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val MaxChatContentWidth = 820.dp
internal val MaxEmptyContentWidth = 620.dp
internal val CompactEmptyHeight = 420.dp
internal val HeaderMinHeight = 60.dp

/** AntiGem's taller composer capsule baseline (56 dp min editor vs Eta's 36 dp single-line baseline). */
internal val ComposerMinTotalHeight = 120.dp
internal val ComposerMinEditorHeight = 56.dp
internal val ComposerCornerRadius = 24.dp

internal fun eligibleHeaderItems(items: List<String>, notes: Boolean, files: Boolean, floating: Boolean) =
    items.filter {
        when (it) {
            "newchat", "ide", "terminal", "browser" -> true
            "notes" -> notes
            "files" -> files
            "run" -> !floating
            else -> false
        }
    }

internal data class HeaderLayout(val visible: List<String>, val hidden: List<String>, val compact: Boolean)

internal fun headerLayout(
    shortcuts: List<String>,
    floating: Boolean,
    telemetry: Boolean,
    maxWidth: Dp,
    minimumCenter: Dp,
    talkBack: Boolean
): HeaderLayout {
    val space = (maxWidth - minimumCenter) / 2 - ChatTitleGap
    val compact = space < ChatActionSlot || talkBack
    // Reserve More at the end. Only an ordered shortcut may take the other slot.
    val ordered = shortcuts.filterNot { it == "more" }.distinct()
    val direct = if (space >= ChatActionSlot * 2) ordered.firstOrNull() else null
    val hidden = buildList {
        if ("newchat" !in ordered) add("newchat")
        addAll(ordered.filterNot { it == direct })
        if (floating) addAll(listOf("minimize", "fullscreen"))
        if (telemetry) add("telemetry")
    }
    return HeaderLayout(listOfNotNull(direct, "more"), hidden, compact)
}
