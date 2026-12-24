package ai.antigem.ui.settings

import ai.antigem.ui.settings.connections.*
import androidx.lifecycle.viewModelScope
import ai.antigem.ui.components.SettingsClones
import ai.antigem.ui.components.CloneEditor
import ai.antigem.ui.components.CloneEditorDialog
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.SettingsSection.*
import androidx.compose.runtime.saveable.rememberSaveable
import ai.antigem.data.clipboard.SafeClipboard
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
import coil.compose.AsyncImage
import ai.antigem.data.daemon.ProjectItem
import ai.antigem.data.github.GitHubManager
import ai.antigem.data.github.GitHubManager.Login
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

/**
 * Settings → GitHub: installs the GitHub CLI, signs in with it, makes git use that login, and lists the account's
 * repositories (clone one to open it as a project). In server mode all of it is the server's gh and git.
 */
@Composable
internal fun GitHubScreen(section: SettingsSection, open: (SettingsSection) -> Unit, onOpenProject: (ProjectItem) -> Unit) {
    val context = LocalContext.current
    val state by GitHubManager.state.collectAsState()
    val ready = LocalSettingsReady.current
    var initialized by rememberSaveable { mutableStateOf(false) }
    if (ready) LaunchedEffect(Unit) {
        GitHubManager.init(context)
        if (!initialized && !state.refreshing && !state.installing && state.login is Login.Idle) GitHubManager.refresh()
        else if (!state.refreshing && !state.installing && state.login is Login.Idle) GitHubManager.refreshIfStale()
        initialized = true
    }
    val clones = androidx.lifecycle.viewmodel.compose.viewModel<SettingsClones>()
    val cloneId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    val bg = settingsCardColor()
    val border = BorderStroke(0.dp, bg)
    @Composable fun summary() {
        Column(verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
            GitHubStatusCard(state, bg)
            state.message?.let { msg ->
                ConnectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        IconButton(onClick = GitHubManager::clearMessage) { Icon(Icons.Default.Close, L.common.dismiss) }
                    }
                }
            }
        }
    }
    if (section == GITHUB_REPOS && state.signedIn) {
        if (ready) LaunchedEffect(state.reposLoaded, state.account?.login) {
            if (!state.reposLoaded && !state.reposLoading && state.reposError == null) GitHubManager.loadRepos()
        }
        Repositories(state, { summary() }) { clones.editors[cloneId] = CloneEditor(it) }
    } else ConnectionColumn {
        summary()
        if (state.ghInstalled != null && !state.refreshing) {
            if (!state.signedIn && section != GITHUB) ai.antigem.ui.settings.search.missingSearchItem(true)
            else if (section == GITHUB) {
                val row = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
                val installer = row == "settings.gitHub.installGithubCli" || row == "settings.gitHub.installGh"
                ai.antigem.ui.settings.search.missingSearchItem(state.signedIn || installer == state.ghInstalled)
            }
        }
        when {
            state.ghInstalled == null -> ConnectionCard {
                Hint(when {
                    GitHubManager.remote -> L.settings.gitHub.checkingTheServerForTheGithub
                    GitHubManager.chroot -> L.settings.gitHub.checkingUbuntuForTheGithub
                    else -> L.settings.gitHub.checkingTheTerminalForTheGithub
                })
            }
            state.ghInstalled == false || state.installing -> {
                InstallCard(state, bg, border)
                if (GitHubManager.remote) DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = open)
            }
            !state.signedIn -> SignInCard(state, bg, border)
            section == GITHUB_ACCOUNT -> AccountCard(state, bg)
            section == GITHUB_IDENTITY -> GitSetupCard(state, bg)
            else -> DirectoryLinks(GITHUB_ACCOUNT to Icons.Outlined.AccountCircle, GITHUB_IDENTITY to Icons.Outlined.Edit,
                GITHUB_REPOS to Icons.Outlined.Book, open = open)
        }
    }
    if (LocalSettingsPresented.current) clones.editors[cloneId]?.let { editor ->
        CloneEditorDialog(editor, clones.viewModelScope,
            onCloned = { project ->
                clones.editors.remove(cloneId)
                onOpenProject(project)
            },
            onDismiss = { clones.editors.remove(cloneId) }
        )
    }
}

