package ai.antigem.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.daemon.ProjectItem
import ai.antigem.data.local.LocalEnvironmentManager
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import ai.antigem.i18n.L

private const val CLONED_PATH_MARKER = "ANTIGEM_CLONED_PATH="

/** The folder name git gives a clone of [url]: "https://github.com/a/my-repo.git" → "my-repo". */
private fun repoNameOf(url: String): String =
    url.trim().trimEnd('/').substringAfterLast('/').removeSuffix(".git")

/**
 * Clones a public git repository into the home folder with the bundled `git_clone` script, showing its output
 * like the backup and restore dialogs. On success [onCloned] gets the new project, shortly after the log shows it.
 */
internal class CloneEditor(initialUrl: String) {
    var repoUrl by mutableStateOf(initialUrl)
    var projectName by mutableStateOf("")
    var started by mutableStateOf(false)
    val logs = mutableStateListOf<String>()
    var isRunning by mutableStateOf(false)
    var exitCode by mutableStateOf<Int?>(null)
    var durationMs by mutableStateOf(0L)
    var executionJob by mutableStateOf<kotlinx.coroutines.Job?>(null)
    var result by mutableStateOf<ProjectItem?>(null)
}

internal class SettingsClones : androidx.lifecycle.ViewModel() {
    val editors = mutableStateMapOf<String, CloneEditor>()
}

@Composable
fun GitCloneDialog(
    onCloned: (ProjectItem) -> Unit,
    onDismiss: () -> Unit,
    initialUrl: String = ""
) {
    CloneEditorDialog(remember { CloneEditor(initialUrl) }, rememberCoroutineScope(), onCloned, onDismiss)
}

