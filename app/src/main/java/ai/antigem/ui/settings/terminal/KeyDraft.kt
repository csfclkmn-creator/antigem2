package ai.antigem.ui.settings.terminal

import ai.antigem.data.local.ExtraKeySpec
import ai.antigem.data.local.TerminalExtraKeys
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal typealias KeyRows = List<List<ExtraKeySpec>>
internal class KeyEdit(val row: Int, val index: Int, val original: ExtraKeySpec?) {
    var key by mutableStateOf(original?.key.orEmpty())
    var macro by mutableStateOf(original?.macro == true)
    var popup by mutableStateOf(original?.popup?.key.orEmpty())
    var display by mutableStateOf(original?.display.orEmpty())
    var pickPopup by mutableStateOf(false)
    val changed get() = key != original?.key.orEmpty() || macro != (original?.macro == true) ||
        popup != original?.popup?.key.orEmpty() || display != original?.display.orEmpty()

    fun spec(): ExtraKeySpec {
        fun normalized(input: String): String {
            val name = TerminalExtraKeys.normalize(input.trim().uppercase())
            return if (TerminalExtraKeys.isNamed(name)) name else TerminalExtraKeys.normalize(input)
        }
        val main = when {
            original != null && key == original.key && macro == original.macro -> key
            macro -> key.trim().replace(Regex("\\s+"), " ")
            else -> normalized(key)
        }
        // Keep an imported popup's own macro and display when only the main key changes.
        val swipe = if (original != null && popup == original.popup?.key) original.popup
            else popup.takeIf { it.isNotBlank() }?.let { ExtraKeySpec(normalized(it)) }
        return ExtraKeySpec(main, swipe, display.takeIf { it.isNotBlank() }, macro)
    }
}

internal fun shortcutName(action: String): String = when (action) {
    "create" -> L.settings.extraKeys.newSession
    "next" -> L.settings.extraKeys.nextSession
    "previous" -> L.settings.extraKeys.previousSession
    "rename" -> L.settings.extraKeys.renameSession
    "drawer" -> L.settings.extraKeys.openTheSessionsMenu
    else -> action
}

internal fun conflict(map: Map<String, String>, action: String): String? {
    val key = map[action]?.takeIf { it.isNotEmpty() } ?: return null
    val other = TerminalExtraKeys.SHORTCUT_ACTIONS.firstOrNull { it != action && map[it] == key } ?: return null
    return L.settings.terminal.duplicate(key, shortcutName(action), shortcutName(other))
}

internal enum class KeyPrompt { Import, Reset, Row, Key }

/** Row and key changes apply immediately on confirmation. Shortcut assignments stay
 * together until Save, so Ctrl+1 and Ctrl+2 can be swapped without a transient clash. */
internal class KeyDraft(initial: Pair<String, String>) {
    var saved by mutableStateOf(initial)
        private set
    val rows by derivedStateOf { TerminalExtraKeys.parseOrDefault(saved.first) }
    private val original by derivedStateOf { TerminalExtraKeys.parseShortcuts(saved.second) }
    var shortcuts by mutableStateOf(original)
    var selectedRow by mutableIntStateOf(0)
    var selectedKey by mutableIntStateOf(-1)
    var editing by mutableStateOf<KeyEdit?>(null)
    var prompt by mutableStateOf<KeyPrompt?>(null)
    var pasted by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    var problem by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
    val dirty get() = shortcuts != original || editing?.changed == true || pasted.isNotEmpty()
    val assignmentsChanged get() = shortcuts != original
    val clash get() = TerminalExtraKeys.SHORTCUT_ACTIONS.firstNotNullOfOrNull { conflict(shortcuts, it) }

    fun select(row: Int, index: Int = -1) {
        selectedRow = row
        selectedKey = index
    }
    fun dismiss() {
        editing = null
        prompt = null
        pasted = ""
        problem = null
    }
    fun resetDraft() {
        dismiss()
        shortcuts = original
    }
    fun refresh(value: Pair<String, String>) {
        saved = value
        resetDraft()
        select(0)
        message = null
    }
    fun edit(row: Int, index: Int) {
        problem = null
        editing = KeyEdit(row, index, rows.getOrNull(row)?.getOrNull(index))
    }
    fun replace(edit: KeyEdit): KeyRows {
        val spec = edit.spec()
        if (edit.row == rows.size) return rows + listOf(listOf(spec))
        return rows.mapIndexed { r, row ->
            if (r != edit.row) row else if (edit.original == null) row + spec
            else row.toMutableList().apply { set(edit.index, spec) }
        }
    }
    fun move(row: Int, index: Int, step: Int): KeyRows {
        if (index < 0) return rows.toMutableList().apply { add(row + step, removeAt(row)) }
        return rows.mapIndexed { r, keys ->
            if (r != row) keys else keys.toMutableList().apply { add(index + step, removeAt(index)) }
        }
    }
    fun remove(): KeyRows = rows.mapIndexed { r, row ->
        when {
            r != selectedRow -> row
            selectedKey < 0 -> emptyList()
            else -> row.filterIndexed { i, _ -> i != selectedKey }
        }
    }.filter { it.isNotEmpty() }

    fun commit(prefs: AuthPreferences, scope: CoroutineScope, layout: KeyRows? = null,
               bindings: Map<String, String>? = null, row: Int = selectedRow, index: Int = -1) {
        if (saving) return
        problem = null
        message = null
        if (layout != null && layout.none { it.isNotEmpty() }) {
            prompt = null
            problem = L.settings.extraKeys.keepAtLeastOneKey
            return
        }
        if (bindings != null) {
            problem = TerminalExtraKeys.SHORTCUT_ACTIONS.firstNotNullOfOrNull { conflict(bindings, it) }
            if (problem != null) return
        }
        val next = (when (layout) {
            null -> saved.first
            TerminalExtraKeys.parseOrDefault(null) -> ""
            else -> TerminalExtraKeys.toJson(layout)
        }) to (when (bindings) {
            null -> saved.second
            TerminalExtraKeys.DEFAULT_SHORTCUTS -> ""
            else -> TerminalExtraKeys.shortcutsJson(bindings)
        })
        if (layout != null && TerminalExtraKeys.parseOrDefault(next.first) != layout) {
            problem = L.settings.terminal.unsupported
            return
        }
        saving = true
        scope.launch {
            try {
                if (!prefs.saveTerminalKeyboard(saved, next)) {
                    problem = L.settings.terminal.keysChanged
                    return@launch
                }
                val imported = prompt == KeyPrompt.Import
                saved = next
                if (bindings != null) shortcuts = bindings
                select(row.coerceIn(rows.indices), index)
                dismiss()
                if (imported) message = L.settings.extraKeys.imported
            } catch (_: java.io.IOException) {
                problem = L.settings.terminal.writeFailed
            } finally { saving = false }
        }
    }
}
