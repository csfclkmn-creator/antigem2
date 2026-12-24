package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ai.antigem.BuildConfig
import ai.antigem.data.updater.*
import ai.antigem.ui.updater.AppUpdateDialog

@Composable
internal fun UpdateSettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }

    // Developer options → Always get beta updates: the switch stays on (it is changed there)
    val alwaysBeta = !BuildConfig.IS_ALPHA && ai.antigem.data.debug.DeveloperOptions.alwaysBeta(context)
    var betaUpdates by remember(alwaysBeta) { mutableStateOf(BetaUpdates.isEnabled(context)) }
    // turned off by themselves when this stable version was installed (until the user turns them on or off here)
    var betaTurnedOff by remember { mutableStateOf(BetaUpdates.turnedOffByStable(context)) }
    var showBetaConfirm by remember { mutableStateOf(false) }

    val saved = remember { BackgroundUpdateCheck.get(context) }
    var backgroundOn by remember { mutableStateOf(saved.enabled) }
    var everyText by remember { mutableStateOf(saved.every.toString()) }
    var unit by remember { mutableStateOf(saved.unit) }
    // the last valid number, saved while the field is empty or out of range
    var every by remember { mutableStateOf(saved.every) }
    val everyValid = everyText.toIntOrNull()?.takeIf { it in 1..BackgroundUpdateCheck.MAX_EVERY } != null

    fun saveInterval() = BackgroundUpdateCheck.set(context, BackgroundUpdateCheck.Interval(backgroundOn, every, unit))

    updateInfo?.let { info -> AppUpdateDialog(updateInfo = info, onDismiss = { updateInfo = null }) }

    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    fun checkUpdates() {
        if (checking) return
        checking = true
        result = null
        scope.launch {
            try {
                AppUpdateManager(context).checkForUpdates(forceCheck = true).fold({ info ->
                    error = false
                    updateInfo = info
                    result = if (info == null) L.settings.dialog.antigemIsUpToDateV(BuildConfig.VERSION_NAME)
                        else "${L.settings.systemPages.updateAvailable} v${info.versionName}"
                }, {
                    error = true
                    result = when (it) {
                        is java.net.UnknownHostException, is java.net.ConnectException -> L.settings.dialog.couldNotConnectToGithub
                        else -> it.localizedMessage ?: L.settings.systemPages.checkFailed
                    }
                })
            } finally {
                checking = false
            }
        }
    }

    if (showBetaConfirm) {
        AlertDialog(
            onDismissRequest = { showBetaConfirm = false },
            title = { Text(L.settings.updateSettings.getBetaUpdates) },
            text = {
                Text(
                    L.settings.updateSettings.betasAreEarlyVersionsForTesting2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        BetaUpdates.setEnabled(context, true)
                        betaUpdates = true
                        betaTurnedOff = false
                        showBetaConfirm = false
                        checkUpdates()
                    }
                ) { Text(L.settings.updateSettings.turnOn) }
            },
            dismissButton = { TextButton(onClick = { showBetaConfirm = false }) { Text(L.common.cancel) } }
        )
    }

    val t = L.settings.updateSettings
    ConnectionColumn {
        ConnectionCard {
            val channel = when {
                BuildConfig.IS_ALPHA -> L.settings.systemPages.alpha
                BuildConfig.IS_BETA || betaUpdates || alwaysBeta -> L.settings.systemPages.beta
                else -> L.settings.systemPages.stable
            }
            Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · $channel", style = MaterialTheme.typography.titleMedium)
            if (checking) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(L.settings.dialog.checkingGithub)
            }
            result?.let { Text(it, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            TextButton(onClick = ::checkUpdates, enabled = !checking, modifier = Modifier.searchableSetting(
                SettingsSection.UPDATES, L.settings.dialog.checkForUpdates, hint = L.settings.dialog.checksGithubReleasesForNewVersions,
                keywords = "software updates manual version upgrade"
            )) { Text(L.settings.dialog.checkForUpdates) }
        }
        if (!BuildConfig.IS_ALPHA) SettingsCardRow {
            SearchableSetting(SettingsSection.UPDATES, L.settings.updateSettings.getBetaUpdates2,
                hint = L.settings.updateSettings.earlyVersionsWithNewFeaturesBefore, keywords = "preview testing early version") {
                SettingsSwitch(t.getBetaUpdates2, betaUpdates || alwaysBeta || BuildConfig.IS_BETA, { on ->
                    if (on) showBetaConfirm = true else {
                        BetaUpdates.setEnabled(context, false)
                        betaUpdates = false
                        betaTurnedOff = false
                        result = null
                    }
                }, enabled = !checking && !BuildConfig.IS_BETA && !alwaysBeta, hint = when {
                    alwaysBeta -> t.keptOnByDeveloperOptions
                    BuildConfig.IS_BETA -> t.youreOnABetaVVersionname(BuildConfig.VERSION_NAME)
                    betaUpdates -> t.youGetEachNewBetaUntil
                    betaTurnedOff -> t.betaUpdatesTurnedOffByThemselves(BuildConfig.VERSION_NAME)
                    else -> t.youGetTheStableReleasesOnly
                })
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.UPDATES, L.settings.updateSettings.checkInTheBackground,
                hint = L.settings.updateSettings.notifiesYouWhenANewVersion, keywords = "automatic schedule interval notify") {
                SettingsSwitch(t.checkInTheBackground, backgroundOn, { backgroundOn = it; saveInterval() },
                    hint = if (backgroundOn) t.antigemChecksDescribeInTheBackground(L.settings.systemPages.cadence(every, unit.label.lowercase()))
                    else t.noBackgroundChecksAntigemStillChecks)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.UPDATES, L.settings.updateSettings.every) {
                OutlinedTextField(everyText, { input ->
                    everyText = input.filter(Char::isDigit).take(3)
                    everyText.toIntOrNull()?.takeIf { it in 1..BackgroundUpdateCheck.MAX_EVERY }?.let {
                        every = it
                        saveInterval()
                    }
                }, modifier = Modifier.fillMaxWidth().padding(16.dp), label = { Text(t.every) },
                    singleLine = true, enabled = backgroundOn, isError = !everyValid,
                    supportingText = if (everyValid) null else ({ Text(t.enterANumberFrom1To(BackgroundUpdateCheck.MAX_EVERY)) }),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            }
            SearchableSetting(SettingsSection.UPDATES, L.settings.systemPages.interval) {
                SettingsChoice(L.settings.systemPages.interval, unit, BackgroundUpdateCheck.IntervalUnit.entries.map { it to it.label }) {
                    unit = it
                    saveInterval()
                }
            }
        }
    }
}
