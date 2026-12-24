package ai.antigem.ui.settings.notifications

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Mic
import ai.antigem.ui.settings.home.DirectoryLinks
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun NotificationsPage(open: (SettingsSection) -> Unit) {
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        ai.antigem.ui.attention.ChatAlertsSettings()
        Spacer(Modifier.height(SettingsGap))
        val vibrateOnDone by ai.antigem.data.agent.ChatCompletionMonitor.vibrate.collectAsState()
        val vibrateNeedsYou by ai.antigem.data.attention.AgentNotifier.vibrateNeedsYou.collectAsState()
        SettingsGroupLabel(L.settings.personal.vibration)
        SettingsCardRow {
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.agents.setupUi.vibrateWhenAChatFinishes,
                hint = L.agents.setupUi.oneLightBuzzWhenAChat, keywords = "buzz haptic done", jarvis = "vibrate_when_chat_done") {
                SettingsSwitch(L.agents.setupUi.vibrateWhenAChatFinishes, vibrateOnDone,
                    { ai.antigem.data.agent.ChatCompletionMonitor.setVibrate(it) }, hint = L.agents.setupUi.oneLightBuzzWhenAChat)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.agents.setupUi.vibrateWhenAChatNeedsYou,
                hint = L.agents.setupUi.twoShortBuzzesWhenAChat, keywords = "buzz haptic question approval") {
                SettingsSwitch(L.agents.setupUi.vibrateWhenAChatNeedsYou, vibrateNeedsYou,
                    { ai.antigem.data.attention.AgentNotifier.setVibrateNeedsYou(it) }, hint = L.agents.setupUi.twoShortBuzzesWhenAChat)
            }
        }
        Spacer(Modifier.height(SettingsGap))
        SettingsGroupLabel(L.settings.personal.manage)
        DirectoryLinks(SettingsSection.TEAMS_NOTIFICATIONS to ai.antigem.ui.settings.home.SettingsHomeIcons.Teams,
            SettingsSection.JARVIS_TASKS to Icons.Outlined.Mic, open = open)
    }
}
