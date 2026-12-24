package ai.antigem.data.gitlab

import android.content.Context
import android.util.Log
import ai.antigem.data.local.LocalCommandResult
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.chroot.ChrootInstall
import ai.antigem.data.local.chroot.ChrootSetup
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.i18n.L
import com.jcraft.jsch.ChannelExec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File

/**
 * GitLab through the GitLab CLI (`glab`) of the terminal, the Ubuntu chroot, or the server in server mode: installs it
 * (with `pkg install glab-cli` in Termux), signs in with the browser (OAuth device code) or a personal access token,
 * configures git to use those credentials (`glab auth git-credential`), and lists the account's projects.
 * Supports `gitlab.com` by default and self-hosted GitLab instances via a custom hostname.
 */
object GitLabManager {
    private const val TAG = "GitLabManager"
    const val DEFAULT_HOST = "gitlab.com"
    private const val PREFS_NAME = "antigem_gitlab"
    private const val LOGIN_PID_FILE = "\"\${TMPDIR:-/tmp}/antigem-glab-login.pid\""
    const val INSTALL_DOCS_URL = "https://gitlab.com/gitlab-org/cli#installation"

    private val HOST_REGEX = Regex("""^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?(?::[0-9]{1,5})?$""")

    fun normalizeHost(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("https://").removePrefix("HTTPS://")
            .removePrefix("http://").removePrefix("HTTP://")
            .substringBefore('/')
            .trimEnd('.')
            .lowercase()
        if (cleaned.isEmpty() || cleaned.length > 253 || cleaned.contains("..")) return null
        return if (HOST_REGEX.matches(cleaned)) cleaned else null
    }

    fun tokenUrl(host: String = _state.value.host): String =
        "https://$host/-/user_settings/personal_access_tokens?name=AntiGem&scopes=api,write_repository"

    data class Account(
        val login: String,
        val id: Long,
        val name: String?,
        val email: String?,
        val commitEmail: String?,
        val avatarUrl: String?,
        val htmlUrl: String,
        val bio: String?,
        val organization: String?,
        val location: String?,
        val websiteUrl: String?,
        val followers: Int,
        val following: Int,
        val createdAt: String?,
        val host: String
    ) {
        /** The private commit email GitLab assigns every account when keeping the real address private. */
        val noreplyEmail: String get() = "$id-$login@users.noreply.$host"
    }

    data class Repo(
        val fullName: String,
        val name: String,
        val owner: String,
        val description: String?,
        val isPrivate: Boolean,
        val isInternal: Boolean,
        val isFork: Boolean,
        val isArchived: Boolean,
        val htmlUrl: String,
        val cloneUrl: String,
        val pushedAt: String?,
        val stars: Int
    )

    sealed interface Login {
        data object Idle : Login
        data object Starting : Login
        /** glab is waiting for [code] to be entered at [url]. */
        data class WaitingForBrowser(val code: String, val url: String) : Login
        data object Finishing : Login
        data class Failed(val message: String) : Login
    }

    data class State(
        val host: String = DEFAULT_HOST,
        val glabInstalled: Boolean? = null,
        val glabVersion: String? = null,
        val gitInstalled: Boolean = true,
        val refreshing: Boolean = false,
        val installing: Boolean = false,
        val installLog: List<String> = emptyList(),
        val installError: String? = null,
        /** glab has credentials for [host] (works offline; [account] needs the network). */
        val signedIn: Boolean = false,
        /** Why the stored token doesn't work (expired, revoked…), from `glab auth status`. */
        val authProblem: String? = null,
        val account: Account? = null,
        val accountError: String? = null,
        val tokenSource: String? = null,
        val gitProtocol: String? = null,
        /** git asks glab for [host] credentials (`glab auth git-credential`). */
        val gitCredentialHelper: Boolean = false,
        val gitUserName: String? = null,
        val gitUserEmail: String? = null,
        val login: Login = Login.Idle,
        val repos: List<Repo> = emptyList(),
        val reposLoading: Boolean = false,
        val reposLoaded: Boolean = false,
        val reposError: String? = null,
        val busy: String? = null,
        val message: String? = null,
        val isError: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var appContext: Context
    private var installJob: Job? = null
    private var loginJob: Job? = null
    private var reposJob: Job? = null
    /** Which runtime [state] was last filled for: switching runtimes makes it stale. */
    private var stateRuntime: String? = null

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        val saved = loadSavedHost(runtimeKey())
        if (saved != null) _state.update { it.copy(host = saved) }
    }

    /** In server mode GitLab means the SERVER's glab and git: everything runs there, over the app's SSH connection. */
    val remote: Boolean get() = AuthPreferences.currentRemoteMode

    /** When Ubuntu chroot is this phone's runtime (not server mode), commands run inside the chroot as its user. */
    val chroot: Boolean get() = !remote && ChrootSetup.install() != null

    /** Only Termux offers one-tap `pkg install glab-cli`; in chroot and server mode the user installs `glab` themselves. */
    val manualInstall: Boolean get() = remote || chroot

    private fun runtimeKey(): String = when {
        remote -> "remote"
        else -> ChrootSetup.install()?.let { "chroot:${it.path}:${it.user}" } ?: "termux"
    }

