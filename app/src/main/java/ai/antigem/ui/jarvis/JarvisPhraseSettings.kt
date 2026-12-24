package ai.antigem.ui.jarvis

import ai.antigem.data.jarvis.JarvisPreferences as P
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.antigem.ui.settings.home.DirectoryLinks
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisPhrases as J
import ai.antigem.ui.settings.search.searchDependency
import ai.antigem.ui.settings.search.searchableSetting
import android.widget.Toast
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun WakeJarvis(open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    val enabled by P.enabled.state.collectAsState()
    val phraseMode = P.hotword.state.collectAsState().value == "phrase"
    searchDependency(!phraseMode, "jarvis.settings.trigger", L.jarvis.settings.trigger) {
        it == "settings.targets.wake" || it == "settings.assistants.match"
    }
    SettingsCardRow {
        JarvisHint(L.settings.assistants.listeningWarning)
        SearchableSetting(SettingsSection.JARVIS_WAKE, L.jarvis.settings.trigger, keywords = "wake phrase hotword button", jarvis = "jarvis_trigger") {
            SettingsChoice(L.jarvis.settings.trigger, P.hotword.state.collectAsState().value,
                listOf("push" to L.jarvis.settings.buttonTileHeadset, "phrase" to L.jarvis.settings.wakePhraseToo), P.hotword::set)
        }
        if (phraseMode) {
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_WAKE, L.settings.targets.wake, jarvis = "jarvis_wake_phrase") {
                val raw by P.wakePhrase.state.collectAsState()
                val list = raw.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(P.wakePhrase.default) }
                Phrases(L.settings.targets.wake, list, wake = true) { P.wakePhrase.set(it.joinToString(", ")) }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_WAKE, L.settings.assistants.match, jarvis = "jarvis_wake_match") {
                SettingsChoice(L.settings.assistants.match, P.wakeMatch.state.collectAsState().value,
                    listOf("phrase" to L.jarvis.settings.wholePhrase, "name" to L.jarvis.settings.theNameAlone), P.wakeMatch::set)
            }
            JarvisHint(L.jarvis.settings.heyJarvisOpenMyProjectStarts)
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_WAKE, L.jarvis.settings.handsFreeMode,
            hint = L.jarvis.settings.keepsJarvisMicrophoneServiceRunningSo, keywords = "screen off background microphone") {
            SettingsSwitch(L.jarvis.settings.handsFreeMode, P.handsFree.state.collectAsState().value,
                JarvisController::setHandsFree, enabled = enabled,
                hint = if (enabled) L.jarvis.settings.keepsJarvisMicrophoneServiceRunningSo else L.jarvis.settings.turnOnJarvisFirstSettingsJarvis)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_WAKE, L.jarvis.settings.headsetButton, hint = L.jarvis.settings.withHandsFreeOnOnePress, keywords = "earphones bluetooth media", jarvis = "jarvis_headset_button") {
            SettingsSwitch(L.jarvis.settings.headsetButton, P.headsetButton.state.collectAsState().value, P.headsetButton::set, hint = L.jarvis.settings.withHandsFreeOnOnePress)
        }
    }
    if (!enabled) DirectoryLinks(SettingsSection.JARVIS to Icons.Outlined.Mic, open = open)
    else if (!JarvisController.hasMic()) DirectoryLinks(SettingsSection.JARVIS_SETUP to Icons.Outlined.Checklist, open = open)
    SettingsCardRow {
        JarvisHint(L.jarvis.settings.quickSettingsTilePullDownThe)
        JarvisHint(L.jarvis.settings.alsoLongPressTheAntigemIcon)
        JarvisInset {
            TextButton(modifier = Modifier.searchableSetting(SettingsSection.JARVIS_WAKE, L.common.addToHomeScreen,
                keywords = "shortcut launcher icon"), onClick = {
                ai.antigem.data.jarvis.JarvisLauncher.askPin(context) {
                    Toast.makeText(it, L.jarvis.settings.thisLauncherCantAddShortcutsLong, Toast.LENGTH_LONG).show()
                }
            }) { Text(L.common.addToHomeScreen) }
        }
    }
}

@Composable
internal fun SendPhrases() {
    val send by P.sendPhrasesOn.state.collectAsState()
    val cancel by P.cancelPhrasesOn.state.collectAsState()
    val sendList = J.parse(P.sendPhrases.state.collectAsState().value)
    val cancelList = J.parse(P.cancelPhrases.state.collectAsState().value)
    searchDependency(!send, "jarvis.settings.sendWithAPhrase", L.jarvis.settings.sendWithAPhrase) { it == "jarvis.settings.sendPhrases" }
    searchDependency(!cancel, "jarvis.settings.cancelWithAPhrase", L.jarvis.settings.cancelWithAPhrase) { it == "jarvis.settings.cancelPhrases" }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.sendWithAPhrase, hint = L.jarvis.settings.endWithOneOfTheseAnd, keywords = "send word voice command", jarvis = "jarvis_send_phrases_on") {
            SettingsSwitch(L.jarvis.settings.sendWithAPhrase, P.sendPhrasesOn.state.collectAsState().value, P.sendPhrasesOn::set, hint = L.jarvis.settings.endWithOneOfTheseAnd)
        }
        if (send) SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.sendPhrases, jarvis = "jarvis_send_phrases") {
            Phrases(L.jarvis.settings.sendPhrases, sendList, cancelList, J.SUGGESTED_SEND) { P.sendPhrases.set(J.format(it)) }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.cancelWithAPhrase, hint = L.jarvis.settings.endWithOneOfTheseAnd2, keywords = "discard word voice command", jarvis = "jarvis_cancel_phrases_on") {
            SettingsSwitch(L.jarvis.settings.cancelWithAPhrase, P.cancelPhrasesOn.state.collectAsState().value, P.cancelPhrasesOn::set, hint = L.jarvis.settings.endWithOneOfTheseAnd2)
        }
        if (cancel) SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.cancelPhrases, jarvis = "jarvis_cancel_phrases") {
            Phrases(L.jarvis.settings.cancelPhrases, cancelList, sendList, J.SUGGESTED_CANCEL) { P.cancelPhrases.set(J.format(it)) }
        }
        if (send || cancel) JarvisHint(L.jarvis.settings.aPhraseOnlyCountsAtThe)
    }
}

