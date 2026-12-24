package ai.antigem.ui.components

import ai.antigem.i18n.L
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * For a screen kept alive while another is shown (drawn with alpha 0 and moved off-screen): while [visible] is false,
 * screen readers can't reach anything inside it and keyboard Tab / arrow keys don't walk into it. A requestFocus from
 * code still goes through.
 *
 * Put it LAST in the modifier chain: only its tail changes when [visible] does, so the nodes before it stay as they are.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.hiddenWhileOffscreen(visible: Boolean): Modifier =
    this
        .focusProperties {
            onEnter = {
                if (!visible && requestedFocusDirection != FocusDirection.Enter) cancelFocusChange()
            }
        }
        .focusGroup()
        .then(if (visible) Modifier else Modifier.clearAndSetSemantics { })

/**
 * On a settings-style row (label + description + a Switch or Checkbox; pass Role.Checkbox for the latter): screen
 * readers read the whole row as ONE item and double-tap toggles it. Pair it with [mergedIntoRow] on the control itself
 * so it isn't a second stop. Touch is untouched: the row doesn't become tappable.
 */
fun Modifier.toggleRowSemantics(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    role: Role = Role.Switch,
    enabled: Boolean = true
): Modifier = semantics(mergeDescendants = true) {
    this.role = role
    toggleableState = ToggleableState(checked)
    if (!enabled || onCheckedChange == null) disabled()
    if (onCheckedChange != null) onClick { if (enabled) onCheckedChange(!checked); enabled }
}

/** On the Switch / Checkbox inside a row that has [toggleRowSemantics]: hidden from screen readers, still works by touch. */
fun Modifier.mergedIntoRow(): Modifier = clearAndSetSemantics { }

/**
 * On a terminal extra key: reads its full name, double-tap presses it, and a sticky key (CTRL / ALT: the ones with
 * [onLongClick]) also says Off / Active / Locked and offers "Lock or unlock" in actions.
 */
fun Modifier.terminalKeySemantics(
    label: String,
    isActive: Boolean,
    isLocked: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    popupLabel: String? = null,
    onPopup: (() -> Unit)? = null
): Modifier = clearAndSetSemantics {
    contentDescription = terminalKeySpokenName(label)
    role = Role.Button
    if (popupLabel != null && onPopup != null) {
        customActions = listOf(
            CustomAccessibilityAction(L.components.a11y.swipeUpForName(terminalKeySpokenName(popupLabel))) { onPopup(); true }
        )
    }
    if (onLongClick != null) {
        stateDescription = when {
            isLocked -> L.components.a11y.keyLocked
            isActive -> L.components.a11y.keyActive
            else -> L.components.a11y.keyOff
        }
        onLongClick(label = L.components.a11y.lockOrUnlock) { onLongClick(); true }
    }
    onClick { onClick(); true }
}

/** What screen readers say for a terminal key's label: symbols and abbreviations become words. */
internal fun terminalKeySpokenName(label: String): String = when (label) {
    "ESC" -> L.components.a11y.keyEscape
    "/" -> L.components.a11y.keySlash
    "-" -> L.components.a11y.keyDash
    "HOME" -> L.components.a11y.keyHome
    "END" -> L.components.a11y.keyEnd
    "↑" -> L.components.a11y.keyUp
    "↓" -> L.components.a11y.keyDown
    "←" -> L.components.a11y.keyLeft
    "→" -> L.components.a11y.keyRight
    "↹", "TAB" -> L.components.a11y.keyTab
    "PGUP", L.components.localTerminal.pgup -> L.components.a11y.keyPageUp
    "PGDN", L.components.localTerminal.pgdn -> L.components.a11y.keyPageDown
    "CTRL", L.components.localTerminal.ctrl, L.ide.executionRunner.ctrl -> L.components.a11y.keyControl
    "ALT", L.components.localTerminal.alt, L.ide.executionRunner.alt -> L.components.a11y.keyAlt
    "SHIFT" -> L.components.a11y.keyShift
    "↲", "ENTER" -> L.components.a11y.keyEnter
    "⌫", "BKSP" -> L.components.a11y.keyBackspace
    "⌦", "DEL" -> L.components.a11y.keyDelete
    "INS" -> L.components.a11y.keyInsert
    "␣", "SPACE" -> L.components.a11y.keySpace
    "☰", "DRAWER" -> L.components.a11y.keySessionsMenu
    "⌨", "KEYBOARD" -> L.components.a11y.keyKeyboard
    "⎘", "PASTE" -> L.components.a11y.keyPaste
    else -> label
}

/**
 * True while TalkBack / touch exploration is active; handed down from the activity root on Android, false on Desktop.
 */
val LocalTalkBackOn = compositionLocalOf { false }

/**
 * At least 48 × 48dp while [talkBackOn]; nothing changes otherwise. Put it BEFORE size() / height() in the chain.
 */
fun Modifier.a11yMinTouchTarget(talkBackOn: Boolean, minSize: Dp = 48.dp): Modifier =
    if (talkBackOn) this.sizeIn(minWidth = minSize, minHeight = minSize) else this

/**
 * True while the pages are covered by something drawn over all of them (such as the page overview).
 */
val LocalCoveredForTalkBack = compositionLocalOf { false }

/**
 * What screen readers say for a git file's status letter ("Modified", not "M").
 */
fun gitStatusSpokenName(status: String, untracked: Boolean = false): String = when (status.firstOrNull()) {
    'M' -> L.components.a11y.gitModified
    'A' -> L.components.a11y.gitAdded
    'D' -> L.components.a11y.gitDeleted
    'R' -> L.components.a11y.gitRenamed
    'C' -> L.components.a11y.gitCopied
    'T' -> L.components.a11y.gitTypeChanged
    '?' -> L.components.a11y.gitUntracked
    'U' -> if (untracked) L.components.a11y.gitUntracked else L.components.a11y.gitConflict
    else -> status
}
