package ai.antigem.ui.onboarding

import ai.antigem.data.local.LocalEnvironmentManager as Environment
import ai.antigem.data.local.LocalInstallerState
import ai.antigem.data.local.PackageStep
import ai.antigem.data.local.LocalPtySession
import ai.antigem.theme.AppColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import ai.antigem.data.local.TermuxPackages
import ai.antigem.data.local.TermuxTool
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SetupPtyDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TermuxTool.label get() = when (this) {
    TermuxTool.GIT -> "Git"
    TermuxTool.PYTHON -> "Python + pip"
    TermuxTool.NODE -> "Node.js LTS + npm"
    TermuxTool.ZSH -> "Zsh"
    TermuxTool.CLANG -> "Clang + Make"
    TermuxTool.SEARCH -> "ripgrep"
    TermuxTool.API -> "Termux:API"
    TermuxTool.SSH -> "OpenSSH"
    TermuxTool.ARCHIVES -> "zip + unzip"
    TermuxTool.GO -> "Go"
    TermuxTool.RUST -> "Rust"
    TermuxTool.JAVA -> "OpenJDK 21"
}

/** Shared by first setup and the installer opened from a tool or Settings. */
@Composable
internal fun PackageSetupPage(
    plan: LocalInstallerState.Packages,
    prefs: AuthPreferences,
    showTerminal: () -> Unit,
    onRunInBackground: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val session by TermuxPackages.terminal.collectAsState()
    val step = plan.step
    val texts = L.onboarding.packages
    val colors = MaterialTheme.colorScheme
    fun start() = Environment.launchPackages(context, prefs, plan)
    if (step == null) {
        SetupPage(
            icon = Icons.Outlined.Terminal,
            title = texts.choose,
            subtitle = texts.explain,
            bottom = {
                SetupPrimaryButton(texts.start, { start() })
            }
        ) {
            Text(plan.tag, color = colors.onSurfaceVariant, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            PackageChoices(plan)
            SetupSectionTitle(texts.commands)
            SetupCard {
                val commands = buildString {
                    if (plan.retry) appendLine("dpkg --configure -a")
                    append("pkg upgrade -y")
                    append("\npkg install -y " + plan.selected.joinToString(" ") { it.packages })
                }
                Text(commands, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        return
    }

    if (plan.error != null) {
        val back = { Environment.changePackages(plan, plan.selected) }
        BackHandler(onBack = back)
        SetupBody(
            centerContent = true,
            bottom = {
                SetupPrimaryButton(L.common.retry, { start() }, icon = Icons.Default.Refresh)
                SetupTextButton(L.common.back, back)
            }
        ) {
            Text(
                plan.error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                color = colors.onSurface
            )
        }
        return
    }

    SetupPage(
        icon = Icons.Outlined.Terminal,
        title = L.settings.fullScreenLocalToolsInstaller.installing,
        subtitle = texts.terminalHelp,
        bottom = {
            SetupPrimaryButton(L.settings.rea.showTerminal, showTerminal,
                enabled = session != null, icon = Icons.Outlined.Terminal)
            if (onRunInBackground != null) {
                SetupTextButton(L.settings.localToolsInstall.runInBackground, onRunInBackground)
            }
        }
    ) {
        val steps = PackageStep.entries
        session?.let {
            TerminalPreview(it, showTerminal)
            Spacer(Modifier.height(12.dp))
        }
        SetupCard(Modifier.staggerIn(2)) {
            steps.forEachIndexed { i, item ->
                StepRow(i, item.title, item < step, item == step, i == steps.lastIndex) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (item == PackageStep.INSTALL) Text(
                        plan.selected.joinToString(" · ") { it.label },
                        Modifier.padding(top = 8.dp), fontSize = 12.sp, color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Read a bounded tail from the existing emulator. Only the expanded terminal attaches a native view. */
@Composable
private fun TerminalPreview(session: LocalPtySession, expand: () -> Unit) {
    var tail by remember(session) { mutableStateOf("") }
    LaunchedEffect(session) {
        val changes = Channel<Unit>(Channel.CONFLATED)
        val changed: () -> Unit = { changes.trySend(Unit) }
        session.addTextChangedListener(changed)
        try {
            changed()
            for (change in changes) {
                val em = session.terminalSession.emulator
                if (em != null) {
                    val row = em.cursorRow
                    tail = em.screen.getSelectedText(0, (row - 5).coerceAtLeast(0), em.mColumns, row)
                        .trimEnd().lines().takeLast(4).joinToString("\n") { it.takeLast(100) }
                }
                delay(200)
            }
        } finally {
            session.removeTextChangedListener(changed)
            changes.close()
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(SetupShape).background(AppColors.terminalBg)
            .clickable(role = Role.Button, onClickLabel = L.settings.rea.showTerminal, onClick = expand)
            .padding(16.dp)
    ) {
        val ink = AppColors.onTerminal(AppColors.editorText)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Terminal, null, Modifier.size(18.dp), tint = ink)
            Text(L.onboarding.packages.terminal, Modifier.weight(1f), fontSize = 13.sp, color = ink)
            Text(L.common.expand, fontSize = 12.sp, color = ink)
        }
        Spacer(Modifier.height(8.dp))
        Text(tail, Modifier.clearAndSetSemantics { }, minLines = 4, maxLines = 4, softWrap = false,
            overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace,
            fontSize = 12.sp, lineHeight = 17.sp, color = ink)
    }
}

@Composable
private fun PackageChoices(plan: LocalInstallerState.Packages) {
    val texts = L.onboarding.packages
    val colors = MaterialTheme.colorScheme
    var pending by rememberSaveable(plan.selected) { mutableStateOf<ArrayList<TermuxTool>?>(null) }

    // The preset and individual checkboxes must give the same warning before dropping a runtime.
    fun select(tools: Set<TermuxTool>) {
        val removed = plan.selected - tools
        if (TermuxTool.PYTHON in removed || TermuxTool.NODE in removed) {
            pending = ArrayList(tools)
        } else {
            Environment.changePackages(plan, tools)
        }
    }

    for (core in listOf(true, false)) {
        SetupSectionTitle(if (core) texts.core else texts.optional)
        SetupCard {
            for (tool in TermuxTool.entries.filter { it.core == core }) {
                val selected = tool in plan.selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(selected, enabled = !core, role = Role.Checkbox) { enabled ->
                            select(if (enabled) plan.selected + tool else plan.selected - tool)
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tool.label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    if (core) Icon(Icons.Outlined.Lock, texts.required, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    Checkbox(checked = selected, onCheckedChange = null, enabled = !core, modifier = Modifier.padding(start = 14.dp))
                }
            }
            if (core) {
                Text(texts.zsh, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
            } else {
                TextButton(onClick = { select(TermuxTool.required) }) { Text(texts.coreOnly) }
                TextButton(onClick = { select(TermuxTool.recommended) }) { Text(texts.reset) }
            }
        }
    }

    val proposed = pending ?: return
    val removed = plan.selected - proposed.toSet()
    val skipPython = TermuxTool.PYTHON in removed
    val skipNode = TermuxTool.NODE in removed
    AlertDialog(
        onDismissRequest = { pending = null },
        icon = { Icon(Icons.Outlined.WarningAmber, null, tint = colors.error) },
        title = { Text(when {
            skipPython && skipNode -> texts.skipBoth
            skipPython -> texts.skipPython
            else -> texts.skipNode
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (skipPython) Text(texts.pythonRisk)
                if (skipNode) Text(texts.nodeRisk)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Environment.changePackages(plan, proposed.toSet())
                pending = null
            }, colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text(texts.skipAnyway) }
        },
        dismissButton = { TextButton(onClick = { pending = null }) { Text(L.common.cancel) } }
    )
}

@Composable
internal fun PackageTerminal(state: LocalInstallerState, prefs: AuthPreferences, dismiss: () -> Unit) {
    val context = LocalContext.current
    val session by TermuxPackages.terminal.collectAsState()
    val pty = session ?: return
    val plan = state as? LocalInstallerState.Packages
    SetupPtyDialog(
        session = pty, title = L.settings.setup.phoneTerminal,
        status = plan?.error ?: plan?.step?.title ?: L.common.done,
        error = plan?.error != null, onDismiss = dismiss
    ) {
        if (plan != null && plan.error != null) {
            IconButton(onClick = { Environment.launchPackages(context, prefs, plan) }) {
                Icon(Icons.Default.Refresh, L.common.retry)
            }
        }
    }
}
