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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role

@Composable
internal fun TaskResults(open: (SettingsSection) -> Unit) {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_RESULTS, L.jarvis.settings.whenATaskFinishesFailsOr, keywords = "task news announce routing", jarvis = "jarvis_event_routing") {
            SettingsChoice(L.jarvis.settings.whenATaskFinishesFailsOr, P.eventRouting.state.collectAsState().value,
                listOf("model" to L.jarvis.settings.jarvisDecides, "speak" to L.jarvis.settings.justTellMe), P.eventRouting::set)
        }
        JarvisHint(if (P.eventRouting.state.collectAsState().value == "model") L.jarvis.settings.jarvisReadsTheResultTellsYou else L.jarvis.settings.jarvisJustAnnouncesItReleaseBuild)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_RESULTS, L.jarvis.settings.approvalsInsideTasks, keywords = "permission allow", jarvis = "jarvis_task_approvals") {
            SettingsChoice(L.jarvis.settings.approvalsInsideTasks, P.taskApprovals.state.collectAsState().value,
                listOf("policy" to L.jarvis.settings.useMyApprovalRules, "jarvis" to L.jarvis.settings.jarvisDecides), P.taskApprovals::set)
        }
        JarvisHint(if (P.taskApprovals.state.collectAsState().value == "jarvis") L.jarvis.settings.jarvisApprovesWhatClearlyServesThe else L.settings.assistants.approvalRules)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_RESULTS, L.jarvis.settings.reportATaskWithNoProgress, keywords = "stall stuck minutes", jarvis = "jarvis_stall_minutes") {
            SettingsChoice(L.jarvis.settings.reportATaskWithNoProgress, P.stallMinutes.state.collectAsState().value.toString(),
                listOf("0" to L.common.never, "5" to L.vscreen.settingsCard.minutes(5), "10" to L.vscreen.settingsCard.minutes(10), "20" to L.vscreen.settingsCard.minutes(20), "45" to L.vscreen.settingsCard.minutes(45)), P.stallMinutes.value.toString()) { P.stallMinutes.set(it.toInt()) }
        }
    }
    DirectoryLinks(SettingsSection.JARVIS_APPROVALS to Icons.Outlined.VerifiedUser, open = open)
}

@Composable
internal fun Announcements() {
    val done by P.announceDone.state.collectAsState()
    searchDependency(!done, "jarvis.settings.sayWhenAnyOtherChatFinishes", L.jarvis.settings.sayWhenAnyOtherChatFinishes) {
        it == "jarvis.settings.notForTheChatImLooking"
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_ANNOUNCEMENTS, L.jarvis.settings.sayWhenAnyOtherChatFinishes, hint = L.jarvis.settings.chatTitleIsDonePleaseCheck, keywords = "announce done finished", jarvis = "jarvis_announce_done") {
            SettingsSwitch(L.jarvis.settings.sayWhenAnyOtherChatFinishes, P.announceDone.state.collectAsState().value, P.announceDone::set, hint = L.jarvis.settings.chatTitleIsDonePleaseCheck)
        }
        if (done) {
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_ANNOUNCEMENTS, L.jarvis.settings.notForTheChatImLooking, keywords = "announce offscreen current") {
                SettingsSwitch(L.jarvis.settings.notForTheChatImLooking, P.announceOffscreenOnly.state.collectAsState().value, P.announceOffscreenOnly::set)
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_ANNOUNCEMENTS, L.jarvis.settings.alsoReadTheStartOfThe, hint = L.jarvis.settings.forAnnouncementsWithoutAModelTurn, keywords = "summary announce reply", jarvis = "jarvis_announce_summary") {
            SettingsSwitch(L.jarvis.settings.alsoReadTheStartOfThe, P.announceSummary.state.collectAsState().value, P.announceSummary::set, hint = L.jarvis.settings.forAnnouncementsWithoutAModelTurn)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_ANNOUNCEMENTS, L.jarvis.settings.warnWhenThe5HourUsage, hint = L.jarvis.settings.oncePerWindowAtAbout15, keywords = "limit quota", jarvis = "jarvis_announce_usage_low") {
            SettingsSwitch(L.jarvis.settings.warnWhenThe5HourUsage, P.announceUsageLow.state.collectAsState().value, P.announceUsageLow::set, hint = L.jarvis.settings.oncePerWindowAtAbout15)
        }
    }
}

