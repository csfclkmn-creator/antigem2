package ai.antigem.ui.components

import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import ai.antigem.i18n.L

/*
 * Android-specific TalkBack helpers. Shared focus/semantics modifiers live in UiA11y.kt.
 */

/**
 * True while TalkBack (touch exploration) is on; updates when it's switched on or off while the screen is showing.
 * For things that should only change under TalkBack (bigger touch targets, extra semantics nodes).
 */
@Composable
fun rememberTalkBackOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) {
        context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled -> on = enabled }
        manager?.addTouchExplorationStateChangeListener(listener)
        on = manager?.isTouchExplorationEnabled == true
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** The name [talkBackFocusMark] gives a node, for [moveTalkBackFocus] to find it by. */
private val TalkBackFocusMarkKey = SemanticsPropertyKey<String>("AntigemTalkBackFocusMark")
private var SemanticsPropertyReceiver.focusMark by TalkBackFocusMarkKey

/**
 * Names this node for [moveTalkBackFocus]. Semantics only: nothing is drawn differently and touch is untouched; add it
 * only while TalkBack is on (`if (talkBackOn) Modifier.talkBackFocusMark(…) else Modifier`) so it isn't there otherwise.
 */
fun Modifier.talkBackFocusMark(mark: String): Modifier = semantics { focusMark = mark }

/**
 * Puts TalkBack on the node named [mark] by [talkBackFocusMark] (or on the item it is part of: the row TalkBack reads as
 * one; for a wrapper around a row, the first item inside it), and TalkBack reads it out. For when what TalkBack was on
 * goes away: a search result that opened its page, a button that hides itself once pressed. Call it on the main thread,
 * once that node is on screen. False when TalkBack is off or the node isn't there: say something instead then.
 */
fun moveTalkBackFocus(view: android.view.View, mark: String): Boolean {
    val owner = (view as? androidx.compose.ui.node.RootForTest)?.semanticsOwner ?: return false
    return try {
        val target = findMarked(owner.unmergedRootSemanticsNode, mark)?.let { talkBackItemFor(it) }
        target != null && !target.isRoot && view.accessibilityNodeProvider?.performAction(
            target.id, android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null
        ) == true
    } catch (e: Exception) {
        false
    }
}

private fun findMarked(node: SemanticsNode, mark: String): SemanticsNode? {
    if (node.config.getOrNull(TalkBackFocusMarkKey) == mark) return node
    for (child in node.children) findMarked(child, mark)?.let { return it }
    return null
}

/** What TalkBack stops on for [marked]: the closest node that reads its insides as one item, else the first one inside. */
private fun talkBackItemFor(marked: SemanticsNode): SemanticsNode? {
    var n: SemanticsNode? = marked
    while (n != null) {
        if (n.config.isMergingSemanticsOfDescendants) return n
        n = n.parent
    }
    return firstItemIn(marked)
}

private fun firstItemIn(node: SemanticsNode): SemanticsNode? {
    val c = node.config
    if (c.isMergingSemanticsOfDescendants || c.contains(SemanticsProperties.Text) ||
        c.contains(SemanticsProperties.EditableText) || c.contains(SemanticsProperties.ContentDescription)
    ) return node
    for (child in node.children) firstItemIn(child)?.let { return it }
    return null
}

/**
 * A bottom sheet's state that opens at full height while TalkBack is on (half-open sheets need a two-finger drag under
 * TalkBack, and part of the list starts off-screen) and at half height as before otherwise. Read once when the sheet
 * opens: turning TalkBack on or off while a sheet is open doesn't rebuild it.
 *
 * Not rememberModalBottomSheetState: its half-open stop disappears when the sheet gets shorter than half the window,
 * and if that happens while the sheet is animating there, Material3 1.5 is left with no offset and crashes
 * ("AnchoredDraggableState was not initialized correctly"). This state always keeps the half-open stop (for a short
 * sheet it sits where Expanded is), so it looks the same but can't lose its target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSheetStateFullUnderTalkBack(): SheetState {
    val context = LocalContext.current
    val talkBackOn = remember {
        (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
    }
    return rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (talkBackOn) setOf(SheetValue.Hidden, SheetValue.Expanded)
        else setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
    )
}

/**
 * A native View shown through AndroidView (the terminal, the code editor): Compose's semantics don't reach inside it, so
 * while [hidden] (a drawer or panel drawn over it, or its screen hidden) or [LocalCoveredForTalkBack] it is taken out
 * of TalkBack's reach here, with everything inside it. Nothing is drawn differently.
 */
@Composable
fun HideFromTalkBackWhile(view: android.view.View?, hidden: Boolean) {
    val hide = hidden || LocalCoveredForTalkBack.current
    DisposableEffect(view, hide) {
        view?.importantForAccessibility =
            if (hide) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        onDispose { }
    }
}

/**
 * On a terminal: "Read terminal output" in TalkBack's actions menu (TalkBack itself only gets the rows on screen). It
 * hands [onRead] the whole output, scrollback included, with wrapped lines joined back (its last 2000 lines at most),
 * to show as selectable text. An accessibility action only: nothing changes on screen or for touch.
 */
fun com.termux.view.TerminalView.addReadOutputA11yAction(onRead: (String) -> Unit) {
    androidx.core.view.ViewCompat.addAccessibilityAction(this, L.components.a11y.readTerminalOutput) { view, _ ->
        val text = (view as com.termux.view.TerminalView).currentSession?.emulator?.screen
            ?.getTranscriptTextWithFullLinesJoined()?.trimEnd() ?: ""
        val lines = text.lines()
        onRead(if (lines.size > 2000) lines.takeLast(2000).joinToString("\n") else text)
        true
    }
}
