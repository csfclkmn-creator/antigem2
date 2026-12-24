package ai.antigem.ui.settings

import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.daemon.ProjectItem
import ai.antigem.data.gitlab.GitLabManager
import ai.antigem.data.gitlab.GitLabManager.Login
import ai.antigem.i18n.L
import ai.antigem.ui.components.CloneEditor
import ai.antigem.ui.components.CloneEditorDialog
import ai.antigem.ui.components.SettingsClones
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage

/**
 * Settings → GitLab: installs the GitLab CLI (`glab-cli` in Termux; manual install in Ubuntu chroot and server mode),
 * signs in with the browser (OAuth device code) or a personal access token, makes git use that login, and lists the
 * account's repositories (clone one to open it as a project). Supports `gitlab.com` and self-hosted GitLab instances.
 */
@Composable
internal fun GitLabScreen(section: SettingsSection, open: (SettingsSection) -> Unit, onOpenProject: (ProjectItem) -> Unit) {
    val context = LocalContext.current
    val state by GitLabManager.state.collectAsState()
    val ready = LocalSettingsReady.current
    var initialized by rememberSaveable { mutableStateOf(false) }
    if (ready) LaunchedEffect(Unit) {
        GitLabManager.init(context)
        if (!initialized && !state.refreshing && !state.installing && state.login is Login.Idle) GitLabManager.refresh()
        else if (!state.refreshing && !state.installing && state.login is Login.Idle) GitLabManager.refreshIfStale()
        initialized = true
    }
    val clones = androidx.lifecycle.viewmodel.compose.viewModel<SettingsClones>()
    val cloneId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    val bg = settingsCardColor()
    val border = BorderStroke(0.dp, bg)
    @Composable fun summary() {
        Column(verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
            GitLabStatusCard(state, bg)
            state.message?.let { msg ->
                ConnectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            msg,
                            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = GitLabManager::clearMessage) { Icon(Icons.Default.Close, L.common.dismiss) }
                    }
                }
            }
        }
    }
    if (section == GITLAB_REPOS && state.signedIn) {
        if (ready) LaunchedEffect(state.reposLoaded, state.account?.login, state.host) {
            if (!state.reposLoaded && !state.reposLoading && state.reposError == null) GitLabManager.loadRepos()
        }
        Repositories(state, { summary() }) { clones.editors[cloneId] = CloneEditor(it) }
    } else ConnectionColumn {
        summary()
        if (state.glabInstalled != null && !state.refreshing) {
            if (!state.signedIn && section != GITLAB) ai.antigem.ui.settings.search.missingSearchItem(true)
            else if (section == GITLAB) {
                val row = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
                val installer = row == "settings.gitLab.installGitlabCli" || row == "settings.gitLab.installGlab"
                ai.antigem.ui.settings.search.missingSearchItem(state.signedIn || installer == state.glabInstalled)
            }
        }
        when {
            state.glabInstalled == null -> ConnectionCard {
                Hint(when {
                    GitLabManager.remote -> L.settings.gitLab.checkingTheServerForTheGitlab
                    GitLabManager.chroot -> L.settings.gitLab.checkingUbuntuForTheGitlab
                    else -> L.settings.gitLab.checkingTheTerminalForTheGitlab
                })
            }
            state.glabInstalled == false || state.installing -> {
                InstallCard(state, bg, border)
                if (GitLabManager.remote) DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = open)
            }
            !state.signedIn -> SignInCard(state, bg, border)
            section == GITLAB_ACCOUNT -> AccountCard(state, bg)
            section == GITLAB_IDENTITY -> GitSetupCard(state, bg)
            else -> DirectoryLinks(
                GITLAB_ACCOUNT to Icons.Outlined.AccountCircle,
                GITLAB_IDENTITY to Icons.Outlined.Edit,
                GITLAB_REPOS to Icons.Outlined.Book,
                open = open
            )
        }
    }
    if (LocalSettingsPresented.current) clones.editors[cloneId]?.let { editor ->
        CloneEditorDialog(
            editor, clones.viewModelScope,
            onCloned = { project ->
                clones.editors.remove(cloneId)
                onOpenProject(project)
            },
            onDismiss = { clones.editors.remove(cloneId) }
        )
    }
}

