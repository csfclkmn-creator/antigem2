package ai.antigem.ui.settings.language

import ai.antigem.i18n.L
import ai.antigem.i18n.LanguageManager
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SmallChip
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsCorner
import ai.antigem.ui.settings.components.SettingsGap
import ai.antigem.ui.settings.components.SettingsList
import ai.antigem.ui.settings.components.settingsCardColor
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

// ============================================================ the texts of one language

private enum class TextFilter { ALL, MISSING, OUTDATED, TRANSLATED }

/** Edits are saved in the background, one key at a time after a short pause, and all at once when the page closes. */
private class TextSaver(private val id: String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = LinkedHashMap<String, Any?>()
    private var job: Job? = null
    var onSaved: ((LanguageManager.Language?, Map<String, Any?>) -> Unit)? = null

    @Synchronized
    fun put(key: String, value: Any?) {
        pending[key] = value
        job?.cancel()
        job = scope.launch { delay(700); flush() }
    }

    private fun flush() {
        val batch = synchronized(this) { LinkedHashMap(pending).also { pending.clear() } }
        if (batch.isEmpty()) return
        val lang = runCatching {
            LanguageManager.update(id, batch, redraw = false)
            LanguageManager.load(id)
        }.getOrNull()
        scope.launch(Dispatchers.Main) { onSaved?.invoke(lang, batch) }
    }

    fun close() {
        onSaved = null
        val last = job
        scope.launch {
            last?.cancelAndJoin()
            flush()
            LanguageManager.flushRedraw()
        }
    }
}

/**
 * Settings → Language → the texts of one language: every key with its English and the translation, filtered by
 * status, part of the app or a search. Built-in languages and English are read-only (duplicate to change).
 */