@Composable
private fun GitHubStatusCard(state: GitHubManager.State, cardBg: Color) {
    val account = state.account
    val onSurfaceDim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Text(runtimeName(), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), fontWeight = FontWeight.Medium)
        Text(L.settings.connections.cli, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (account?.avatarUrl != null) {
                AsyncImage(
                    model = account.avatarUrl, contentDescription = L.settings.gitHub.loginSAvatar(account.login),
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                )
            } else {
                val (icon, tint) = when {
                    state.ghInstalled == false -> Icons.Outlined.Download to Amber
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
                    state.ghInstalled == false -> L.settings.gitHub.githubCliNotInstalled
                    state.ghInstalled == true -> L.settings.gitHub.notSignedIn
                    else -> L.settings.shell.github
                }
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                val subtitle = when {
                    account != null -> "@${account.login}"
                    state.signedIn -> state.accountError ?: L.settings.gitHub.loadingAccount
                    state.ghInstalled == false -> when {
                        GitHubManager.remote -> L.settings.gitHub.installGhOnTheServerTo
                        GitHubManager.chroot -> L.settings.gitHub.installGhInUbuntuTo
                        else -> L.settings.gitHub.installItBelowToGetStarted
                    }
                    state.ghInstalled == true -> L.settings.gitHub.signInBelow
                    else -> L.common.checking
                }
                Text(subtitle, fontSize = 12.sp, color = onSurfaceDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (GitHubManager.remote) Pill(L.common.server, MaterialTheme.colorScheme.primary)
                    account?.plan?.let { Pill(it.uppercase(), MaterialTheme.colorScheme.primary) }
                }
            }
            if (state.refreshing) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp)
            else IconButton(onClick = { GitHubManager.refresh() }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
    }
}

