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
import ai.antigem.ui.settings.search.searchableSetting
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun Personality() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_PERSONALITY, L.jarvis.settings.jarvisSpeaksAs, hint = L.jarvis.settings.theGrammaticalGenderJarvisUsesFor, keywords = "gender persona female male", jarvis = "jarvis_persona") {
            SettingsChoice(L.jarvis.settings.jarvisSpeaksAs, P.persona.state.collectAsState().value,
                listOf("" to L.jarvis.settings.notSet, "female" to L.jarvis.settings.female, "male" to L.jarvis.settings.male, "neutral" to L.jarvis.settings.neutral), P.persona::set)
        }
        JarvisHint(L.jarvis.settings.theGrammaticalGenderJarvisUsesFor)
    }
    SettingsPreview {
        Text(when (P.persona.state.collectAsState().value) {
            "female" -> L.settings.assistants.femaleExample
            "male" -> L.settings.assistants.maleExample
            else -> L.settings.assistants.neutralExample
        })
    }
    SettingsCardRow {
        JarvisInset {
            OutlinedTextField(P.aboutUser.state.collectAsState().value, { P.aboutUser.set(it.take(2000)) },
                Modifier.fillMaxWidth().searchableSetting(SettingsSection.JARVIS_PERSONALITY,
                    L.jarvis.settings.aboutYouAndExtraInstructions, hint = L.jarvis.settings.sentWithTheFirstMessageOf,
                    keywords = "instructions notes prompt name"),
                label = { Text(L.jarvis.settings.aboutYouAndExtraInstructions) }, minLines = 3, maxLines = 8)
            Text(L.settings.assistants.personalSharing, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun Visibility() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_VISIBILITY, L.jarvis.settings.jarvisChatsInTheChatList, keywords = "show hide all chats") {
            SettingsChoice(L.jarvis.settings.jarvisChatsInTheChatList, P.jarvisInAll.state.collectAsState().value,
                listOf("none" to L.jarvis.settings.onlyUnderJarvis, "text" to L.jarvis.settings.myJarvisChatsInAllToo, "all" to L.jarvis.settings.allJarvisChatsInAllToo), P.jarvisInAll::set)
        }
    }
    val visibility by P.jarvisInAll.state.collectAsState()
    SettingsPreview {
        Text(L.settings.assistants.jarvisTab, style = MaterialTheme.typography.labelLarge)
        Text(L.settings.assistants.typedChat)
        Text(L.settings.assistants.voiceChat)
        HorizontalDivider()
        Text(L.settings.assistants.allTab, style = MaterialTheme.typography.labelLarge)
        Text(L.settings.assistants.workChat)
        if (visibility in listOf("text", "all")) Text(L.settings.assistants.typedChat)
        if (visibility == "all") Text(L.settings.assistants.voiceChat)
    }
}

@Composable
internal fun JarvisContext(open: (SettingsSection) -> Unit) {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_CONTEXT, L.jarvis.settings.sendLiveContextWithEveryMessage, hint = L.jarvis.settings.screenProjectChatOnScreenTasks, keywords = "context prompt screen", jarvis = "jarvis_context_in_prompt") {
            SettingsSwitch(L.jarvis.settings.sendLiveContextWithEveryMessage, P.contextInPrompt.state.collectAsState().value, P.contextInPrompt::set, hint = L.jarvis.settings.screenProjectChatOnScreenTasks)
        }
    }
    SettingsCardRow {
        JarvisInset {
            Text(L.settings.assistants.jarvisOnly, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(P.memory.state.collectAsState().value, { P.memory.set(it.take(4000)) },
                Modifier.fillMaxWidth().searchableSetting(SettingsSection.JARVIS_CONTEXT,
                    L.jarvis.settings.jarvisMemoryJarvisCanEditThis, keywords = "notes remember"),
                label = { Text(L.jarvis.settings.jarvisMemoryJarvisCanEditThis) }, minLines = 3, maxLines = 8)
        }
    }
    DirectoryLinks(SettingsSection.AGENT_MEMORY to Icons.Outlined.Psychology, open = open)
}

@Composable
internal fun FreshChat() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_FRESH, L.jarvis.settings.startAFreshChatAfterIdle, keywords = "new session rotate minutes", jarvis = "jarvis_rotate_idle_minutes") {
            SettingsChoice(L.jarvis.settings.startAFreshChatAfterIdle, P.rotateIdleMinutes.state.collectAsState().value.toString(),
                listOf("0" to L.common.never, "5" to L.vscreen.settingsCard.minutes(5), "15" to L.vscreen.settingsCard.minutes(15), "30" to L.vscreen.settingsCard.minutes(30), "60" to L.privateSpace.settings.hours(1), "180" to L.privateSpace.settings.hours(3)), P.rotateIdleMinutes.value.toString()) { P.rotateIdleMinutes.set(it.toInt()) }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_FRESH, L.jarvis.settings.startAFreshChatAfterThis, keywords = "new session rotate messages", jarvis = "jarvis_rotate_max_messages") {
            SettingsChoice(L.jarvis.settings.startAFreshChatAfterThis, P.rotateMaxMessages.state.collectAsState().value.toString(),
                listOf("0" to L.common.never, "10" to "10", "20" to "20", "40" to "40", "80" to "80"), P.rotateMaxMessages.value.toString()) { P.rotateMaxMessages.set(it.toInt()) }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_FRESH, L.jarvis.settings.carryTheConversationOver, hint = L.jarvis.settings.aNewChatStartsWithThe, keywords = "summary new session") {
            SettingsSwitch(L.jarvis.settings.carryTheConversationOver, P.carryOver.state.collectAsState().value, P.carryOver::set, hint = L.jarvis.settings.aNewChatStartsWithThe)
        }
    }
    val context = LocalContext.current
    SettingsCardRow {
        JarvisInset {
            Text(L.jarvis.settings.currentChatMessages(P.currentChatMessages.state.collectAsState().value))
            TextButton(modifier = Modifier.searchableSetting(SettingsSection.JARVIS_FRESH,
                L.jarvis.settings.startAFreshChatNow, keywords = "new session reset"), onClick = {
                JarvisController.newSession(carry = P.carryOver.value)
                Toast.makeText(context, L.jarvis.settings.theNextMessageStartsANew, Toast.LENGTH_SHORT).show()
            }) { Text(L.jarvis.settings.startAFreshChatNow) }
        }
    }
}