@Composable
private fun GitLabStatusCard(state: GitLabManager.State, cardBg: Color) {
    val account = state.account
    val onSurfaceDim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Text(runtimeName(), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), fontWeight = FontWeight.Medium)
        Text(L.settings.connections.gitlabCli, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (account?.avatarUrl != null) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = L.settings.gitLab.loginSAvatar(account.login),
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                )
            } else {
                val (icon, tint) = when {
                    state.glabInstalled == false -> Icons.Outlined.Download to Amber
                    state.signedIn -> Icons.Outlined.AccountCircle to MaterialTheme.colorScheme.primary
                    else -> Icons.Outlined.AccountTree to onSurfaceDim
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val title = when {
                    account != null -> account.name ?: account.login
                    state.signedIn -> L.common.signedIn
                    state.glabInstalled == false -> L.settings.gitLab.gitlabCliNotInstalled
                    state.glabInstalled == true -> L.settings.gitLab.notSignedIn
                    else -> L.settings.shell.gitlab
                }
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                val subtitle = when {
                    account != null -> "@${account.login}"
                    state.signedIn -> state.accountError ?: L.settings.gitLab.loadingAccount
                    state.glabInstalled == false -> when {
                        GitLabManager.remote -> L.settings.gitLab.installGlabOnTheServerTo
                        GitLabManager.chroot -> L.settings.gitLab.installGlabInUbuntuTo
                        else -> L.settings.gitLab.installItBelowToGetStarted
                    }
                    state.glabInstalled == true -> L.settings.gitLab.signInBelow
                    else -> L.common.checking
                }
                Text(subtitle, fontSize = 12.sp, color = onSurfaceDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (GitLabManager.remote) Pill(L.common.server, MaterialTheme.colorScheme.primary)
                    if (state.host != GitLabManager.DEFAULT_HOST) Pill(state.host, MaterialTheme.colorScheme.primary)
                }
            }
            if (state.refreshing) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp)
            else IconButton(onClick = { GitLabManager.refresh() }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
    }
}

@Composable
private fun InstallCard(state: GitLabManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    SearchableSetting(SettingsSection.GITLAB, L.settings.gitLab.installGitlabCli, keywords = "glab install package") {
        StepCard(1, L.settings.gitLab.installGitlabCli, null, cardBg, cardBorder) {
            if (GitLabManager.manualInstall) {
                Hint(if (GitLabManager.chroot) L.settings.gitLab.theGitlabCliGlabIsntInstalledUbuntu else L.settings.gitLab.theGitlabCliGlabIsntInstalled)
                Mono(
                    if (GitLabManager.chroot) "sudo apt update && sudo apt install glab"
                    else "sudo apt install glab      # Debian / Ubuntu\nsudo dnf install glab      # Fedora\nbrew install glab          # macOS / Homebrew"
                )
                SettingsActions {
                    OutlinedButton(onClick = { openUrl(context, GitLabManager.INSTALL_DOCS_URL) }) { Text(L.settings.gitLab.installGuide) }
                    Button(onClick = { GitLabManager.refresh() }) { Text(L.common.refresh) }
                }
                return@StepCard
            }
            if (!state.installing) {
                Hint(L.settings.setup.glabPackage)
                Button(onClick = GitLabManager::installGlab) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L.settings.gitLab.installGlab, modifier = Modifier.searchableSetting(SettingsSection.GITLAB, L.settings.gitLab.installGlab))
                }
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
                Hint(state.installLog.lastOrNull { !it.startsWith("$") } ?: L.common.starting)
            }
            if (state.installLog.isNotEmpty()) InstallationLog(state.installLog, 0L, state.installing)
            state.installError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
}