@Composable
internal fun CloneEditorDialog(
    editor: CloneEditor,
    scope: kotlinx.coroutines.CoroutineScope,
    onCloned: (ProjectItem) -> Unit,
    onDismiss: () -> Unit
) = with(editor) {
    val context = LocalContext.current
    val app = context.applicationContext
    val resultToOpen = result
    if (resultToOpen != null) LaunchedEffect(resultToOpen) {
        result = null
        onCloned(resultToOpen)
    }
    // Signed in to GitHub or GitLab (Settings → Connections): private repositories clone too, and can be picked from a list
    val github by ai.antigem.data.github.GitHubManager.state.collectAsState()
    val gitlab by ai.antigem.data.gitlab.GitLabManager.state.collectAsState()
    val githubSignedIn = github.signedIn
    val gitlabSignedIn = gitlab.signedIn
    val anySignedIn = githubSignedIn || gitlabSignedIn
    var showRepoPicker by remember { mutableStateOf(false) }
    var pickerSource by remember { mutableStateOf(CloneRepoSource.GITHUB) }
    LaunchedEffect(Unit) {
        ai.antigem.data.github.GitHubManager.init(context)
        ai.antigem.data.github.GitHubManager.refreshIfStale()
        ai.antigem.data.gitlab.GitLabManager.init(context)
        ai.antigem.data.gitlab.GitLabManager.refreshIfStale()
    }
    LaunchedEffect(githubSignedIn, gitlabSignedIn) {
        if (!githubSignedIn && gitlabSignedIn) pickerSource = CloneRepoSource.GITLAB
        else if (githubSignedIn && !gitlabSignedIn) pickerSource = CloneRepoSource.GITHUB
    }
    val listState = rememberLazyListState()

    val trimmedUrl = repoUrl.trim()
    val urlValid = trimmedUrl.startsWith("https://") && repoNameOf(trimmedUrl).isNotBlank()
    val nameValid = projectName.isBlank() || projectName.trim().matches(Regex("[A-Za-z0-9._-]+"))

    ai.antigem.ui.components.KeepScreenOn(isRunning)

    fun startClone() {
        if (isRunning) return
        executionJob?.cancel()
        started = true
        executionJob = scope.launch {
            isRunning = true
            exitCode = null
            logs.clear()
            logs.add(L.components.gitClone.initializingGitClone)
            var clonedPath: String? = null
            val args = listOf(trimmedUrl) + listOfNotNull(projectName.trim().takeIf { it.isNotEmpty() })
            val startedAt = System.currentTimeMillis()
            // Remote mode: the repository is cloned by the bridge on the server, not by a script on the phone
            val runClone: suspend ((String) -> Unit) -> Pair<Int, Long> = { sink ->
                // the Ubuntu chroot too: its git is inside the chroot, which the bridge runs in
                if (ai.antigem.data.preferences.AuthPreferences.currentRemoteMode || ai.antigem.data.local.chroot.ChrootManager.isActiveNow()) {
                    val code = ai.antigem.data.remote.AgyBridgeService.instance
                        .cloneRepository(trimmedUrl, projectName.trim(), onLine = sink)
                    code to (System.currentTimeMillis() - startedAt)
                } else {
                    val r = LocalEnvironmentManager.executeScriptLive(context = app, scriptName = "git_clone", args = args) { sink(it) }
                    r.exitCode to r.durationMs
                }
            }
            val (resultExit, resultDuration) = try { runClone { line ->
                if (line.startsWith(CLONED_PATH_MARKER)) {
                    clonedPath = line.removePrefix(CLONED_PATH_MARKER).trim()
                    return@runClone
                }
                if (line.isBlank() || line.startsWith("ANTIGEM_EXIT=")) return@runClone
                // git redraws its progress ("Receiving objects:  45% (450/1000)"): keep one line per phase
                val phase = line.substringBefore(':', "")
                val prevPhase = logs.lastOrNull()?.substringBefore(':', "")
                if (line.contains('%') && phase.isNotEmpty() && phase == prevPhase) {
                    logs[logs.size - 1] = line
                } else {
                    logs.add(line)
                }
            }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (e: Exception) {
                logs.add(L.settings.connections.cloneFailed)
                -1 to (System.currentTimeMillis() - startedAt)
            }
            if (!isActive) return@launch
            if (resultExit == 0 && clonedPath.isNullOrBlank()) logs.add(L.settings.connections.cloneMissing)
            exitCode = if (resultExit == 0 && clonedPath.isNullOrBlank()) -1 else resultExit
            durationMs = resultDuration
            isRunning = false
            val path = clonedPath
            if (exitCode == 0 && !path.isNullOrBlank()) {
                if (isActive) result = ProjectItem(File(path).name, path)
            }
        }
    }

    LaunchedEffect(logs.size, logs.lastOrNull()) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.size - 1)
    }

    Dialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isRunning,
            dismissOnClickOutside = !isRunning,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)),
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(0.92f)
                .then(if (started) Modifier.fillMaxHeight(0.80f) else Modifier)
        ) {
            Column(
                modifier = Modifier
                    .then(if (started) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            !started -> Icon(Icons.Outlined.CloudDownload, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            isRunning -> Icon(Icons.Default.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            exitCode == 0 -> Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            else -> Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(22.dp))
                        }
                        Column {
                            Text(
                                text = L.components.gitClone.cloneGitRepository,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    !started -> when {
                                        githubSignedIn && gitlabSignedIn -> L.components.gitClone.publicAndYourGitRepositoriesCloned
                                        githubSignedIn -> L.components.gitClone.publicAndYourGithubRepositoriesCloned
                                        gitlabSignedIn -> L.components.gitClone.publicAndYourGitlabRepositoriesCloned
                                        else -> L.components.gitClone.publicRepositoriesOnlyClonedIntoYour
                                    }
                                    isRunning -> L.components.gitClone.cloning
                                    exitCode == 0 -> L.components.gitClone.clonedInValueSOpeningProject((durationMs / 1000.0))
                                    else -> L.components.gitClone.cloneFailedExitExitcode(exitCode)
                                },
                                fontSize = 11.5.sp,
                                color = when {
                                    !started -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    isRunning -> MaterialTheme.colorScheme.primary
                                    exitCode == 0 -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    }
                    if (!isRunning) {
                        IconButton(onClick = onDismiss, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = L.common.close, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!started) {
                    OutlinedTextField(
                        value = repoUrl,
                        onValueChange = { repoUrl = it },
                        label = { Text(L.components.gitClone.repositoryUrl) },
                        placeholder = {
                            Text(if (!githubSignedIn && gitlabSignedIn) "https://${gitlab.host}/group/project" else "https://github.com/owner/repo")
                        },
                        singleLine = true,
                        isError = trimmedUrl.isNotEmpty() && !urlValid,
                        supportingText = if (trimmedUrl.isNotEmpty() && !urlValid) {
                            { Text(if (anySignedIn) L.settings.connections.cloneHint else L.settings.connections.publicHint) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (anySignedIn) {
                        val activeSource = when {
                            githubSignedIn && gitlabSignedIn -> pickerSource
                            gitlabSignedIn -> CloneRepoSource.GITLAB
                            else -> CloneRepoSource.GITHUB
                        }
                        val toggleLabel = when {
                            githubSignedIn && gitlabSignedIn -> if (showRepoPicker) L.components.gitClone.hideMyRepositories else L.components.gitClone.chooseFromMyRepositories
                            gitlabSignedIn -> if (showRepoPicker) L.components.gitClone.hideMyGitlabRepositories else L.components.gitClone.chooseFromMyGitlabRepositories
                            else -> if (showRepoPicker) L.components.gitClone.hideMyGithubRepositories else L.components.gitClone.chooseFromMyGithubRepositories
                        }
                        TextButton(onClick = {
                            showRepoPicker = !showRepoPicker
                            if (showRepoPicker) {
                                if (activeSource == CloneRepoSource.GITHUB && !github.reposLoaded) ai.antigem.data.github.GitHubManager.loadRepos()
                                if (activeSource == CloneRepoSource.GITLAB && !gitlab.reposLoaded) ai.antigem.data.gitlab.GitLabManager.loadRepos()
                            }
                        }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text(toggleLabel, fontSize = 12.5.sp)
                        }
                        if (showRepoPicker) {
                            if (githubSignedIn && gitlabSignedIn) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = activeSource == CloneRepoSource.GITHUB,
                                        onClick = {
                                            pickerSource = CloneRepoSource.GITHUB
                                            if (!github.reposLoaded) ai.antigem.data.github.GitHubManager.loadRepos()
                                        },
                                        label = { Text(L.settings.shell.github) }
                                    )
                                    FilterChip(
                                        selected = activeSource == CloneRepoSource.GITLAB,
                                        onClick = {
                                            pickerSource = CloneRepoSource.GITLAB
                                            if (!gitlab.reposLoaded) ai.antigem.data.gitlab.GitLabManager.loadRepos()
                                        },
                                        label = { Text(L.settings.shell.gitlab) }
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            val items = remember(activeSource, github.repos, gitlab.repos) {
                                if (activeSource == CloneRepoSource.GITLAB) {
                                    gitlab.repos.map { CloneRepoItem(it.fullName, it.description, it.cloneUrl, it.isPrivate, it.isInternal) }
                                } else {
                                    github.repos.map { CloneRepoItem(it.fullName, it.description, it.cloneUrl, it.isPrivate) }
                                }
                            }
                            val loading = if (activeSource == CloneRepoSource.GITLAB) gitlab.reposLoading else github.reposLoading
                            val error = if (activeSource == CloneRepoSource.GITLAB) gitlab.reposError else github.reposError
                            RemoteRepoPicker(items, loading, error) { url ->
                                repoUrl = url
                                showRepoPicker = false
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = projectName,
                        onValueChange = { projectName = it },
                        label = { Text(L.components.gitClone.projectNameOptional) },
                        placeholder = { Text(repoNameOf(trimmedUrl).ifBlank { L.components.gitClone.sameAsTheRepository }) },
                        singleLine = true,
                        isError = !nameValid,
                        supportingText = {
                            Text(
                                if (!nameValid) L.components.gitClone.useLettersNumbersOr
                                else "~/${projectName.trim().ifBlank { repoNameOf(trimmedUrl).ifBlank { "<repo>" } }}"
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { startClone() },
                        enabled = urlValid && nameValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(L.components.gitClone.clone, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    // Terminal output container
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ai.antigem.theme.AppColors.terminalBg,
                        border = BorderStroke(1.dp, ai.antigem.theme.AppColors.editorBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                        ) {
                            items(logs) { line ->
                                val cleanLine = line.replace(Regex("\u001B\\[[;\\d]*m"), "")
                                val lineColor = when {
                                    cleanLine.startsWith("❌") || cleanLine.startsWith("fatal:") || cleanLine.startsWith("error:") -> MaterialTheme.colorScheme.error
                                    cleanLine.startsWith("✅") -> ai.antigem.theme.AppColors.success
                                    cleanLine.startsWith("⚠️") || cleanLine.startsWith("warning:") -> ai.antigem.theme.AppColors.warning
                                    cleanLine.startsWith("=") || cleanLine.startsWith("[") -> ai.antigem.theme.AppColors.info
                                    else -> ai.antigem.theme.AppColors.onTerminal(ai.antigem.theme.AppColors.editorText)
                                }
                                Text(
                                    text = cleanLine,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = lineColor,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (isRunning) {
                            Button(
                                onClick = {
                                    executionJob?.cancel()
                                    isRunning = false
                                    exitCode = 130
                                    logs.add(L.components.gitClone.cloneCancelledByUser)
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(L.common.stop, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        } else if (exitCode != 0) {
                            OutlinedButton(
                                onClick = { started = false },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(L.common.back, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text(L.common.close, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class CloneRepoSource { GITHUB, GITLAB }

private data class CloneRepoItem(
    val fullName: String,
    val description: String?,
    val cloneUrl: String,
    val isPrivate: Boolean,
    val isInternal: Boolean = false
)

/** Signed-in GitHub or GitLab repositories, searchable; picking one gives its clone URL. */
@Composable
private fun RemoteRepoPicker(
    repos: List<CloneRepoItem>,
    loading: Boolean,
    error: String?,
    onPick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val matches = remember(repos, q) {
        repos.filter { q.isEmpty() || it.fullName.contains(q, true) || it.description?.contains(q, true) == true }.take(100)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text(L.components.gitClone.searchRepositories) },
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
        )
        when {
            loading && repos.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(L.components.gitClone.loadingYourRepositories, fontSize = 12.sp)
            }
            error != null && repos.isEmpty() ->
                Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            matches.isEmpty() -> Text(if (q.isEmpty()) L.components.gitClone.noRepositories else L.components.gitClone.noRepositoryMatchesQ(q), fontSize = 12.sp)
        }
        if (matches.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
            ) {
                LazyColumn {
                    items(matches, key = { it.cloneUrl }) { repo ->
                        Column(
                            Modifier.fillMaxWidth()
                                .clickable { onPick(repo.cloneUrl) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(repo.fullName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (repo.isPrivate) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(L.common.private, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ai.antigem.theme.AppColors.warning)
                                } else if (repo.isInternal) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(L.settings.gitLab.internalRepo, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            repo.description?.let {
                                Text(it, fontSize = 11.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
