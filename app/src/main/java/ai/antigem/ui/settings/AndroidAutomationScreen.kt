package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.adb.AdbConnectManager
import ai.antigem.data.adb.DeviceAccess
import ai.antigem.data.adb.RootShell
import ai.antigem.data.adb.ShizukuShell
import ai.antigem.data.automation.AndroidAutomation
import ai.antigem.theme.QuotaGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

/**
 * Android Automation has no on/off switch: it is "on" once the user grants the Accessibility service here,
 * and the android_automation_mcp server refuses to connect until then.
 */
@Composable
fun AndroidAutomationScreen(cardBg: Color, cardBorder: BorderStroke, onOpenAdbConnect: () -> Unit, agentLinks: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = setupForeground()
    val scroll = rememberScrollState()
    var returning by rememberSaveable { mutableStateOf(false) }
    fun openAccessibility() {
        returning = true
        AndroidAutomation.openAccessibilitySettings(context)
    }
    if (active) LaunchedEffect(Unit) {
        AdbConnectManager.init(context)
        DeviceAccess.init(context)
    }
    val adb by AdbConnectManager.state.collectAsState()
    val accessMode by DeviceAccess.mode.collectAsState()
    val shizuku by ShizukuShell.status.collectAsState()
    val root by RootShell.state.collectAsState()

    var running by remember { mutableStateOf(AndroidAutomation.isServiceRunning()) }
    var enabledInSettings by remember { mutableStateOf(AndroidAutomation.isServiceEnabledInSettings(context)) }
    if (active) LaunchedEffect(Unit) {
        while (true) {
            running = AndroidAutomation.isServiceRunning()
            enabledInSettings = AndroidAutomation.isServiceEnabledInSettings(context)
            if (returning) {
                returning = false
                if (!running) scroll.scrollTo(0)
            }
            delay(1000)
        }
    }
    var enablingViaAdb by remember { mutableStateOf(false) }
    var adbError by remember(accessMode) { mutableStateOf<String?>(null) }
    val adbDevice = adb.connectedDevice
    if (active) LaunchedEffect(Unit) {
        while (true) {
            ShizukuShell.refresh()
            delay(2000)
        }
    }
    // the picked way in (Settings → ADB Connect) is usable now; ADB may also connect by itself when it's needed
    val accessReady = when (accessMode) {
        DeviceAccess.Mode.ADB -> adbDevice != null
        DeviceAccess.Mode.SHIZUKU -> shizuku.ready
        DeviceAccess.Mode.ROOT -> root.check == RootShell.Check.GRANTED
    }
    val accessDetail = when (accessMode) {
        DeviceAccess.Mode.ADB -> adbDevice?.serial
        DeviceAccess.Mode.SHIZUKU -> if (shizuku.ready) shizuku.userLabel else null
        DeviceAccess.Mode.ROOT -> if (accessReady) L.common.root else null
    }

    Column(
        Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Status
        val (tint, title, subtitle) = when {
            running -> Triple(QuotaGreen, L.common.allowed, L.settings.androidAutomation.agentsWithTheAndroidAutomationMcp)
            enabledInSettings -> Triple(Amber, L.settings.androidAutomation.notRunning, L.settings.androidAutomation.theServiceIsOnButAndroid)
            else -> Triple(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), L.settings.androidAutomation.notAllowed, L.settings.androidAutomation.grantThePermissionsBelowToUse)
        }
        SettingsCardRow {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Outlined.TouchApp, null, tint = tint, modifier = Modifier.size(24.dp))
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                Hint(subtitle)
                Text(L.settings.androidAutomation.thisGivesAiAgentsFullControl,
                    fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.error)
            }
        }

        ai.antigem.ui.settings.search.searchDependency(true, "settings.androidAutomation.accessibilityService",
            L.settings.androidAutomation.accessibilityService) {
            (running && it == "settings.androidAutomation.openAccessibility") ||
                (!running && it == "settings.androidAutomation.turnOffInAccessibility")
        }
        // 1. Accessibility service (required)
        SearchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.accessibilityService, hint = L.settings.androidAutomation.readsTheScreenTapsSwipesTypes, keywords = "permission tap control") {
            StepCard(1, L.settings.androidAutomation.accessibilityService, if (running) L.common.allowed else L.common.required, cardBg, cardBorder, badgeColor = if (running) QuotaGreen else Amber) {
                Hint(L.settings.androidAutomation.readsTheScreenTapsSwipesTypes)
                CheckRow(L.settings.androidAutomation.antigemAndroidAutomation, enabledInSettings)
                CheckRow(L.common.running, running)
                if (!running) {
                    SettingsActions(Modifier.fillMaxWidth()) {
                        Button(
                            modifier = Modifier.searchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.openAccessibility),
                            onClick = ::openAccessibility
                        ) { Text(L.settings.androidAutomation.openAccessibility, textAlign = TextAlign.Center) }
                        if (accessReady) OutlinedButton(
                            enabled = !enablingViaAdb,
                            onClick = {
                                enablingViaAdb = true; adbError = null
                                val method = accessMode
                                scope.launch {
                                    try {
                                        AndroidAutomation.enableViaShell(context, method).onFailure {
                                            if (DeviceAccess.mode.value == method) adbError = it.message
                                        }
                                    } finally {
                                        enablingViaAdb = false
                                    }
                                }
                            }
                        ) {
                            Text(
                                if (enablingViaAdb) L.settings.androidAutomation.turningOn
                                else L.settings.androidAutomation.turnOnWithLabel(accessMode.label),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    adbError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(L.settings.androidAutomation.switchGreyedOutOrRestrictedSetting, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                L.settings.androidAutomation.android13BlocksThisForApps,
                                fontSize = 12.sp
                            )
                            TextButton(contentPadding = PaddingValues(0.dp), onClick = {
                                returning = true
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }) { Text(L.settings.androidAutomation.openAppInfo) }
                        }
                    }
                } else {
                    OutlinedButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.turnOffInAccessibility), onClick = ::openAccessibility) { Text(L.settings.androidAutomation.turnOffInAccessibility) }
                }
            }
        }

        // 2. Screenshots come with the service on Android 11+
        val screenshots = AndroidAutomation.canTakeScreenshots()
        SearchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.screenshots, keywords = "screen capture image") {
            StepCard(2, L.settings.androidAutomation.screenshots, if (screenshots && running) L.common.allowed else null, cardBg, cardBorder) {
                Hint(
                    if (screenshots) L.settings.androidAutomation.includedWithTheAccessibilityServiceApps
                    else L.settings.androidAutomation.android10AndOlderCantTake
                )
            }
        }

        // 3. Shell access (optional): ADB, Shizuku or root, picked in ADB Connect
        SearchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.shellAccessOptional, hint = L.settings.androidAutomation.addsWhatAccessibilityCantDoPressing, keywords = "adb shizuku root") {
            StepCard(3, L.settings.androidAutomation.shellAccessOptional, if (accessReady) L.common.ready else L.common.optional, cardBg, cardBorder,
                badgeColor = if (accessReady) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) {
                Hint(L.settings.androidAutomation.addsWhatAccessibilityCantDoPressing)
                CheckRow(accessMode.label, accessReady)
                accessDetail?.let { Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }

            }
        }

        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.PhonelinkSetup, MaterialTheme.colorScheme.primary,
            SettingsSection.ADB_CONNECT.title, onClick = onOpenAdbConnect)))

        // 4. Virtual screen (Android 11+): apps the AI opens run on a hidden second screen
        ai.antigem.ui.settings.search.searchDependency(!ai.antigem.data.vscreen.VScreen.isSupported(),
            "settings.androidAutomation.screenshots", L.settings.androidAutomation.screenshots) { it.startsWith("vscreen.settingsCard.") }
        if (ai.antigem.data.vscreen.VScreen.isSupported()) ai.antigem.ui.vscreen.VScreenSettingsCard(cardBg, cardBorder, accessReady)

        // Next step
        SettingsCardRow {
            Column(Modifier.searchableSetting(SettingsSection.ANDROID_AUTOMATION, L.settings.androidAutomation.thenAddTheMcp, hint = L.settings.androidAutomation.inSettingsMcpServersAntigravityOr, keywords = "mcp server tools")
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(L.settings.androidAutomation.thenAddTheMcp, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Hint(L.settings.androidAutomation.inSettingsMcpServersAntigravityOr)
                var details by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { details = !details }, modifier = Modifier.searchableSetting(
                    SettingsSection.ANDROID_AUTOMATION, L.settings.setup.tools)) { Text(L.settings.setup.tools) }
                if (details) {
                    val names = remember(context) {
                        AndroidAutomation.tools(context).let { tools ->
                            (0 until tools.length()).joinToString(" · ") { tools.getJSONObject(it).getString("name").removePrefix("android_") }
                        }
                    }
                    Mono(names)
                }
            }
        }
        agentLinks()
    }
}