@Composable
private fun SignInCard(state: GitLabManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    var hostInput by rememberSaveable(state.host) { mutableStateOf(state.host) }
    val normalizedHost = remember(hostInput) {
        if (hostInput.isBlank()) GitLabManager.DEFAULT_HOST else GitLabManager.normalizeHost(hostInput)
    }
    val hostValid = normalizedHost != null
    val hostDirty = normalizedHost != null && !normalizedHost.equals(state.host, true)
    val effectiveHost = normalizedHost ?: state.host

    SearchableSetting(SettingsSection.GITLAB, L.settings.gitLab.signInToGitlab, hint = L.settings.gitLab.signInWithYourBrowserGitlab, keywords = "login token account self hosted") {
        StepCard(1, L.settings.gitLab.signInToGitlab, null, cardBg, cardBorder) {
            state.glabVersion?.let { Hint(it) }
            state.authProblem?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            when (val login = state.login) {
                Login.Idle, is Login.Failed -> {
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        label = { Text(L.settings.gitLab.gitlabHost) },
                        placeholder = { Text(GitLabManager.DEFAULT_HOST) },
                        singleLine = true,
                        isError = !hostValid,
                        supportingText = {
                            Text(if (!hostValid) L.gitlab.manager.invalidHost else L.settings.gitLab.gitlabHostHint)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.searchableSetting(
                            SettingsSection.GITLAB, L.settings.gitLab.gitlabHost,
                            hint = L.settings.gitLab.gitlabHostHint,
                            keywords = "self hosted server domain instance"
                        ).fillMaxWidth()
                    )
                    if (hostDirty || state.host != GitLabManager.DEFAULT_HOST) {
                        SettingsActions {
                            if (hostDirty) {
                                OutlinedButton(onClick = { GitLabManager.setHost(hostInput) }) {
                                    Text(L.settings.gitLab.applyHost)
                                }
                            }
                            if (state.host != GitLabManager.DEFAULT_HOST || hostInput.trim() != GitLabManager.DEFAULT_HOST) {
                                TextButton(onClick = {
                                    hostInput = GitLabManager.DEFAULT_HOST
                                    if (state.host != GitLabManager.DEFAULT_HOST) GitLabManager.setHost(GitLabManager.DEFAULT_HOST)
                                }) {
                                    Text(L.settings.gitLab.useGitlabCom)
                                }
                            }
                        }
                    }
                    Hint(L.settings.gitLab.signInWithYourBrowserGitlab)
                    if (login is Login.Failed) {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)) {
                            Text(login.message, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    Button(enabled = hostValid, onClick = { GitLabManager.startBrowserLogin(effectiveHost) }) {
                        Icon(Icons.Outlined.Login, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.settings.gitLab.signInWithBrowser, modifier = Modifier.searchableSetting(SettingsSection.GITLAB, L.settings.gitLab.signInWithBrowser))
                    }
                    TokenLogin(effectiveHost, hostValid)
                }
                Login.Starting -> Busy(L.settings.gitLab.askingGitlabForASignIn) { GitLabManager.cancelLogin() }
                is Login.WaitingForBrowser -> {
                    Text(L.settings.gitLab.yourOneTimeCode, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)) {
                        Text(
                            login.code, fontFamily = FontFamily.Monospace, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 4.sp, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    Hint(L.settings.gitLab.n1TapTheButtonBelowThe)
                    Button(onClick = {
                        ai.antigem.data.security.SecretClipboard.copy(context, L.settings.gitLab.yourOneTimeCode, login.code)
                        openUrl(context, login.url)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.settings.gitLab.copyCodeOpenGitlab, modifier = Modifier.searchableSetting(SettingsSection.GITLAB, L.settings.gitLab.copyCodeOpenGitlab))
                    }
                    Busy(L.settings.gitLab.waitingForYouToApproveIn) { GitLabManager.cancelLogin() }
                }
                Login.Finishing -> Busy(L.settings.gitLab.finishingSignInAndSettingUp, onCancel = null)
            }
        }
    }
}

@Composable
private fun TokenLogin(host: String, hostValid: Boolean) {
    val context = LocalContext.current
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var open by remember { mutableStateOf(target in setOf("settings.gitLab.token", "settings.gitLab.signInWithToken")) }
    var token by remember { mutableStateOf("") }
    TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) {
        Text(if (open) L.settings.gitLab.hideTokenSignIn else L.settings.gitLab.useAPersonalAccessTokenInstead, fontSize = 12.5.sp)
    }
    if (!open) return
    Hint(L.settings.gitLab.tokensNeedApiAndWriteRepository)
    TextButton(enabled = hostValid, onClick = { openUrl(context, GitLabManager.tokenUrl(host)) }, contentPadding = PaddingValues(0.dp)) {
        Text(L.settings.gitLab.createATokenOnGitlab, fontSize = 12.5.sp)
    }
    OutlinedTextField(
        value = token, onValueChange = { token = it.trim() }, label = { Text(L.settings.gitLab.token) }, singleLine = true,
        placeholder = { Text("glpat-…") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.searchableSetting(SettingsSection.GITLAB, L.settings.gitLab.token).fillMaxWidth()
    )
    Button(enabled = hostValid && token.isNotEmpty(), onClick = { GitLabManager.loginWithToken(token, host); token = "" }) {
        Text(L.settings.gitLab.signInWithToken, modifier = Modifier.searchableSetting(SettingsSection.GITLAB, L.settings.gitLab.signInWithToken))
    }
}

@Composable
private fun Busy(text: String, onCancel: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp).clearAndSetSemantics { }, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        if (onCancel != null) TextButton(onClick = onCancel) { Text(L.common.cancel) }
    }
}