    private fun loadSavedHost(runtime: String): String? {
        if (!::appContext.isInitialized) return null
        val raw = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("host:$runtime", null) ?: return null
        return normalizeHost(raw)
    }

    private fun saveHost(runtime: String, host: String) {
        if (!::appContext.isInitialized) return
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("host:$runtime", host).apply()
    }

    /** Switches the active GitLab host (default `gitlab.com`, or a self-hosted hostname) and checks its status. */
    fun setHost(raw: String) {
        val next = if (raw.isBlank()) DEFAULT_HOST else normalizeHost(raw)
        if (next == null) {
            report(L.gitlab.manager.invalidHost, true)
            return
        }
        val runtime = runtimeKey()
        saveHost(runtime, next)
        _state.update {
            it.copy(
                host = next,
                signedIn = false,
                authProblem = null,
                account = null,
                accountError = null,
                tokenSource = null,
                gitProtocol = null,
                gitCredentialHelper = false,
                repos = emptyList(),
                reposLoaded = false,
                reposError = null,
                login = if (it.login is Login.Failed) Login.Idle else it.login,
                message = null,
                isError = false
            )
        }
        refresh()
    }

    fun clearMessage() = _state.update { it.copy(message = null, isError = false) }

    private fun report(message: String, isError: Boolean = false) =
        _state.update { it.copy(message = message, isError = isError) }

    // ---------------- shell ----------------

    private val glabEnv = mapOf(
        "GLAB_CHECK_UPDATE" to "false",
        "GLAB_SEND_TELEMETRY" to "false",
        "GLAB_SHOW_WHATS_NEW" to "false",
        "GLAB_NO_PROMPT" to "1",
        "NO_COLOR" to "1",
        "BROWSER" to "true", // the app opens the login page itself
        "DEBIAN_FRONTEND" to "noninteractive"
    )

    private suspend fun shell(
        command: String,
        timeoutSeconds: Long = 30,
        stdin: String? = null,
        onLine: ((String) -> Unit)? = null
    ): LocalCommandResult {
        if (remote) return serverShell(command, timeoutSeconds, stdin, onLine)
        ChrootSetup.install()?.let { return chrootShell(it, command, timeoutSeconds, stdin, onLine) }
        // Local commands take no stdin: [stdin] goes through a private temp file instead of the command line
        var stdinFile: File? = null
        val redirect = if (stdin != null) {
            stdinFile = File(LocalEnvironmentManager.getTmpDir(appContext), "antigem-glab-${System.nanoTime()}.in").apply {
                writeText(stdin)
                setReadable(false, false); setReadable(true, true)
            }
            "'${stdinFile.absolutePath}'"
        } else "/dev/null"
        return try {
            LocalEnvironmentManager.executeCommand(
                "( $command ) < $redirect", appContext, timeoutSeconds = timeoutSeconds,
                customEnv = glabEnv, onOutputLine = onLine
            )
        } finally {
            stdinFile?.delete()
        }
    }

    /** Like RemoteServerManager.exec, but streams lines as they come (the login code is printed long before glab exits). */
    private suspend fun serverShell(
        command: String,
        timeoutSeconds: Long,
        stdin: String?,
        onLine: ((String) -> Unit)?
    ): LocalCommandResult = withContext(Dispatchers.IO) {
        val session = RemoteServerManager.controlSession()
            ?: return@withContext LocalCommandResult(255, L.settings.connections.sshMissing, 0)
        val started = System.currentTimeMillis()
        val env = glabEnv.entries.joinToString(" ") { "${it.key}=${RemoteServerManager.q(it.value)}" }
        val script = "export $env PATH=\"\$HOME/.local/bin:\$HOME/bin:/usr/local/bin:/home/linuxbrew/.linuxbrew/bin:\$PATH\"; $command"
        val output = StringBuilder()
        val pending = StringBuilder()
        fun emit(text: String) {
            output.append(text)
            pending.append(text)
            while (true) {
                val nl = pending.indexOf("\n")
                if (nl < 0) break
                onLine?.invoke(pending.substring(0, nl).trimEnd('\r'))
                pending.delete(0, nl + 1)
            }
        }
        val channel = runCatching { session.openChannel("exec") as ChannelExec }
            .getOrElse { return@withContext LocalCommandResult(255, it.message ?: L.settings.connections.sshFailure, 0) }
        try {
            channel.setCommand("sh -c ${RemoteServerManager.q(script)} 2>&1")
            val input = channel.inputStream
            val stdinStream = channel.outputStream
            channel.connect(10_000)
            runCatching {
                if (stdin != null) stdinStream.write(stdin.toByteArray())
                stdinStream.close()
            }
            val buf = ByteArray(4096)
            val deadline = started + timeoutSeconds * 1000
            while (isActive) {
                while (input.available() > 0) {
                    val n = input.read(buf)
                    if (n < 0) break
                    emit(String(buf, 0, n, Charsets.UTF_8))
                }
                if (channel.isClosed) {
                    while (input.available() > 0) {
                        val n = input.read(buf)
                        if (n < 0) break
                        emit(String(buf, 0, n, Charsets.UTF_8))
                    }
                    break
                }
                if (System.currentTimeMillis() > deadline) {
                    if (pending.isNotEmpty()) onLine?.invoke(pending.toString())
                    return@withContext LocalCommandResult(124, (output.toString() + "\n[timed out]").trim(), System.currentTimeMillis() - started)
                }
                Thread.sleep(40)
            }
            if (pending.isNotEmpty()) onLine?.invoke(pending.toString())
            LocalCommandResult(channel.exitStatus, output.toString().trim(), System.currentTimeMillis() - started)
        } catch (e: Exception) {
            LocalCommandResult(255, e.message ?: L.settings.connections.sshFailure, System.currentTimeMillis() - started)
        } finally {
            channel.disconnect()
        }
    }

