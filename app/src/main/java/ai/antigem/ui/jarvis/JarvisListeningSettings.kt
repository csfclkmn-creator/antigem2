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
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt

@Composable
internal fun PausePreview() {
    val auto by P.autoSend.state.collectAsState()
    val silence by P.silenceMs.state.collectAsState()
    val mode by P.sendMode.state.collectAsState()
    SettingsPreview {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(L.settings.assistants.speech, Modifier.padding(12.dp))
        }
        if (auto) {
            val duration = L.queue.seconds("%.1f".format(silence / 1000f))
            Text(if (mode == "pause") L.settings.assistants.fixedExample(duration) else L.settings.assistants.smartExample(duration))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { silence.coerceIn(600, 4000) / 4000f }, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Outlined.Send, null)
            }
        } else Text(L.jarvis.settings.manualSend)
    }
}

@Composable
internal fun WhenToSend() {
    PausePreview()
    val auto by P.autoSend.state.collectAsState()
    searchDependency(!auto, "jarvis.settings.sendAutomaticallyWhenIPause", L.jarvis.settings.sendAutomaticallyWhenIPause) {
        it == "settings.assistants.pauseType"
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.sendAutomaticallyWhenIPause, hint = L.jarvis.settings.offNothingIsSentWhileYou, keywords = "auto send silence", jarvis = "jarvis_auto_send") {
            SettingsSwitch(L.jarvis.settings.sendAutomaticallyWhenIPause, P.autoSend.state.collectAsState().value, P.autoSend::set, hint = L.jarvis.settings.offNothingIsSentWhileYou)
        }
        if (auto) {
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_SEND, L.settings.assistants.pauseType, jarvis = "jarvis_auto_send_style") {
                SettingsChoice(L.settings.assistants.pauseType, if (P.sendMode.state.collectAsState().value == "pause") "pause" else "smart",
                    listOf("smart" to L.jarvis.settings.smartPause, "pause" to L.jarvis.settings.fixedPause), P.sendMode::set)
            }
            JarvisHint(if (P.sendMode.state.collectAsState().value == "pause") L.jarvis.settings.sentAfterAFixedPauseA else L.jarvis.settings.jarvisWaitsLongerWhenYouSound)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.pauseBeforeSending, keywords = "silence delay seconds", jarvis = "jarvis_pause_seconds") {
            JarvisInset {
                SettingsSlider(L.jarvis.settings.pauseBeforeSending, P.silenceMs.state.collectAsState().value.toFloat(), 600f..4000f, 0,
                    format = { L.queue.seconds("%.1f".format(it / 1000f)) }, adjustment = 100f, onChange = { P.silenceMs.set(it.roundToInt()) })
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_SEND, L.jarvis.settings.answersToJarvisQuestions, keywords = "reply send pause", jarvis = "jarvis_answer_send") {
            SettingsChoice(L.jarvis.settings.answersToJarvisQuestions, P.answerSend.state.collectAsState().value,
                listOf("same" to L.jarvis.settings.likeEverythingElse, "auto" to L.jarvis.settings.sendOnPause), P.answerSend::set)
        }
        JarvisHint(if (P.answerSend.state.collectAsState().value == "auto") L.jarvis.settings.whenJarvisJustAskedYouSomething else L.jarvis.settings.answersAreSentExactlyLikeEverything)
    }
    SendPhrases()
}