@Composable
private fun AccountCard(state: GitLabManager.State, cardBg: Color) {
    val context = LocalContext.current
    val account = state.account
    var confirmLogout by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Column(
            Modifier.searchableSetting(SettingsSection.GITLAB_ACCOUNT, L.common.account, keywords = "sign out logout profile gitlab")
                .fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.common.account, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                Pill(L.common.signedIn, MaterialTheme.colorScheme.primary)
            }
            if (account == null) {
                Hint(state.accountError ?: L.settings.gitLab.loadingAccountDetails)
            } else {
                account.bio?.let { Text(it, fontSize = 12.5.sp) }
                DetailRow(L.settings.gitHub.username, account.login, mono = true)
                DetailRow(L.common.name, account.name)
                DetailRow(L.settings.gitHub.email, account.email ?: L.common.private)
                DetailRow(L.settings.gitLab.organization, account.organization)
                DetailRow(L.common.location, account.location)
                DetailRow(L.settings.gitHub.website, account.websiteUrl)
                if (account.followers > 0 || account.following > 0) {
                    DetailRow(L.settings.gitHub.followers, L.settings.gitHub.followersFollowersFollowingFollowing(account.followers, account.following))
                }
                DetailRow(L.settings.gitHub.memberSince, account.createdAt?.take(10))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            DetailRow(L.settings.gitLab.host, state.host, mono = true)
            DetailRow(L.settings.gitHub.tokenStoredIn, state.tokenSource?.let { if (it.contains('/')) it.substringAfterLast('/') else it }, mono = true)
            DetailRow(L.settings.gitHub.gitProtocol, state.gitProtocol, mono = true)
            DetailRow(L.settings.gitLab.gitlabCli, state.glabVersion?.removePrefix("glab ")?.removePrefix("version ")?.substringBefore(' '), mono = true)
            DetailRow(L.settings.gitHub.runsOn, runtimeName())
            SettingsActions {
                account?.let {
                    OutlinedButton(onClick = { openUrl(context, it.htmlUrl) }) {
                        Text(L.settings.gitHub.openProfile, Modifier.searchableSetting(SettingsSection.GITLAB_ACCOUNT, L.settings.gitHub.openProfile))
                    }
                }
                OutlinedButton(
                    enabled = state.busy == null,
                    onClick = { confirmLogout = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(L.common.signOut, Modifier.searchableSetting(SettingsSection.GITLAB_ACCOUNT, L.common.signOut)) }
            }
            state.busy?.let { Busy(it, onCancel = null) }
        }
    }
    if (confirmLogout && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(L.settings.connections.gitlabSignOut(runtimeName())) },
            text = {
                Text(L.settings.gitLab.glabForgetsThisLoginSoGit(when {
                    GitLabManager.remote -> L.settings.gitHub.onTheServer
                    GitLabManager.chroot -> L.settings.gitHub.inUbuntu
                    else -> L.settings.gitHub.inTheTerminal
                }))
            },
            confirmButton = {
                TextButton(onClick = { confirmLogout = false; GitLabManager.logout() }) {
                    Text(L.common.signOut, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(L.common.cancel) } }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String?, mono: Boolean = false) {
    if (value.isNullOrBlank()) return
    Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), modifier = Modifier.width(110.dp))
        Text(value, fontSize = 12.5.sp, fontFamily = if (mono) FontFamily.Monospace else null, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GitSetupCard(state: GitLabManager.State, cardBg: Color) {
    val account = state.account
    var name by rememberSaveable(state.gitUserName, account?.login) { mutableStateOf(state.gitUserName ?: account?.name ?: account?.login.orEmpty()) }
    var email by rememberSaveable(state.gitUserEmail, account?.login) {
        mutableStateOf(state.gitUserEmail ?: account?.commitEmail ?: account?.email ?: account?.noreplyEmail.orEmpty())
    }
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Column(
            Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.settings.gitHub.git, hint = L.settings.gitHub.withoutThisGitAsksForA, keywords = "credential helper https login gitlab")
                .fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(L.settings.gitHub.git, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            ai.antigem.ui.settings.search.searchDependency(!state.gitInstalled, "settings.gitHub.git", L.settings.gitHub.git) { true }
            if (!state.gitInstalled) {
                Text(when {
                    GitLabManager.remote -> L.settings.connections.serverGit
                    GitLabManager.chroot -> L.settings.connections.chrootGit
                    else -> L.settings.connections.gitMissing
                }, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                return@Column
            }
            CheckRow(L.settings.connections.gitlabHelper, state.gitCredentialHelper)
            if (state.gitCredentialHelper) {
                Hint(L.settings.connections.helperHint)
            } else {
                Hint(L.settings.gitHub.withoutThisGitAsksForA)
                Button(enabled = state.busy == null, onClick = { GitLabManager.setupGit() }) {
                    Text(L.settings.gitHub.setUpGit, modifier = Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.settings.gitHub.setUpGit))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Text(
                L.settings.gitHub.commitIdentity, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.searchableSetting(
                    SettingsSection.GITLAB_IDENTITY, L.settings.gitHub.commitIdentity, keywords = "user name email author"
                ).semantics { heading() }
            )
            Hint(L.settings.connections.gitlabIdentityHelp)
            Hint(
                if (state.gitUserName == null || state.gitUserEmail == null) L.settings.gitHub.notSetYetGitWontCommit
                else L.settings.gitHub.newCommitsAreSignedAsGitusername(state.gitUserName, state.gitUserEmail)
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text(L.settings.connections.gitName) }, singleLine = true,
                modifier = Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.settings.connections.gitName).fillMaxWidth()
            )
            OutlinedTextField(
                value = email, onValueChange = { email = it.trim() }, label = { Text(L.settings.connections.gitEmail) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.settings.connections.gitEmail).fillMaxWidth()
            )
            account?.let { profile ->
                Hint(L.settings.gitLab.yourGitlabEmailIsPrivateNoreplyemail(profile.noreplyEmail))
                TextButton(
                    onClick = { email = profile.noreplyEmail },
                    modifier = Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.settings.connections.privateEmail)
                ) {
                    Text(L.settings.connections.privateEmail)
                }
            }
            val changed = name.trim() != state.gitUserName.orEmpty() || email.trim() != state.gitUserEmail.orEmpty()
            val valid = name.isNotBlank() && android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
            if (changed && !valid) Text(L.settings.connections.username, color = MaterialTheme.colorScheme.error)
            Button(
                enabled = changed && valid && state.busy == null,
                modifier = Modifier.searchableSetting(SettingsSection.GITLAB_IDENTITY, L.common.save),
                onClick = { GitLabManager.setGitIdentity(name, email) }
            ) { Text(L.common.save) }
        }
    }
}