@Composable
internal fun Shortcuts() {
    val shortcuts = listOf(P.cmdStop, P.cmdBye, P.cmdRepeat, P.cmdSlower, P.cmdFaster, P.cmdQuietOn, P.cmdQuietOff, P.cmdNewSession, P.interruptPhrases)
    val lists = shortcuts.map { J.parse(it.state.collectAsState().value) }
    @Composable fun shortcut(index: Int, name: String, id: String) {
        val others = lists.filterIndexed { i, _ -> i != index }.flatten()
        Phrases(name, lists[index], others, J.SUGGESTED_SHORTCUTS[id].orEmpty()) {
            shortcuts[index].set(J.format(it))
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.voiceShortcuts, hint = L.jarvis.settings.yourOwnPhrasesThatActAt, keywords = "commands phrases stop repeat interrupt") {
            SettingsGroupLabel(L.jarvis.settings.voiceShortcuts)
        }
        JarvisHint(L.jarvis.settings.yourOwnPhrasesThatActAt)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.stopEverything) {
            shortcut(0, L.jarvis.settings.stopEverything, "stop")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.endTheConversation) {
            shortcut(1, L.jarvis.settings.endTheConversation, "bye")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.repeatTheLastAnswer) {
            shortcut(2, L.jarvis.settings.repeatTheLastAnswer, "repeat")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.speakSlower) {
            shortcut(3, L.jarvis.settings.speakSlower, "slower")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.speakFaster) {
            shortcut(4, L.jarvis.settings.speakFaster, "faster")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.quietModeOn) {
            shortcut(5, L.jarvis.settings.quietModeOn, "quiet_on")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.quietModeOff) {
            shortcut(6, L.jarvis.settings.quietModeOff, "quiet_off")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.startANewSession) {
            shortcut(7, L.jarvis.settings.startANewSession, "new_session")
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SHORTCUTS, L.jarvis.settings.interruptJarvisWorkStartsAMessage) {
            shortcut(8, L.jarvis.settings.interruptJarvisWorkStartsAMessage, "interrupt")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Phrases(
    title: String, phrases: List<String>, other: List<String> = emptyList(), defaults: List<String> = emptyList(),
    wake: Boolean = false, change: (List<String>) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val normalized = J.normalize(input)
    val error = when {
        normalized.isEmpty() -> null
        phrases.any { J.normalize(it) == normalized } -> L.jarvis.settings.pIsAlreadyInTheList(normalized)
        normalized in other -> L.settings.assistants.duplicate
        else -> null
    }
    JarvisInset {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L.settings.targets.phraseCount(title, phrases.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) L.common.done else L.common.edit) }
        }
        if (!expanded) return@JarvisInset
        if (phrases.isEmpty()) Text(L.jarvis.settings.noPhrasesYet)
        FlowRow {
            phrases.forEach { phrase ->
                TextButton(onClick = {
                    if (phrases.size == 1) confirm = true else change(phrases - phrase)
                }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(phrase, Modifier.weight(1f, fill = false))
                    Icon(Icons.Outlined.Close, L.common.remove)
                }
            }
        }
        SettingsField(L.jarvis.settings.addAWordOrAWhole, input, Modifier.fillMaxWidth(), error = error) { input = it }
        if (normalized.isNotEmpty() && J.isRisky(normalized)) Text(L.settings.assistants.shortPhrase)
        val missing = defaults.map(J::normalize).filter { it !in phrases && it !in other }
        FlowRow {
            TextButton(enabled = normalized.isNotBlank() && error == null, onClick = {
                change(phrases + normalized)
                input = ""
            }) { Text(L.common.add) }
            if (missing.isNotEmpty()) TextButton(onClick = { change(phrases + missing) }) {
                Text(L.settings.targets.suggestions(missing.size))
            }
            if (phrases.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text(L.jarvis.settings.removeAll) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(title) },
        text = { Text(if (wake) L.settings.assistants.resetWake else L.settings.assistants.clearPhrases) },
        confirmButton = { TextButton(onClick = {
            change(if (wake) listOf(P.wakePhrase.default) else emptyList())
            confirm = false
        }) { Text(if (wake) L.settings.dialog.reset else L.jarvis.settings.removeAll) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(L.common.cancel) } })
}
