package ai.antigem.ui.settings.chat

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun MessageQueueSettings(manager: ai.antigem.data.agent.queue.MessageQueueManager) {
    val settings by manager.settings.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!settings.enabled, "queue.enable", L.queue.enable) {
        it.startsWith("queue.")
    }
    ai.antigem.ui.settings.search.searchDependency(settings.enabled && !settings.automatic, "queue.automatic", L.queue.automatic) {
        it == "queue.delay"
    }
    var seconds by remember(settings.delaySeconds) { mutableStateOf(settings.delaySeconds) }
    SettingsForm {
        part("preview", "sample") {
            SettingsPreview {
                Text(L.settings.personal.running, color = MaterialTheme.colorScheme.primary)
                if (settings.enabled) {
                    Text(L.settings.eta.question, Modifier.align(Alignment.End))
                    Text(L.settings.personal.pending + " · " + if (settings.automatic) L.queue.seconds(seconds)
                        else L.queue.manual, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        part("enable", "switch", "queue.enable") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.enable, hint = L.queue.about, keywords = "pending follow ups queue prompts") {
                    SettingsSwitch(L.queue.enable, settings.enabled, { manager.configure(settings.copy(enabled = it)) })
                }
            }
        }
        if (settings.enabled) part("codex", "choice", "queue.codexMode") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.codexMode, keywords = "codex queue steer current turn follow up") {
                    SettingsChoice(
                        L.queue.codexMode, settings.steerCodex,
                        listOf(false to L.queue.codexQueue, true to L.queue.codexSteer)
                    ) { manager.configure(settings.copy(steerCodex = it)) }
                }
            }
        }
        if (settings.enabled) part("delivery", "time", "queue.automatic", "queue.delay") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.automatic, hint = L.queue.deliveryInfo, keywords = "manual queue delivery") {
                    SettingsSwitch(L.queue.automatic, settings.automatic, { manager.configure(settings.copy(automatic = it)) },
                        hint = if (settings.automatic) null else L.settings.personal.manual)
                }
                if (settings.automatic) {
                    SettingsRule()
                    SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.delay, keywords = "queue seconds automatic") {
                        Box(Modifier.padding(16.dp)) {
                            SettingsSlider(L.queue.delay, seconds.toFloat(), 0f..10f, 9,
                                { L.queue.seconds(it.toInt()) }, { seconds = kotlin.math.round(it).toInt() },
                                onFinished = { manager.configure(settings.copy(delaySeconds = seconds)) })
                        }
                    }
                }
            }
        }
        if (settings.enabled) part("pause", "switch", "queue.persist", "queue.pauseError", "queue.pauseStop") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.persist, hint = L.queue.persistInfo, keywords = "queue save restore") {
                    SettingsSwitch(L.queue.persist, settings.persist, { manager.configure(settings.copy(persist = it)) }, hint = L.queue.persistInfo)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.pauseError, hint = L.queue.errorInfo, keywords = "queue failure") {
                    SettingsSwitch(L.queue.pauseError, settings.pauseOnError, { manager.configure(settings.copy(pauseOnError = it)) }, hint = L.queue.errorInfo)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.MESSAGE_QUEUE, L.queue.pauseStop, hint = L.queue.stopInfo, keywords = "queue cancel") {
                    SettingsSwitch(L.queue.pauseStop, settings.pauseOnStop, { manager.configure(settings.copy(pauseOnStop = it)) }, hint = L.queue.stopInfo)
                }
            }
        }
    }
}