@Composable
internal fun FollowUp() {
    val listenAfter by P.listenAfter.state.collectAsState()
    searchDependency(listenAfter == "never", "jarvis.settings.afterJarvisSpeaksListenForYour",
        L.jarvis.settings.afterJarvisSpeaksListenForYour) { it == "jarvis.settings.waitForAReply" }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_FOLLOW_UP, L.jarvis.settings.afterJarvisSpeaksListenForYour, keywords = "follow up microphone reply", jarvis = "jarvis_listen_after") {
            SettingsChoice(L.jarvis.settings.afterJarvisSpeaksListenForYour, P.listenAfter.state.collectAsState().value,
                listOf("auto" to L.jarvis.settings.whenItExpectsAnAnswer, "always" to L.common.always, "never" to L.common.never), P.listenAfter::set)
        }
        JarvisHint(when (listenAfter) {
            "always" -> L.jarvis.settings.theMicrophoneOpensAfterEveryAnswer
            "never" -> L.jarvis.settings.theMicrophoneOnlyOpensWhenYou
            else -> L.jarvis.settings.jarvisDecidesAfterDoneWantMe
        })
        if (listenAfter != "never") {
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_FOLLOW_UP, L.jarvis.settings.waitForAReply, hint = L.jarvis.settings.ifYouSayNothingAtAll, keywords = "follow up seconds timeout", jarvis = "jarvis_follow_up_seconds") {
                JarvisInset {
                    SettingsSlider(L.jarvis.settings.waitForAReply, P.followUpSeconds.state.collectAsState().value.toFloat(), 2f..30f, 0,
                        format = { L.queue.seconds(it.roundToInt()) }, adjustment = 1f, onChange = { P.followUpSeconds.set(it.roundToInt()) })
                }
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_FOLLOW_UP, L.jarvis.settings.longestSingleMessage, keywords = "max capture length seconds", jarvis = "jarvis_max_listen_seconds") {
            JarvisInset {
                SettingsSlider(L.jarvis.settings.longestSingleMessage, P.maxListenSeconds.state.collectAsState().value.toFloat(), 15f..300f, 0,
                    format = { L.queue.seconds(it.roundToInt()) }, adjustment = 1f, onChange = { P.maxListenSeconds.set(it.roundToInt()) })
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_FOLLOW_UP, L.jarvis.settings.talkingToOtherPeopleNearby, keywords = "side talk ignore conversation", jarvis = "jarvis_side_talk") {
            SettingsChoice(L.jarvis.settings.talkingToOtherPeopleNearby, P.sideTalk.state.collectAsState().value,
                listOf("off" to L.common.off, "smart" to L.jarvis.settings.smart, "strict" to L.jarvis.settings.strict), P.sideTalk::set)
        }
        JarvisHint(when (P.sideTalk.state.collectAsState().value) {
            "off" -> L.jarvis.settings.everythingHeardIsForJarvis
            "strict" -> L.jarvis.settings.duringFollowUpListeningJarvisOnly
            else -> L.jarvis.settings.duringFollowUpListeningJarvisIgnores
        })
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_FOLLOW_UP, L.jarvis.settings.tonesWhenTheMicrophoneOpensAnd, keywords = "sound beep earcons", jarvis = "jarvis_earcons") {
            SettingsSwitch(L.jarvis.settings.tonesWhenTheMicrophoneOpensAnd, P.earcons.state.collectAsState().value, P.earcons::set)
        }
    }
}

@Composable
internal fun Interruptions(open: (SettingsSection) -> Unit) {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_INTERRUPTIONS, L.jarvis.settings.speakingWhileJarvisIsStillWorking, keywords = "interrupt queue busy", jarvis = "jarvis_busy_behavior") {
            SettingsChoice(L.jarvis.settings.speakingWhileJarvisIsStillWorking, P.busyBehavior.state.collectAsState().value,
                listOf("queue" to L.jarvis.settings.waitForIt, "interrupt" to L.jarvis.settings.alwaysInterrupt, "smart" to L.jarvis.settings.myInterruptPhrases), P.busyBehavior::set)
        }
        if (P.busyBehavior.state.collectAsState().value == "smart") JarvisHint(L.jarvis.settings.onlyAMessageThatStartsWith)
    }
    DirectoryLinks(SettingsSection.JARVIS_SHORTCUTS to Icons.Outlined.KeyboardVoice, open = open)
}

@Composable
internal fun Recognition() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_RECOGNITION, L.jarvis.settings.speechRecognition, hint = L.jarvis.settings.thisDeviceUsesAndroidsRecognizerAnd, keywords = "stt transcription dictation") {
            SettingsChoice(L.jarvis.settings.speechRecognition, P.sttEngine.state.collectAsState().value,
                listOf("auto" to L.jarvis.settings.sameAsAgent, "claude" to L.common.claude, "agy" to L.common.antigravity, "android" to L.jarvis.settings.thisDevice), P.sttEngine::set)
        }
        JarvisHint(L.jarvis.settings.thisDeviceUsesAndroidsRecognizerAnd)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_RECOGNITION, L.jarvis.settings.languageEGEnHiEs, keywords = "speech recognition locale") {
            JarvisInset {
                SettingsField(L.jarvis.settings.languageEGEnHiEs, P.sttLanguage.state.collectAsState().value, Modifier.fillMaxWidth(),
                    secret = false, changed = P.sttLanguage::set)
            }
        }
    }
}