@Composable
internal fun CommandCenter() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_COMMAND_CENTER, L.jarvis.settings.commandCenter, hint = L.jarvis.settings.openTheJarvisTabInThe, keywords = "manager autopilot") {
            SettingsGroupLabel(L.jarvis.settings.commandCenter)
        }
        SearchableSetting(SettingsSection.JARVIS_COMMAND_CENTER, L.jarvis.settings.readRepliesOutLoudInNew, hint = L.jarvis.settings.eachChatHasItsOwnVoice, keywords = "speak voice") {
            SettingsSwitch(L.jarvis.settings.readRepliesOutLoudInNew, P.managerSpeakDefault.state.collectAsState().value, P.managerSpeakDefault::set, hint = L.jarvis.settings.eachChatHasItsOwnVoice)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_COMMAND_CENTER, L.jarvis.settings.whenJarvisSleepsOrPollsWhile, keywords = "wait guard") {
            SettingsChoice(L.jarvis.settings.whenJarvisSleepsOrPollsWhile, P.waitGuard.state.collectAsState().value,
                listOf("interrupt" to L.jarvis.settings.stopItHandItTheNews, "remind" to L.jarvis.settings.onlyRemindIt, "off" to L.jarvis.settings.leaveIt), P.waitGuard::set)
        }
        JarvisHint(when (P.waitGuard.state.collectAsState().value) {
            "interrupt" -> L.jarvis.settings.aTurnThatWaitsSleepWait
            "remind" -> L.jarvis.settings.theNextMessageTellsItNot
            else -> L.jarvis.settings.noGuardNewsWaitsUntilJarvis
        })
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_COMMAND_CENTER, L.jarvis.settings.collectNewsBeforeSendingIt, hint = L.jarvis.settings.whateverComesInMeanwhileAndEverything, keywords = "batch delay events") {
            SettingsChoice(L.jarvis.settings.collectNewsBeforeSendingIt, P.eventBatchMs.state.collectAsState().value.toString(),
                listOf("0" to L.jarvis.settings.atOnce, "2000" to L.queue.seconds(2), "5000" to L.queue.seconds(5), "15000" to L.queue.seconds(15)), P.eventBatchMs.value.toString()) { P.eventBatchMs.set(it.toInt()) }
        }
        JarvisHint(L.jarvis.settings.whateverComesInMeanwhileAndEverything)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_COMMAND_CENTER, L.jarvis.settings.autopilotGivesUpAfter, hint = L.jarvis.settings.withAutopilotOnJarvisIsNudged, keywords = "nudges retries") {
            SettingsChoice(L.jarvis.settings.autopilotGivesUpAfter, P.autopilotMaxNudges.state.collectAsState().value.toString(),
                listOf("2" to L.settings.targets.nudges(2), "4" to L.settings.targets.nudges(4), "8" to L.settings.targets.nudges(8), "15" to L.settings.targets.nudges(15)), P.autopilotMaxNudges.value.toString()) { P.autopilotMaxNudges.set(it.toInt()) }
        }
        JarvisHint(L.jarvis.settings.withAutopilotOnJarvisIsNudged)
    }
}

@Composable
internal fun Approvals() {
    val policy by P.permissionPolicy.state.collectAsState()
    var confirmAll by remember { mutableStateOf(false) }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_APPROVALS, L.settings.assistants.policy, jarvis = "jarvis_permission_policy") {
            Column(Modifier.selectableGroup()) {
                SettingsGroupLabel(L.settings.assistants.policy)
                listOf(
                    Triple("ask_each", L.jarvis.settings.askMeEachTime, L.jarvis.settings.jarvisReadsEachRequestOutIt),
                    Triple("auto_readonly", L.jarvis.settings.autoReadOnly, L.jarvis.settings.readingFilesAndSearchingIsApproved),
                    Triple("auto_except_risky", L.jarvis.settings.autoExceptRisky, L.jarvis.settings.everythingIsApprovedExceptRiskyActions),
                    Triple("auto_all", L.jarvis.settings.autoEverything, L.jarvis.settings.nothingIsAskedUseOnlyIf)
                ).forEachIndexed { i, (id, label, detail) ->
                    if (i > 0) SettingsRule()
                    Row(Modifier.fillMaxWidth().settingsFocusRing().selectable(policy == id, role = Role.RadioButton) {
                        if (id == "auto_all") confirmAll = true else P.permissionPolicy.set(id)
                    }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(label, style = MaterialTheme.typography.titleMedium)
                            Text(detail, style = MaterialTheme.typography.bodySmall)
                        }
                        RadioButton(selected = policy == id, onClick = null)
                    }
                }
                JarvisHint(L.jarvis.settings.policyJarvisOwnToolsNeverNeed("").trim())
            }
        }
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text(L.jarvis.settings.approveEverythingAutomatically) },
            text = { Text(L.jarvis.settings.agentsWillRunCommandsEditFiles) },
            confirmButton = { TextButton(onClick = { P.permissionPolicy.set("auto_all"); confirmAll = false }) { Text(L.jarvis.settings.yesApproveEverything) } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text(L.common.cancel) } }
        )
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_APPROVALS, L.jarvis.settings.letJarvisChangeAppSettings, hint = L.jarvis.settings.themeChatFontSizeFloatingBubble, keywords = "permission theme font", jarvis = "jarvis_allow_setting_changes") {
            SettingsSwitch(L.jarvis.settings.letJarvisChangeAppSettings, P.allowSettingChanges.state.collectAsState().value, P.allowSettingChanges::set, hint = L.jarvis.settings.themeChatFontSizeFloatingBubble)
        }
    }
}