private const val REPO_PAGE = 30

@Composable
private fun Repositories(state: GitLabManager.State, summary: @Composable () -> Unit, onClone: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(REPO_PAGE) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val q = query.trim()
    val filtered = remember(state.repos, q) {
        if (q.isEmpty()) state.repos
        else state.repos.filter { it.fullName.contains(q, true) || it.description?.contains(q, true) == true }
    }
    SettingsList(state = list) {
        item("summary") { summary(); Spacer(Modifier.height(SettingsGap)) }
        item("filter") {
            ConnectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (state.reposLoaded) L.settings.gitHub.repositoriesCount(state.repos.size) else L.settings.gitHub.repositories,
                        fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    if (state.reposLoading) CircularProgressIndicator(Modifier.padding(8.dp).size(18.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp)
                    else IconButton(onClick = GitLabManager::loadRepos) { Icon(Icons.Outlined.Refresh, L.settings.gitHub.reloadRepositories, Modifier.size(20.dp)) }
                }
                state.reposError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                if (state.repos.isNotEmpty()) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it; shown = REPO_PAGE }, singleLine = true,
                        label = { Text(L.settings.gitHub.searchRepositories) }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        modifier = Modifier.searchableSetting(SettingsSection.GITLAB_REPOS, L.settings.gitHub.searchRepositories).fillMaxWidth()
                    )
                } else if (state.reposLoaded && !state.reposLoading && state.reposError == null) {
                    Hint(L.settings.gitHub.noRepositoriesYet)
                } else if (state.reposLoading) {
                    Hint(L.settings.gitHub.loadingYourRepositories)
                }
                if (q.isNotEmpty() && filtered.isEmpty()) Hint(L.settings.gitHub.noRepositoryMatchesQ(q))
            }
            Spacer(Modifier.height(SettingsGap))
        }
        val count = minOf(shown, filtered.size)
        items(count, key = { filtered[it].fullName }) { i ->
            val repo = filtered[i]
            SettingsCardRow(i, count) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    RepoRow(repo, state.account?.login) { onClone(repo.cloneUrl) }
                }
            }
        }
        if (filtered.size > shown) item("more") {
            Spacer(Modifier.height(SettingsGap))
            ConnectionCard { TextButton(onClick = { shown += REPO_PAGE }) { Text(L.settings.gitHub.showMoreValueLeft(filtered.size - shown)) } }
        }
    }
}