@Composable
private fun InstallCard(state: GitHubManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    SearchableSetting(SettingsSection.GITHUB, L.settings.gitHub.installGithubCli, keywords = "gh install package") {
        StepCard(1, L.settings.gitHub.installGithubCli, null, cardBg, cardBorder) {
            if (GitHubManager.manualInstall) {
                Hint(if (GitHubManager.chroot) L.settings.gitHub.theGithubCliGhIsntInstalledUbuntu else L.settings.gitHub.theGithubCliGhIsntInstalled)
                Mono(
                    if (GitHubManager.chroot) "sudo apt update && sudo apt install gh"
                    else "sudo apt install gh        # Debian / Ubuntu\nsudo dnf install gh        # Fedora\nbrew install gh            # macOS / Homebrew"
                )
                SettingsActions {
                    OutlinedButton(onClick = { openUrl(context, GitHubManager.INSTALL_DOCS_URL) }) { Text(L.settings.gitHub.installGuide) }
                    Button(onClick = { GitHubManager.refresh() }) { Text(L.common.refresh) }
                }
                return@StepCard
            }
            if (!state.installing) {
                Hint(L.settings.setup.ghPackage)
                Button(onClick = GitHubManager::installGh) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.gitHub.installGh, modifier = Modifier.searchableSetting(SettingsSection.GITHUB, L.settings.gitHub.installGh))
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
private fun SignInCard(state: GitHubManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    SearchableSetting(SettingsSection.GITHUB, L.settings.gitHub.signInToGithub, hint = L.settings.gitHub.signInWithYourBrowserGithub, keywords = "login token account") {
        StepCard(1, L.settings.gitHub.signInToGithub, null, cardBg, cardBorder) {
            state.ghVersion?.let { Hint(it) }
            state.authProblem?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            when (val login = state.login) {
                Login.Idle, is Login.Failed -> {
                    Hint(L.settings.gitHub.signInWithYourBrowserGithub)
                    if (login is Login.Failed) {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)) {
                            Text(login.message, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    Button(onClick = GitHubManager::startBrowserLogin) {
                        Icon(Icons.Outlined.Login, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.gitHub.signInWithBrowser, modifier = Modifier.searchableSetting(SettingsSection.GITHUB, L.settings.gitHub.signInWithBrowser))
                    }
                    TokenLogin()
                }
                Login.Starting -> Busy(L.settings.gitHub.askingGithubForASignIn) { GitHubManager.cancelLogin() }
                is Login.WaitingForBrowser -> {
                    Text(L.settings.gitHub.yourOneTimeCode, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)) {
                        Text(
                            login.code, fontFamily = FontFamily.Monospace, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 4.sp, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    Hint(L.settings.gitHub.n1TapTheButtonBelowThe)
                    Button(onClick = {
                        ai.antigem.data.security.SecretClipboard.copy(context, L.settings.gitHub.yourOneTimeCode, login.code)
                        openUrl(context, login.url)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.gitHub.copyCodeOpenGithub, modifier = Modifier.searchableSetting(SettingsSection.GITHUB, L.settings.gitHub.copyCodeOpenGithub))
                    }
                    Busy(L.settings.gitHub.waitingForYouToApproveIn) { GitHubManager.cancelLogin() }
                }
                Login.Finishing -> Busy(L.settings.gitHub.finishingSignInAndSettingUp, onCancel = null)
            }
        }
    }
}

@Composable
private fun TokenLogin() {
    val context = LocalContext.current
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var open by remember { mutableStateOf(target in setOf("settings.gitHub.token", "settings.gitHub.signInWithToken")) }
    var token by remember { mutableStateOf("") }
    TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) {
        Text(if (open) L.settings.gitHub.hideTokenSignIn else L.settings.gitHub.useAPersonalAccessTokenInstead, fontSize = 12.5.sp)
    }
    if (!open) return
    Hint(L.settings.gitHub.classicTokensNeedTheRepoAnd)
    TextButton(onClick = { openUrl(context, GitHubManager.TOKEN_URL) }, contentPadding = PaddingValues(0.dp)) {
        Text(L.settings.gitHub.createATokenOnGithub, fontSize = 12.5.sp)
    }
    OutlinedTextField(
        value = token, onValueChange = { token = it.trim() }, label = { Text(L.settings.gitHub.token) }, singleLine = true,
        placeholder = { Text("ghp_… / github_pat_…") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.searchableSetting(SettingsSection.GITHUB, L.settings.gitHub.token).fillMaxWidth()
    )
    Button(enabled = token.isNotEmpty(), onClick = { GitHubManager.loginWithToken(token); token = "" }) { Text(L.settings.gitHub.signInWithToken, modifier = Modifier.searchableSetting(SettingsSection.GITHUB, L.settings.gitHub.signInWithToken)) }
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
private fun AccountCard(state: GitHubManager.State, cardBg: Color) {
    val context = LocalContext.current
    val account = state.account
    var confirmLogout by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Column(Modifier.searchableSetting(SettingsSection.GITHUB_ACCOUNT, L.common.account, keywords = "sign out logout profile")
            .fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.common.account, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                Pill(L.common.signedIn, MaterialTheme.colorScheme.primary)
            }
            if (account == null) {
                Hint(state.accountError ?: L.settings.gitHub.loadingAccountDetails)
            } else {
                account.bio?.let { Text(it, fontSize = 12.5.sp) }
                DetailRow(L.settings.gitHub.username, account.login, mono = true)
                DetailRow(L.common.name, account.name)
                DetailRow(L.settings.gitHub.email, account.email ?: L.common.private)
                DetailRow(L.settings.gitHub.company, account.company)
                DetailRow(L.common.location, account.location)
                DetailRow(L.settings.gitHub.website, account.blog)
                DetailRow(L.settings.gitHub.repositories, listOfNotNull(L.settings.connections.publicCount(account.publicRepos), account.privateRepos?.let { L.settings.connections.privateCount(it) }).joinToString(" · "))
                DetailRow(L.settings.gitHub.followers, L.settings.gitHub.followersFollowersFollowingFollowing(account.followers, account.following))
                DetailRow(L.settings.gitHub.memberSince, account.createdAt?.take(10))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            DetailRow(L.settings.gitHub.tokenScopes, state.scopes, mono = true)
            DetailRow(L.settings.gitHub.tokenStoredIn, state.tokenSource?.let { if (it.contains('/')) it.substringAfterLast('/') else it }, mono = true)
            DetailRow(L.settings.gitHub.gitProtocol, state.gitProtocol, mono = true)
            DetailRow(L.settings.gitHub.githubCli, state.ghVersion?.removePrefix("gh version ")?.substringBefore(' '), mono = true)
            DetailRow(L.settings.gitHub.runsOn, runtimeName())
            SettingsActions {
                account?.let { OutlinedButton(onClick = { openUrl(context, it.htmlUrl) }) { Text(L.settings.gitHub.openProfile, Modifier.searchableSetting(SettingsSection.GITHUB_ACCOUNT, L.settings.gitHub.openProfile)) } }
                OutlinedButton(
                    enabled = state.busy == null,
                    onClick = { confirmLogout = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(L.common.signOut, Modifier.searchableSetting(SettingsSection.GITHUB_ACCOUNT, L.common.signOut)) }
            }
            state.busy?.let { Busy(it, onCancel = null) }
        }
    }
    if (confirmLogout && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(L.settings.connections.signOut(runtimeName())) },
            text = { Text(L.settings.gitHub.ghForgetsThisLoginSoGit(when {
                GitHubManager.remote -> L.settings.gitHub.onTheServer
                GitHubManager.chroot -> L.settings.gitHub.inUbuntu
                else -> L.settings.gitHub.inTheTerminal
            })) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; GitHubManager.logout() }) { Text(L.common.signOut, color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(L.common.cancel) } }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String?, mono: Boolean = false) {
    if (value.isNullOrBlank()) return
    // TalkBack: label and value as one item ("Username, octocat")
    Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), modifier = Modifier.width(110.dp))
        Text(value, fontSize = 12.5.sp, fontFamily = if (mono) FontFamily.Monospace else null, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GitSetupCard(state: GitHubManager.State, cardBg: Color) {
    val account = state.account
    var name by rememberSaveable(state.gitUserName, account?.login) { mutableStateOf(state.gitUserName ?: account?.name ?: account?.login.orEmpty()) }
    var email by rememberSaveable(state.gitUserEmail, account?.login) { mutableStateOf(state.gitUserEmail ?: account?.email ?: account?.noreplyEmail.orEmpty()) }
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cardBg), border = null) {
        Column(Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.settings.gitHub.git, hint = L.settings.gitHub.withoutThisGitAsksForA, keywords = "credential helper https login")
            .fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(L.settings.gitHub.git, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            ai.antigem.ui.settings.search.searchDependency(!state.gitInstalled, "settings.gitHub.git", L.settings.gitHub.git) { true }
            if (!state.gitInstalled) {
                Text(when {
                    GitHubManager.remote -> L.settings.connections.serverGit
                    GitHubManager.chroot -> L.settings.connections.chrootGit
                    else -> L.settings.connections.gitMissing
                }, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                return@Column
            }
            CheckRow(L.settings.connections.helper, state.gitCredentialHelper)
            if (state.gitCredentialHelper) {
                Hint(L.settings.connections.helperHint)
            } else {
                Hint(L.settings.gitHub.withoutThisGitAsksForA)
                Button(enabled = state.busy == null, onClick = { GitHubManager.setupGit() }) { Text(L.settings.gitHub.setUpGit, modifier = Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.settings.gitHub.setUpGit)) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Text(L.settings.gitHub.commitIdentity, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.searchableSetting(
                SettingsSection.GITHUB_IDENTITY, L.settings.gitHub.commitIdentity, keywords = "user name email author"
            ).semantics { heading() })
            Hint(L.settings.connections.identityHelp)
            Hint(if (state.gitUserName == null || state.gitUserEmail == null) L.settings.gitHub.notSetYetGitWontCommit
                else L.settings.gitHub.newCommitsAreSignedAsGitusername(state.gitUserName, state.gitUserEmail))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(L.settings.connections.gitName) }, singleLine = true, modifier = Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.settings.connections.gitName).fillMaxWidth())
            OutlinedTextField(
                value = email, onValueChange = { email = it.trim() }, label = { Text(L.settings.connections.gitEmail) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.settings.connections.gitEmail).fillMaxWidth()
            )
            if (account != null && account.email == null) Hint(L.settings.gitHub.yourGithubEmailIsPrivateNoreplyemail(account.noreplyEmail))
            account?.let { profile ->
                TextButton(onClick = { email = profile.noreplyEmail }, modifier = Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.settings.connections.privateEmail)) {
                    Text(L.settings.connections.privateEmail)
                }
            }
            val changed = name.trim() != state.gitUserName.orEmpty() || email.trim() != state.gitUserEmail.orEmpty()
            val valid = name.isNotBlank() && android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
            if (changed && !valid) Text(L.settings.connections.username, color = MaterialTheme.colorScheme.error)
            Button(enabled = changed && valid && state.busy == null, modifier = Modifier.searchableSetting(SettingsSection.GITHUB_IDENTITY, L.common.save),
                onClick = { GitHubManager.setGitIdentity(name, email) }) { Text(L.common.save) }
        }
    }
}

private const val REPO_PAGE = 30

@Composable
private fun Repositories(state: GitHubManager.State, summary: @Composable () -> Unit, onClone: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(REPO_PAGE) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val q = query.trim()
    val filtered = remember(state.repos, q) {
        if (q.isEmpty()) state.repos
        else state.repos.filter { it.fullName.contains(q, true) || it.description?.contains(q, true) == true || it.language?.contains(q, true) == true }
    }
    SettingsList(state = list) {
        item("summary") { summary(); Spacer(Modifier.height(SettingsGap)) }
        item("filter") { ConnectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.reposLoaded) L.settings.gitHub.repositoriesCount(state.repos.size) else L.settings.gitHub.repositories, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                if (state.reposLoading) CircularProgressIndicator(Modifier.padding(8.dp).size(18.dp).semantics { contentDescription = L.common.loading }, strokeWidth = 2.dp)
                else IconButton(onClick = GitHubManager::loadRepos) { Icon(Icons.Outlined.Refresh, L.settings.gitHub.reloadRepositories, Modifier.size(20.dp)) }
            }
            state.reposError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (state.repos.isNotEmpty()) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; shown = REPO_PAGE }, singleLine = true,
                    label = { Text(L.settings.gitHub.searchRepositories) }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    modifier = Modifier.searchableSetting(SettingsSection.GITHUB_REPOS, L.settings.gitHub.searchRepositories).fillMaxWidth()
                )
            } else if (state.reposLoaded && !state.reposLoading && state.reposError == null) {
                Hint(L.settings.gitHub.noRepositoriesYet)
            } else if (state.reposLoading) {
                Hint(L.settings.gitHub.loadingYourRepositories)
            }
            if (q.isNotEmpty() && filtered.isEmpty()) Hint(L.settings.gitHub.noRepositoryMatchesQ(q))
        }; Spacer(Modifier.height(SettingsGap)) }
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
private fun RepoRow(repo: GitHubManager.Repo, ownLogin: String?, onClone: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Box {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { menu = true }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (repo.isPrivate) Icons.Outlined.Lock else Icons.Outlined.Book, null, tint = dim, modifier = Modifier.size(15.dp))
                Text(
                    if (repo.owner.equals(ownLogin, true)) repo.name else repo.fullName,
                    fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (repo.isPrivate) Pill(L.common.private, Amber)
                if (repo.isFork) Pill(L.settings.gitHub.fork, MaterialTheme.colorScheme.primary)
                if (repo.isArchived) Pill(L.settings.gitHub.archived, dim)
            }
            repo.description?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            val meta = listOfNotNull(repo.language, if (repo.stars > 0) "★ ${repo.stars}" else null, repo.pushedAt?.take(10)?.let { L.settings.gitHub.updatedValue(it) })
            if (meta.isNotEmpty()) Text(meta.joinToString("  ·  "), fontSize = 11.sp, color = dim)
        }
        if (menu && LocalSettingsPresented.current) SettingsSheet(onDismiss = { menu = false }) {
            Text(repo.fullName, Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
            repo.description?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
            DropdownMenuItem(text = { Text(L.settings.gitHub.cloneAndOpen) }, leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) },
                onClick = { menu = false; onClone() })
            DropdownMenuItem(text = { Text(L.settings.gitHub.openOnGithub) }, leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) },
                onClick = { menu = false; openUrl(context, repo.htmlUrl) })
            DropdownMenuItem(text = { Text(L.settings.gitHub.copyCloneUrl) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                onClick = { menu = false; SafeClipboard.copy(context, L.settings.gitHub.copyCloneUrl, repo.cloneUrl) })
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { android.widget.Toast.makeText(context, L.settings.connections.urlError, android.widget.Toast.LENGTH_LONG).show() }
}