@Composable
internal fun LanguageTextsScreen(id: String, onGone: () -> Unit = {}, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<LanguageManager.Source?>(null) }
    var lang by remember(id) { mutableStateOf<LanguageManager.Language?>(null) }
    // the list is filtered from the language as it was when the filter was set, so a row doesn't vanish while typing
    var base by remember(id) { mutableStateOf<LanguageManager.Language?>(null) }
    if (LocalSettingsReady.current) LaunchedEffect(id) {
        withContext(Dispatchers.IO) {
            val s = LanguageManager.source()
            val l = LanguageManager.load(id)
            src = s; lang = l; base = l
            if (l == null) withContext(Dispatchers.Main) { onGone() }
        }
    }
    val edits = remember(id) { mutableStateMapOf<String, Any?>() }
    val feedback = remember(id) { mutableStateMapOf<String, String>() }
    val saver = remember(id) { TextSaver(id) }
    DisposableEffect(saver) {
        saver.onSaved = { updated, batch ->
            if (updated == null || updated.id == id) {
                if (updated != null) lang = updated
                batch.forEach { (key, value) ->
                    if (edits.containsKey(key) && edits[key] == value) {
                        feedback[key] = if (updated != null && updated.strings[key] == value) L.settings.personal.saved
                            else L.settings.personal.saveFailed
                        edits.remove(key)
                    }
                }
            }
        }
        onDispose { saver.close() }
    }
    val s = src
    val l = lang
    val b = base
    if (s == null || l == null || b == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
        return
    }
    val editable = !l.readOnly
    val english = l.id == LanguageManager.ENGLISH
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(if (editable) TextFilter.MISSING else TextFilter.ALL) }
    var area by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val areas = remember(s) { s.keys.groupingBy { it.substringBefore('.') }.eachCount() }
    val rows = remember(s, b, query, filter, area) {
        val q = query.trim()
        s.keys.indices.filter { i ->
            val key = s.keys[i]
            (area == null || key.startsWith("$area.")) &&
                (q.isEmpty() || key.contains(q, true) || s.text(i).contains(q, true) || b.strings[key]?.toString()?.contains(q, true) == true) &&
                (english || when (filter) {
                    TextFilter.ALL -> true
                    TextFilter.MISSING -> LanguageManager.status(b, s, i) == LanguageManager.Status.MISSING
                    TextFilter.OUTDATED -> LanguageManager.status(b, s, i) == LanguageManager.Status.OUTDATED
                    TextFilter.TRANSLATED -> LanguageManager.status(b, s, i) == LanguageManager.Status.TRANSLATED
                })
        }
    }
    val info = remember(l, s) { LanguageManager.info(l, s) }
    val forms = remember(l.code) { LanguageManager.pluralForms(l.code) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary

    val listState = rememberLazyListState()
    SettingsList(state = listState, spacing = SettingsGap) {
        item(key = "head") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(SettingsCorner)).background(settingsCardColor()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(l.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (!english) {
                    Text(
                        L.settings.languageTexts.progress(info.translated, info.total) +
                            (if (info.outdated > 0) "  ·  " + L.settings.language.outdatedCount(info.outdated) else ""),
                        fontSize = 12.5.sp, color = muted
                    )
                    LinearProgressIndicator(
                        progress = { if (info.total == 0) 0f else info.translated.toFloat() / info.total },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        trackColor = primary.copy(alpha = 0.12f),
                        drawStopIndicator = {}
                    )
                } else {
                    Text(L.settings.languageTexts.englishAbout(info.total), fontSize = 12.5.sp, color = muted)
                }
                if (!editable && !english) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (l.origin == LanguageManager.Origin.REPO) L.settings.languageTexts.communityReadOnly(l.name) else L.settings.languageTexts.builtInReadOnly(l.name),
                            fontSize = 12.5.sp, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            scope.launch {
                                val copy = withContext(Dispatchers.IO) { LanguageManager.duplicate(l.id) }
                                copy?.let { onOpen(it.id) }
                            }
                        }) { Text(L.settings.languageTexts.duplicateToEdit) }
                    }
                }
                if (editable) Text(L.settings.languageTexts.placeholdersNote, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text(L.settings.languageTexts.search) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!english) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                TextFilter.MISSING to L.settings.languageTexts.filterMissing,
                                TextFilter.OUTDATED to L.settings.languageTexts.filterOutdated,
                                TextFilter.TRANSLATED to L.settings.languageTexts.filterTranslated,
                                TextFilter.ALL to L.settings.languageTexts.filterAll
                            ).forEach { (f, label) ->
                                FilterChip(selected = filter == f, onClick = { filter = f; base = lang }, label = { Text(label, fontSize = 12.sp) })
                            }
                        }
                    } else Spacer(Modifier.weight(1f))
                    Box {
                        val anchor = rememberChatAnchor(id)
                        var areaMenu by remember(anchor) { mutableStateOf(false) }
                        val presented = LocalSettingsPresented.current
                        LaunchedEffect(presented) { if (!presented) areaMenu = false }
                        AssistChip(
                            onClick = { areaMenu = true },
                            modifier = Modifier.chatAnchor(anchor, 12.dp),
                            label = { Text(area ?: L.settings.languageTexts.allParts, fontSize = 12.sp, maxLines = 1) },
                            leadingIcon = { Icon(Icons.Outlined.FilterList, null, Modifier.size(16.dp)) }
                        )
                        ChatDropdownMenu(anchor, areaMenu && presented, { areaMenu = false },
                            visual = { Icon(Icons.Outlined.FilterList, null, Modifier.size(16.dp)) }) {
                            Column(Modifier.fillMaxWidth()) {
                                ChatMenuRow(L.settings.languageTexts.allParts, active = area == null) {
                                    area = null
                                    areaMenu = false
                                }
                                areas.forEach { (a, n) ->
                                    ChatMenuRow(L.settings.targets.phraseCount(a, n), active = area == a) {
                                        area = a
                                        areaMenu = false
                                        base = lang
                                    }
                                }
                            }
                        }
                    }
                }
                Text(L.settings.languageTexts.shown(rows.size), fontSize = 11.5.sp, color = muted)
            }
        }
        if (rows.isEmpty()) item(key = "empty") {
            SettingsCardRow {
                Text(L.settings.languageTexts.nothingHere, fontSize = 13.sp, color = muted, modifier = Modifier.padding(16.dp))
            }
        }
        items(rows, key = { s.keys[it] }) { i ->
            val key = s.keys[i]
            TextRow(s, l, i, editable, english, forms, feedback[key]) { valid, value ->
                if (valid) {
                    edits[key] = value
                    feedback[key] = L.common.saving
                    saver.put(key, value)
                } else {
                    edits.remove(key)
                    feedback.remove(key)
                }
            }
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TextRow(
    s: LanguageManager.Source,
    lang: LanguageManager.Language,
    i: Int,
    editable: Boolean,
    english: Boolean,
    forms: List<String>,
    feedback: String?,
    save: (Boolean, Any?) -> Unit
) {
    val key = s.keys[i]
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val status = LanguageManager.status(lang, s, i)
    val statusColor = when (status) {
        LanguageManager.Status.TRANSLATED -> ai.antigem.ui.settings.home.homeAccents()[1]
        LanguageManager.Status.OUTDATED -> ai.antigem.ui.settings.home.homeAccents()[2]
        LanguageManager.Status.MISSING -> muted.copy(alpha = 0.5f)
    }
    val plural = s.isPlural(i)
    SettingsCardRow {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!english) Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(statusColor))
                if (!english) Spacer(Modifier.width(6.dp))
                Text(key, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (status == LanguageManager.Status.OUTDATED) SmallChip(L.settings.languageTexts.englishChanged, statusColor)
            }
            SelectionContainer {
                Text(
                    if (plural) (s.values[i] as Map<*, *>).entries.joinToString("\n") { "${it.key}: ${it.value}" } else s.text(i),
                    fontSize = 13.5.sp, lineHeight = 18.sp
                )
            }
            s.notes[key]?.let { Text(it, fontSize = 11.5.sp, color = muted) }
            if (english) return@Column
            if (!editable) {
                val v = lang.strings[key]
                Text(
                    when (v) {
                        null -> L.settings.languageTexts.notTranslated
                        is Map<*, *> -> v.entries.joinToString("\n") { "${it.key}: ${it.value}" }
                        else -> v.toString()
                    },
                    fontSize = 13.5.sp, lineHeight = 18.sp, color = if (v == null) muted else MaterialTheme.colorScheme.primary
                )
                return@Column
            }
            if (plural) {
                @Suppress("UNCHECKED_CAST")
                val start = (lang.strings[key] as? Map<String, String>).orEmpty()
                val values = remember(key) { mutableStateMapOf<String, String>().apply { forms.forEach { f -> put(f, start[f].orEmpty()) } } }
                forms.forEach { f ->
                    OutlinedTextField(
                        value = values[f].orEmpty(),
                        onValueChange = { t ->
                            values[f] = t
                            val map = values.filterValues { it.isNotEmpty() }
                            save(map.isEmpty() || LanguageManager.checkText(s, i, map) == null, map.ifEmpty { null })
                        },
                        label = { Text(f) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                val map = values.filterValues { it.isNotEmpty() }
                if (map.isNotEmpty()) Problem(s, i, map)
            } else {
                var text by remember(key) { mutableStateOf(lang.strings[key] as? String ?: "") }
                OutlinedTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t
                        save(t.isEmpty() || LanguageManager.checkText(s, i, t) == null, t.ifEmpty { null })
                    },
                    placeholder = { Text(L.settings.languageTexts.translationHint, color = muted) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (text.isNotEmpty()) Problem(s, i, text)
            }
            if (feedback != null) Text(feedback, style = MaterialTheme.typography.labelSmall,
                color = if (feedback == L.settings.personal.saveFailed) MaterialTheme.colorScheme.error else muted)
        }
    }
}

/** Under a field: a text that can't be saved (unknown placeholder), or one that leaves a placeholder out. */
@Composable
private fun Problem(s: LanguageManager.Source, i: Int, value: Any) {
    val bad = LanguageManager.placeholdersOf(value) - s.placeholders(i)
    val missing = LanguageManager.missingPlaceholders(s, i, value)
    when {
        LanguageManager.checkText(s, i, value) != null -> Text(
            L.settings.languageTexts.notSaved(bad.joinToString(" ") { "{$it}" }),
            fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error
        )
        missing.isNotEmpty() -> Text(
            L.settings.languageTexts.leavesOut(missing.joinToString(" ") { "{$it}" }),
            fontSize = 11.5.sp, color = ai.antigem.ui.settings.home.homeAccents()[2]
        )
    }
}