@Composable
private fun RepoRow(repo: GitLabManager.Repo, ownLogin: String?, onClone: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Box {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { menu = true }.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (repo.isPrivate) Icons.Outlined.Lock else Icons.Outlined.Book, null, tint = dim, modifier = Modifier.size(15.dp))
                Text(
                    if (repo.owner.equals(ownLogin, true)) repo.name else repo.fullName,
                    fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (repo.isPrivate) Pill(L.common.private, Amber)
                if (repo.isInternal) Pill(L.settings.gitLab.internalRepo, MaterialTheme.colorScheme.primary)
                if (repo.isFork) Pill(L.settings.gitHub.fork, MaterialTheme.colorScheme.primary)
                if (repo.isArchived) Pill(L.settings.gitHub.archived, dim)
            }
            repo.description?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            val meta = listOfNotNull(if (repo.stars > 0) "★ ${repo.stars}" else null, repo.pushedAt?.take(10)?.let { L.settings.gitHub.updatedValue(it) })
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), fontSize = 11.sp, color = dim)
        }
        if (menu && LocalSettingsPresented.current) SettingsSheet(onDismiss = { menu = false }) {
            Text(repo.fullName, Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
            repo.description?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
            DropdownMenuItem(
                text = { Text(L.settings.gitHub.cloneAndOpen) },
                leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) },
                onClick = { menu = false; onClone() }
            )
            DropdownMenuItem(
                text = { Text(L.settings.gitLab.openOnGitlab) },
                leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) },
                onClick = { menu = false; openUrl(context, repo.htmlUrl) }
            )
            DropdownMenuItem(
                text = { Text(L.settings.gitHub.copyCloneUrl) },
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                onClick = { menu = false; SafeClipboard.copy(context, L.settings.gitHub.copyCloneUrl, repo.cloneUrl) }
            )
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        android.widget.Toast.makeText(context, L.settings.connections.urlError, android.widget.Toast.LENGTH_LONG).show()
    }
}