    /** Runs [command] as the Ubuntu chroot's user, with streaming output and optional stdin. */
    private suspend fun chrootShell(
        install: ChrootInstall,
        command: String,
        timeoutSeconds: Long,
        stdin: String?,
        onLine: ((String) -> Unit)?
    ): LocalCommandResult {
        val started = System.currentTimeMillis()
        val env = glabEnv.entries.joinToString(" ") { "${it.key}=${q(it.value)}" }
        val script = "export $env PATH=\"\$HOME/.local/bin:\$HOME/bin:/usr/local/bin:/home/linuxbrew/.linuxbrew/bin:\$PATH\"; $command"
        val r = ChrootSetup.asUser(
            appContext, install, "sh -c ${q(script)}",
            stdin = stdin?.toByteArray(Charsets.UTF_8),
            timeoutMs = timeoutSeconds * 1000L,
            onLine = onLine
        )
        val combined = buildString {
            if (r.out.isNotEmpty()) append(r.out.joinToString("\n"))
            if (r.err.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(r.err)
            }
        }.trim()
        val exit = if (r.exitCode == -2) 124 else r.exitCode
        return LocalCommandResult(exit, combined, System.currentTimeMillis() - started)
    }

    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"

    // ---------------- status ----------------

    /** [quiet] skips the spinner, for background re-checks. */
    fun refresh(quiet: Boolean = false) = scope.launch {
        if (!quiet) _state.update { it.copy(refreshing = true) }
        try { refreshNow() } finally { _state.update { it.copy(refreshing = false) } }
    }

    /** Refreshes once, or again after switching between Termux, Ubuntu chroot and server mode. */
    fun refreshIfStale() {
        if (_state.value.glabInstalled == null || stateRuntime != runtimeKey()) refresh(quiet = true)
    }

    /** Returns what was set up by itself on the way (see [ensureGitReady]), for messages. */
    private suspend fun refreshNow(allowAdoptDefaultHost: Boolean = true): List<String> {
        val runtime = runtimeKey()
        val savedHost = loadSavedHost(runtime)
        if (stateRuntime != null && stateRuntime != runtime) {
            // another runtime: drop what was known about the old one
            _state.update { State(host = savedHost ?: DEFAULT_HOST, login = it.login) }
        } else if (savedHost != null && savedHost != _state.value.host) {
            _state.update { it.copy(host = savedHost) }
        }
        stateRuntime = runtime
        val host = _state.value.host
        val qHost = q(host)
        val qHelperKey = q("credential.https://$host.helper")
        val script = """
            if command -v git >/dev/null 2>&1; then echo "@@GIT 1"; else echo "@@GIT 0"; fi
            echo "@@GITNAME ${'$'}(git config --global user.name 2>/dev/null)"
            echo "@@GITEMAIL ${'$'}(git config --global user.email 2>/dev/null)"
            echo "@@HELPER ${'$'}(git config --global --get-all $qHelperKey 2>/dev/null | tr '\n' ' ')"
            command -v glab >/dev/null 2>&1 || { echo "@@NOGLAB"; exit 0; }
            echo "@@VER ${'$'}(glab --version 2>/dev/null | head -1)"
            echo "@@DEFHOST ${'$'}(glab config get host 2>/dev/null | head -1)"
            HAS_TOK=0
            if [ -n "${'$'}(glab config get token --host $qHost 2>/dev/null)" ] || [ -n "${'$'}(glab config get oauth2_refresh_token --host $qHost 2>/dev/null)" ]; then HAS_TOK=1; fi
            STATUS_JSON=${'$'}(glab auth status --hostname $qHost --output json 2>/dev/null | tr -d '\n')
            if [ -n "${'$'}STATUS_JSON" ]; then
                echo "@@STATUS ${'$'}STATUS_JSON"
            else
                if glab auth status --hostname $qHost >/dev/null 2>&1; then HAS_TOK=1; echo "@@AUTHOK 1"; else echo "@@AUTHOK 0"; fi
            fi
            echo "@@AUTH ${'$'}HAS_TOK"
        """.trimIndent()
        val out = shell(script, 30).output
        fun value(tag: String): String? = out.lineSequence().firstOrNull { it == "@@$tag" || it.startsWith("@@$tag ") }
            ?.removePrefix("@@$tag")?.trim()
        if (out.lineSequence().none { it.startsWith("@@GIT") }) {
            // the shell itself didn't run (no SSH, no terminal environment…)
            _state.update { it.copy(glabInstalled = false, glabVersion = null, signedIn = false, account = null) }
            report(out.ifBlank { L.gitlab.manager.couldntRunCommands }.take(400), true)
            return emptyList()
        }
        val glabInstalled = value("NOGLAB") == null && value("VER") != null
        var tokenSource: String? = null
        var gitProtocol: String? = null
        var authProblem: String? = null
        var statusOk = false
        val statusRaw = value("STATUS").orEmpty()
        val jsonStart = statusRaw.indexOf('{')
        if (jsonStart >= 0) {
            runCatching {
                val hostsArr = JSONObject(statusRaw.substring(jsonStart)).optJSONArray("hosts")
                val entry = hostsArr?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                }?.let { list ->
                    list.firstOrNull { it.optString("host").equals(host, true) } ?: list.firstOrNull()
                }
                if (entry != null) {
                    tokenSource = entry.optString("token_source").takeIf { it.isNotBlank() && it != "none" }
                    gitProtocol = entry.optString("git_protocol").takeIf { it.isNotBlank() }
                    val st = entry.optString("state")
                    statusOk = st.equals("success", true)
                    if (st.isNotBlank() && !statusOk && tokenSource != null) {
                        authProblem = entry.optString("error").ifBlank { L.settings.connections.gitlabLoginInvalid(st) }
                    }
                }
            }
        }
        val signedIn = glabInstalled && (value("AUTH") == "1" || statusOk || tokenSource != null)

        // If the user hasn't picked a host in AntiGem yet and signed into a self-hosted instance in the terminal, follow it.
        val cliDefaultHost = value("DEFHOST")?.let(::normalizeHost)
        if (allowAdoptDefaultHost && glabInstalled && !signedIn && savedHost == null &&
            cliDefaultHost != null && !cliDefaultHost.equals(host, true)
        ) {
            _state.update { it.copy(host = cliDefaultHost) }
            return refreshNow(allowAdoptDefaultHost = false)
        }

        _state.update {
            it.copy(
                gitInstalled = value("GIT") == "1",
                gitUserName = value("GITNAME")?.takeIf { v -> v.isNotBlank() },
                gitUserEmail = value("GITEMAIL")?.takeIf { v -> v.isNotBlank() },
                gitCredentialHelper = value("HELPER")?.contains("auth git-credential") == true,
                glabInstalled = glabInstalled,
                glabVersion = value("VER"),
                signedIn = signedIn,
                tokenSource = tokenSource,
                gitProtocol = gitProtocol,
                authProblem = authProblem,
                account = if (signedIn) it.account else null,
                repos = if (signedIn) it.repos else emptyList(),
                reposLoaded = signedIn && it.reposLoaded
            )
        }
        if (!signedIn) return emptyList()
        loadAccount()
        return ensureGitReady()
    }

    /**
     * Signed in (also with `glab auth login` typed in the terminal): makes git use glab's login for [host], and gives
     * git a commit identity from the GitLab profile when it has none, so clone, commit and push all just work.
     */
    private suspend fun ensureGitReady(): List<String> {
        val s = _state.value
        if (!s.signedIn || !s.gitInstalled) return emptyList()
        val done = mutableListOf<String>()
        if (!s.gitCredentialHelper && setupGitNow(s.host).exitCode == 0) {
            _state.update { it.copy(gitCredentialHelper = true) }
            done += L.gitlab.manager.gitNowUsesYourGitlabLogin
        }
        val account = s.account
        if (account != null && (s.gitUserName == null || s.gitUserEmail == null)) {
            val name = s.gitUserName ?: account.name ?: account.login
            val email = s.gitUserEmail ?: account.commitEmail ?: account.email ?: account.noreplyEmail
            if (setGitIdentityNow(name, email)) {
                _state.update { it.copy(gitUserName = name, gitUserEmail = email) }
                done += L.gitlab.manager.commitsAreSignedAsNameEmail(name, email)
            }
        }
        return done
    }

    private suspend fun loadAccount() {
        val host = _state.value.host
        val r = shell("glab api --hostname ${q(host)} user", 30)
        val idx = r.output.indexOf('{')
        val account = if (idx >= 0) runCatching { parseAccount(JSONObject(r.output.substring(idx)), host) }.getOrNull() else null
        if (r.exitCode != 0 || account == null) {
            val cleanErr = r.output.lineSequence().lastOrNull { l -> l.isNotBlank() }
                ?.replace(Regex("""^\s*\{[^}]*\}\s*"""), "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            _state.update {
                it.copy(
                    accountError = cleanErr ?: L.gitlab.manager.couldntLoadTheAccountExitExitcode(r.exitCode)
                )
            }
            return
        }
        _state.update { it.copy(account = account, accountError = null) }
    }

    private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun parseAccount(o: JSONObject, host: String): Account {
        val username = o.getString("username")
        return Account(
            login = username,
            id = o.optLong("id"),
            name = o.str("name"),
            email = o.str("email") ?: o.str("public_email"),
            commitEmail = o.str("commit_email"),
            avatarUrl = o.str("avatar_url"),
            htmlUrl = o.str("web_url") ?: "https://$host/$username",
            bio = o.str("bio"),
            organization = o.str("organization"),
            location = o.str("location"),
            websiteUrl = o.str("website_url"),
            followers = o.optInt("followers"),
            following = o.optInt("following"),
            createdAt = o.str("created_at"),
            host = host
        )
    }

    // ---------------- install ----------------

    /** Installs glab-cli with pkg in Termux. In Ubuntu chroot and server mode the user installs it themselves. */
    fun installGlab() {
        if (installJob?.isActive == true || manualInstall) return
        installJob = scope.launch {
            _state.update { it.copy(installing = true, installLog = emptyList(), installError = null) }
            // Stale package lists point at files the mirror no longer has (404), so refresh them first
            val command = "apt-get update && pkg install -y glab-cli"
            appendInstallLog("$ $command")
            val result = shell(command, 900) { line -> if (line.isNotBlank()) appendInstallLog(line) }
            refreshNow()
            val ok = _state.value.glabInstalled == true
            _state.update {
                it.copy(
                    installing = false,
                    installError = if (ok) null else L.gitlab.manager.installFailedExitExitcodeCheckThe(result.exitCode)
                )
            }
            if (ok) appendInstallLog("✓ ${_state.value.glabVersion ?: L.settings.connections.glabInstalled}")
        }
    }

    private fun appendInstallLog(line: String) =
        _state.update { it.copy(installLog = (it.installLog + line).takeLast(400)) }

    // ---------------- sign in ----------------

    // "First copy your one-time code: UBW4MO8P" (or hyphenated variants)
    private val codeRegex = Regex("""one-time code\W+([A-Z0-9]{4,}(?:-[A-Z0-9]+)*)""", RegexOption.IGNORE_CASE)
    private val urlRegex = Regex("""https?://\S+/oauth/device\S*""")

    /**
     * Signs in with the OAuth 2.0 device flow (`glab auth login --device`): glab prints a one-time code and waits until
     * it is approved at `https://<host>/oauth/device`, then saves the credentials.
     */
    fun startBrowserLogin(hostOverride: String? = null) {
        if (loginJob?.isActive == true) return
        val host = resolveHostForLogin(hostOverride) ?: return
        _state.update { it.copy(host = host, login = Login.Starting, message = null) }
        loginJob = scope.launch {
            var code: String? = null
            var url = "https://$host/oauth/device"
            val lines = mutableListOf<String>()
            val qHost = q(host)
            val command = """
                HELP=${'$'}(glab auth login --help 2>&1)
                echo "${'$'}HELP" | grep -q -- '--device' || { echo "@@NO_DEVICE"; exit 2; }
                EXTRA=""
                echo "${'$'}HELP" | grep -q -- '--setup-git-credential-helper' && EXTRA="${'$'}EXTRA --setup-git-credential-helper"
                echo "${'$'}HELP" | grep -q -- '--insecure-storage' && EXTRA="${'$'}EXTRA --insecure-storage"
                export ANTIGEM_GLAB_EXTRA="${'$'}EXTRA"
                sh -c 'echo ${'$'}${'$'} > "${'$'}0"; exec timeout 960 glab auth login --hostname "${'$'}1" --device --git-protocol https --api-protocol https ${'$'}ANTIGEM_GLAB_EXTRA' $LOGIN_PID_FILE $qHost
            """.trimIndent()
            val r = shell(command, 1000) { line ->
                lines += line
                codeRegex.find(line)?.let { code = it.groupValues[1] }
                urlRegex.find(line)?.let { url = it.value }
                val c = code
                if (c != null && _state.value.login !is Login.WaitingForBrowser) {
                    _state.update { it.copy(login = Login.WaitingForBrowser(c, url)) }
                }
                if (line.contains("Authentication complete", true) ||
                    line.contains("Logged in as", true) ||
                    line.contains("Stored your credentials", true)
                ) {
                    _state.update { it.copy(login = Login.Finishing) }
                }
            }
            shell("rm -f $LOGIN_PID_FILE", 10)
            if (_state.value.login is Login.Idle) return@launch // cancelled
            if (lines.any { it.trim() == "@@NO_DEVICE" }) {
                _state.update { it.copy(login = Login.Failed(L.gitlab.manager.deviceLoginUnsupported)) }
                return@launch
            }
            if (r.exitCode != 0) {
                val reason = lines.lastOrNull {
                    val t = it.trim()
                    t.isNotBlank() && !t.contains("clipboard", true) && !t.contains("one-time code", true) && t != "ERROR"
                } ?: L.settings.connections.glabFailed(r.exitCode)
                _state.update {
                    it.copy(login = Login.Failed(if (r.exitCode == 124) L.gitlab.manager.theCodeExpiredTryAgain else reason))
                }
                return@launch
            }
            finishLogin()
        }
    }

    fun cancelLogin() {
        _state.update { it.copy(login = Login.Idle) }
        scope.launch { shell("kill \$(cat $LOGIN_PID_FILE 2>/dev/null) 2>/dev/null; rm -f $LOGIN_PID_FILE", 10) }
    }

    /** Signs in with a personal access token (needs `api` and `write_repository` scopes for full use). */
    fun loginWithToken(token: String, hostOverride: String? = null) {
        val value = token.trim()
        if (value.isEmpty() || loginJob?.isActive == true) return
        val host = resolveHostForLogin(hostOverride) ?: return
        _state.update { it.copy(host = host, login = Login.Finishing, message = null) }
        loginJob = scope.launch {
            val qHost = q(host)
            // the token goes in on stdin, never on a command line
            val command = """
                HELP=${'$'}(glab auth login --help 2>&1)
                EXTRA=""
                echo "${'$'}HELP" | grep -q -- '--setup-git-credential-helper' && EXTRA="${'$'}EXTRA --setup-git-credential-helper"
                echo "${'$'}HELP" | grep -q -- '--insecure-storage' && EXTRA="${'$'}EXTRA --insecure-storage"
                glab auth login --hostname $qHost --git-protocol https --api-protocol https --stdin ${'$'}EXTRA
            """.trimIndent()
            val r = shell(command, 60, stdin = value + "\n")
            if (r.exitCode != 0) {
                val lines = r.output.lineSequence().map { it.trim() }.filter { it.isNotBlank() && it != "ERROR" }.toList()
                val reason = lines.firstOrNull { it.contains("error", true) || it.contains("401") }
                    ?: lines.firstOrNull() ?: L.settings.connections.glabFailed(r.exitCode)
                _state.update { it.copy(login = Login.Failed(reason)) }
                return@launch
            }
            // glab exits 0 and stores the token even on HTTP 401 (with only a warning): verify against /api/v4/user
            val verify = shell("glab api --hostname $qHost user", 30)
            val idx = verify.output.indexOf('{')
            val parsed = if (idx >= 0) runCatching { parseAccount(JSONObject(verify.output.substring(idx)), host) }.getOrNull() else null
            if (verify.exitCode != 0 || parsed == null) {
                shell("glab auth logout --hostname $qHost", 20)
                val lines = (r.output + "\n" + verify.output).lineSequence().map { it.trim() }.filter { it.isNotBlank() && it != "ERROR" }.toList()
                val reason = lines.firstOrNull {
                    it.contains("401") || it.contains("Unauthorized", true) || it.contains("error", true) || it.contains("WARNING", true)
                } ?: lines.lastOrNull() ?: L.settings.connections.glabFailed(verify.exitCode)
                _state.update { it.copy(login = Login.Failed(reason)) }
                return@launch
            }
            finishLogin()
        }
    }

    /** After a sign-in: git gets glab's credentials, and a commit identity from the profile when it has none yet. */
    private suspend fun finishLogin() {
        val host = _state.value.host
        saveHost(runtimeKey(), host)
        _state.update { it.copy(login = Login.Finishing) }
        val setup = setupGitNow(host)
        val notes = refreshNow(allowAdoptDefaultHost = false).filter { it != L.gitlab.manager.gitNowUsesYourGitlabLogin }
        val account = _state.value.account
        _state.update { it.copy(login = Login.Idle) }
        if (setup.exitCode != 0) report(L.gitlab.manager.signedInButGitSetupFailed(setup.output.take(300)), true)
        else report(L.gitlab.manager.signedInAsLoginGitNow(account?.login ?: L.gitlab.manager.gitlabUser, notes.joinToString("") { "; $it" }))
        loadRepos()
    }

    fun dismissLoginError() = _state.update { if (it.login is Login.Failed) it.copy(login = Login.Idle) else it }

    private fun resolveHostForLogin(hostOverride: String?): String? {
        if (hostOverride == null) return _state.value.host
        val normalized = if (hostOverride.isBlank()) DEFAULT_HOST else normalizeHost(hostOverride)
        if (normalized == null) {
            _state.update { it.copy(login = Login.Failed(L.gitlab.manager.invalidHost)) }
            return null
        }
        saveHost(runtimeKey(), normalized)
        return normalized
    }

    fun logout() {
        val host = _state.value.host
        scope.launch {
            _state.update { it.copy(busy = L.gitlab.manager.signingOut) }
            val r = shell("glab auth logout --hostname ${q(host)}", 30)
            _state.update { it.copy(busy = null, account = null, repos = emptyList(), reposLoaded = false) }
            refreshNow(allowAdoptDefaultHost = false)
            if (_state.value.signedIn) report(r.output.take(300).ifBlank { L.gitlab.manager.signOutFailed }, true)
            else report(L.gitlab.manager.signedOutOfGitlab)
        }
    }

    // ---------------- git ----------------

    private suspend fun setupGitNow(host: String = _state.value.host): LocalCommandResult {
        val qKey = q("credential.https://$host.helper")
        val cmd = """
            GLAB_BIN=${'$'}(command -v glab 2>/dev/null)
            [ -n "${'$'}GLAB_BIN" ] || { echo "glab not found"; exit 1; }
            git config --global --unset-all $qKey 2>/dev/null || true
            git config --global --add $qKey "" && git config --global --add $qKey "!${'$'}GLAB_BIN auth git-credential"
        """.trimIndent()
        return shell(cmd, 30)
    }

    /** Makes git use glab's GitLab login for https remotes (clone, pull, push). */
    fun setupGit() = scope.launch {
        _state.update { it.copy(busy = L.gitlab.manager.settingUpGit) }
        val r = setupGitNow()
        _state.update { it.copy(busy = null) }
        refreshNow(allowAdoptDefaultHost = false)
        if (r.exitCode == 0) report(L.gitlab.manager.gitNowUsesYourGitlabLogin)
        else report(r.output.take(300).ifBlank { L.settings.connections.glabSetupFailed }, true)
    }

    fun setGitIdentity(name: String, email: String) = scope.launch {
        _state.update { it.copy(busy = L.gitlab.manager.savingGitIdentity) }
        val ok = setGitIdentityNow(name.trim(), email.trim())
        _state.update { it.copy(busy = null) }
        refreshNow(allowAdoptDefaultHost = false)
        if (ok) report(L.gitlab.manager.savedNewCommitsUseNameEmail(name.trim(), email.trim()))
        else report(L.gitlab.manager.couldntSaveTheGitIdentity, true)
    }

    private suspend fun setGitIdentityNow(name: String, email: String): Boolean {
        if (name.isBlank() || email.isBlank()) return false
        return shell("git config --global user.name ${q(name)} && git config --global user.email ${q(email)}", 15).exitCode == 0
    }

    // ---------------- repositories ----------------

    /** Every GitLab project the account is a member of (own, group and shared projects), most recently active first. */
    fun loadRepos() {
        if (reposJob?.isActive == true) return
        val host = _state.value.host
        reposJob = scope.launch {
            _state.update { it.copy(reposLoading = true, reposError = null) }
            val endpoint = "projects?membership=true&per_page=100&order_by=last_activity_at&sort=desc"
            val r = shell("glab api --hostname ${q(host)} --paginate ${q(endpoint)}", 120)
            if (r.exitCode != 0) {
                _state.update {
                    it.copy(
                        reposLoading = false,
                        reposError = r.output.lineSequence().lastOrNull { l -> l.isNotBlank() }
                            ?: L.gitlab.manager.couldntLoadRepositoriesExitExitcode(r.exitCode)
                    )
                }
                return@launch
            }
            val repos = runCatching { parseRepos(r.output, host) }.getOrElse {
                Log.w(TAG, "Bad repo list: ${it.message}")
                _state.update { s -> s.copy(reposLoading = false, reposError = L.gitlab.manager.couldntReadTheRepositoryList) }
                return@launch
            }
            _state.update { it.copy(repos = repos, reposLoading = false, reposLoaded = true) }
        }
    }

    // ---------------- for Jarvis (waits for the result) ----------------

    /** Fresh status, with git set up by itself when signed in. */
    suspend fun statusNow(context: Context): State {
        init(context)
        refreshNow()
        return _state.value
    }

    /** The repository list, loading it when it isn't yet (or [reload]). */
    suspend fun reposNow(reload: Boolean = false): Result<List<Repo>> {
        if (reload || !_state.value.reposLoaded) {
            reposJob?.join()
            if (reload || !_state.value.reposLoaded) { loadRepos(); reposJob?.join() }
        }
        val s = _state.value
        return if (s.reposLoaded) Result.success(s.repos) else Result.failure(IllegalStateException(s.reposError ?: "Couldn't load repositories"))
    }

    /**
     * Clones [url] into the home folder (in server or chroot mode: through the bridge), the same way the clone dialog
     * does. Returns the new folder's path, or the end of the log as the error.
     */
    suspend fun cloneNow(context: Context, url: String, folder: String?): Result<String> {
        val log = mutableListOf<String>()
        var path: String? = null
        val sink: (String) -> Unit = { line ->
            if (line.startsWith("ANTIGEM_CLONED_PATH=")) path = line.removePrefix("ANTIGEM_CLONED_PATH=").trim()
            else if (line.isNotBlank() && !line.contains('%')) log += line
        }
        val exit = if (remote || ai.antigem.data.local.chroot.ChrootManager.isActiveNow()) {
            ai.antigem.data.remote.AgyBridgeService.instance.cloneRepository(url, folder.orEmpty(), onLine = sink)
        } else {
            LocalEnvironmentManager.executeScriptLive(context, "git_clone", listOfNotNull(url, folder?.takeIf { it.isNotBlank() }), sink).exitCode
        }
        val p = path
        return if (exit == 0 && p != null) Result.success(p)
        else Result.failure(IllegalStateException(log.filter { !it.startsWith("=") }.takeLast(4).joinToString("\n").ifBlank { "git clone failed (exit $exit)" }))
    }

    /**
     * Creates a project on GitLab. With [sourceDir] the folder becomes its local copy: it is made a git repository if
     * it isn't one, gets the new repository as remote [remoteName], and its commits are pushed when [push] (a folder
     * without commits is linked but not pushed). Returns a short report with the repository's URL.
     */
    suspend fun createRepoNow(
        name: String,
        private: Boolean,
        description: String?,
        sourceDir: String?,
        push: Boolean,
        remoteName: String = "origin"
    ): Result<String> {
        val host = _state.value.host
        val notes = mutableListOf<String>()
        var willPush = false
        if (sourceDir != null) {
            val dir = q(sourceDir)
            val check = shell(
                "cd $dir || exit 3; if ! git rev-parse --git-dir >/dev/null 2>&1; then git init -b main >/dev/null && echo @@INIT; fi; " +
                    "git remote get-url ${q(remoteName)} 2>/dev/null | sed 's/^/@@REMOTE /'; " +
                    "git rev-parse --verify -q HEAD >/dev/null && echo @@COMMITS; true", 20
            )
            if (check.exitCode == 3) return Result.failure(IllegalArgumentException("The folder $sourceDir doesn't exist."))
            val lines = check.output.lines()
            lines.firstOrNull { it.startsWith("@@REMOTE ") }?.let {
                return Result.failure(IllegalStateException("$sourceDir already has a remote named $remoteName (${it.removePrefix("@@REMOTE ").trim()}). Pick another remote name, or remove it first."))
            }
            if ("@@INIT" in lines) notes += "made $sourceDir a git repository (branch main)"
            willPush = push && "@@COMMITS" in lines
            if (push && !willPush) notes += "nothing pushed yet: the folder has no commits (commit, then git push -u $remoteName HEAD)"
        }
        val args = StringBuilder("GITLAB_HOST=${q(host)} glab repo create ${q(name)} ${if (private) "--private" else "--public"} --skipGitInit")
        description?.takeIf { it.isNotBlank() }?.let { args.append(" --description ${q(it)}") }
        val r = shell(args.toString(), 180)
        if (r.exitCode != 0) {
            val lines = r.output.lines().map { it.trim() }.filter { it.isNotBlank() && it != "ERROR" }
            return Result.failure(
                IllegalStateException(
                    lines.firstOrNull { it.contains("error", true) || it.contains("already", true) || it.contains("taken", true) }
                        ?: lines.lastOrNull() ?: "glab repo create failed (exit ${r.exitCode})"
                )
            )
        }
        val escapedHost = Regex.escape(host)
        val url = Regex("""https?://$escapedHost/[^\s"'<>]+""").find(r.output)?.value?.trimEnd('.', ',', ';')?.removeSuffix(".git")
            ?: run {
                val path = if (name.contains('/')) name else _state.value.account?.login?.let { "$it/$name" } ?: name
                "https://$host/$path"
            }
        if (sourceDir != null) {
            val cloneUrl = "$url.git"
            val dir = q(sourceDir)
            val linkCmd = buildString {
                append("cd $dir && git remote add ${q(remoteName)} ${q(cloneUrl)}")
                if (willPush) append(" && git push -u ${q(remoteName)} HEAD")
            }
            val link = shell(linkCmd, 180)
            if (link.exitCode != 0) {
                val reason = link.output.lines().lastOrNull { it.isNotBlank() } ?: "exit ${link.exitCode}"
                loadRepos()
                return Result.failure(IllegalStateException("Created $url, but linking/pushing $sourceDir failed: $reason"))
            }
            notes += "linked as remote $remoteName" + if (willPush) " and pushed" else ""
        }
        loadRepos() // show it in the list
        return Result.success(
            "Created ${if (private) "private" else "public"} project $url." +
                (if (notes.isNotEmpty()) " " + notes.joinToString("; ").replaceFirstChar { it.uppercase() } + "." else "")
        )
    }

    /** Handles a single JSON array, concatenated paginated JSON arrays, or newline-delimited JSON objects. */
    private fun parseRepos(text: String, host: String): List<Repo> {
        val start = text.indexOfFirst { it == '[' || it == '{' }.takeIf { it >= 0 } ?: return emptyList()
        val tokener = JSONTokener(text.substring(start))
        val list = mutableListOf<Repo>()
        while (tokener.more()) {
            when (val v = tokener.nextValue()) {
                is JSONObject -> list += parseRepo(v, host)
                is JSONArray -> for (i in 0 until v.length()) v.optJSONObject(i)?.let { list += parseRepo(it, host) }
            }
        }
        return list.distinctBy { it.fullName }
    }

    private fun parseRepo(o: JSONObject, host: String): Repo {
        val fullName = o.str("path_with_namespace") ?: o.getString("name")
        val visibility = o.str("visibility") ?: "private"
        return Repo(
            fullName = fullName,
            name = o.str("path") ?: fullName.substringAfterLast('/'),
            owner = o.optJSONObject("namespace")?.str("full_path") ?: fullName.substringBeforeLast('/', ""),
            description = o.str("description"),
            isPrivate = visibility == "private",
            isInternal = visibility == "internal",
            isFork = o.optJSONObject("forked_from_project") != null,
            isArchived = o.optBoolean("archived"),
            htmlUrl = o.str("web_url") ?: "https://$host/$fullName",
            cloneUrl = o.str("http_url_to_repo") ?: "https://$host/$fullName.git",
            pushedAt = o.str("last_activity_at"),
            stars = o.optInt("star_count")
        )
    }
}
