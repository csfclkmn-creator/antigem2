package ai.antigem.desktop.session

import ai.antigem.data.agent.PromptText
import ai.antigem.data.agent.queue.QueueTurn
import ai.antigem.data.remote.HostFileUri
import ai.antigem.data.remote.SlashCommandItem
import ai.antigem.i18n.L
import ai.antigem.i18n.L.desktopCodex as C
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import ai.antigem.data.agent.AttachedFileBlocks
import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.codex.*
import ai.antigem.data.agent.opencode.bool
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.agent.queue.QueuePause
import ai.antigem.data.agent.queue.QueueView
import ai.antigem.data.media.DesktopInlineMediaCache
import ai.antigem.data.remote.dto.AskQuestionResponseItemDto
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.render.DesktopMediaContext
import ai.antigem.desktop.transport.*
import ai.antigem.domain.model.*
import ai.antigem.ui.chat.ScreenFeed
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Central desktop Codex registration toggle (Phase 10 recovery disables only this). */
internal object DesktopCodexRegistration {
    @Volatile var enabled: Boolean = true
}

/** Owner-scoped Codex preferences persisted through Phase 06 atomic PreferenceFile. */
internal class DesktopCodexPreferences(
    private val file: PreferenceFile<CodexSessionPrefs>,
    scope: CoroutineScope,
    initialRevision: String?,
    initial: CodexSessionPrefs,
) : CodexSettings {
    private val _model = MutableStateFlow(initial.model)
    override val model: StateFlow<String> = _model.asStateFlow()

    private val _effort = MutableStateFlow(initial.effort)
    override val effort: StateFlow<String> = _effort.asStateFlow()

    private val _permissionMode = MutableStateFlow(initial.permissionMode)
    override val permissionMode: StateFlow<String> = _permissionMode.asStateFlow()

    @Volatile private var picker: String = initial.pickerProvider
    private val _problem = MutableStateFlow<Access.Problem?>(null)
    val problem: StateFlow<Access.Problem?> = _problem.asStateFlow()

    private var revision: String? = initialRevision
    private val writes = Channel<Unit>(Channel.CONFLATED)
    private var pendingFlush: CompletableDeferred<Boolean>? = null

    init {
        scope.launch {
            for (signal in writes) {
                val flush = pendingFlush
                pendingFlush = null
                if (_problem.value != null) {
                    flush?.complete(false)
                    continue
                }
                val snapshot = CodexSessionPrefs(
                    model = _model.value,
                    effort = _effort.value,
                    permissionMode = _permissionMode.value,
                    pickerProvider = picker,
                )
                when (val saved = file.save(revision, snapshot)) {
                    is Access.Ready -> {
                        revision = saved.value.revision
                        flush?.complete(true)
                    }
                    is Access.Problem -> {
                        _problem.value = saved
                        flush?.complete(false)
                    }
                }
            }
        }
    }

    override fun setModel(id: String) {
        if (_model.value == id) return
        _model.value = id
        writes.trySend(Unit)
    }

    override fun setEffort(effort: String) {
        if (_effort.value == effort) return
        _effort.value = effort
        writes.trySend(Unit)
    }

    override fun setPermissionMode(mode: String) {
        if (mode !in CodexPolicy.MODES || _permissionMode.value == mode) return
        _permissionMode.value = mode
        writes.trySend(Unit)
    }

    override fun pickerProvider(): String = picker

    override fun setPickerProvider(id: String) {
        if (picker == id) return
        picker = id
        writes.trySend(Unit)
    }

    suspend fun flush(): Boolean {
        val signal = pendingFlush ?: CompletableDeferred<Boolean>().also { pendingFlush = it }
        writes.trySend(Unit)
        return signal.await()
    }
}

internal class DesktopCodexBackendHost(
    private val cache: DesktopInlineMediaCache,
    private val mediaDir: Path,
    private val baseBridgeUrl: String,
    private val workspacePath: () -> String?,
) : CodexBackendHost {
    override val durableComposer = true
    override fun storeDataUri(dataUri: String): String = cache.storedDataUri(dataUri)

    override fun rawFileUrl(path: String): String =
        if (path.isBlank()) "" else "$baseBridgeUrl/api/fs/raw?path=${URLEncoder.encode(path, "UTF-8")}"

    override fun mimeOf(path: String): String = AttachedFileBlocks.fallbackMimeOf(path)

    override fun defaultWorkspacePath(): String? = workspacePath()

    override fun base64Of(attachment: ChatAttachment): String? {
        attachment.base64?.takeIf { it.isNotBlank() }?.let { return it }
        val uri = attachment.localUri?.takeIf { it.startsWith("file:") } ?: return null
        return runCatching {
            val file = Path.of(URI(uri)).normalize()
            val expectedDir = mediaDir.normalize()
            if (file.parent != expectedDir || !Files.isRegularFile(file, NOFOLLOW_LINKS)) return null
            Base64.getEncoder().encodeToString(Files.readAllBytes(file))
        }.getOrNull()
    }
}

internal fun resolveCodexAccount(
    state: CodexState,
    account: CodexAccount?,
    providers: List<CodexProvider>,
): Account? {
    val hasCustomModels = providers.any { it.models.isNotEmpty() }
    if (state.withCustomModels(hasCustomModels) != CodexState.READY) return null
    return when {
        account != null && !account.email.isNullOrBlank() ->
            Account.Provider("codex-${account.type.ifBlank { "account" }}", AccountId(account.email.trim().lowercase()))
        account != null && account.isApiKey ->
            Account.Provider("codex-api-key", AccountId("default"))
        account != null ->
            Account.Provider(
                "codex-${account.type.ifBlank { "account" }}",
                AccountId(account.plan?.takeIf { it.isNotBlank() } ?: "authenticated"),
            )
        state == CodexState.SIGNED_OUT && hasCustomModels ->
            Account.Provider("codex-custom-providers", AccountId("configured"))
        else ->
            Account.Provider("codex-custom", AccountId("bridge-configured"))
    }
}

private class CodexOwnerService(
    private val delegate: BridgeGeneration,
    override val owner: SessionOwner,
) : OwnerService {
    override val endpoint = delegate.endpoint
    override val generation = delegate.generation
    override val hubState = delegate.hubState
    override suspend fun projects() = delegate.projects()
    override suspend fun signedIn() = delegate.signedIn()
    override suspend fun cancelInvocation(cascadeId: String) = delegate.cancelInvocation(cascadeId)
    override fun openCodeEvents() = delegate.openCodeEvents()
    fun codexTransport(): CodexBridgeTransport = delegate.codexTransport()
}

internal data class DesktopCodexSnapshot(
    val open: Boolean = false,
    val disabled: Boolean = false,
    val probing: Boolean = false,
    val codexState: CodexState = CodexState.CHECKING,
    val status: CodexStatus? = null,
    val account: CodexAccount? = null,
    val storageProblem: Access.Problem? = null,
    val sessionError: String? = null,
    val sessionBusy: Boolean = false,
    val missingWorkspaceNotice: String? = null,
    val ownerScopeKey: String? = null,
    val sessionReady: Boolean = false,
    val projects: List<Project> = emptyList(),
    val selectedWorkspace: Project? = null,
    val availableModels: List<AiModel> = emptyList(),
    val modelsError: String? = null,
    val selectedModelId: String = "",
    val efforts: List<String> = emptyList(),
    val effort: String = "",
    val permissionMode: String = CodexPolicy.MODE_AUTO,
    val planMode: Boolean = false,
    val lastPlan: String? = null,
    val pendingProviderSwitch: CodexProviderSwitch? = null,
    val conversations: List<Conversation> = emptyList(),
    val savedDrafts: List<Editor> = emptyList(),
    val currentConversation: Conversation? = null,
    val feedOwner: Any = Any(),
    val feed: ScreenFeed = ScreenFeed(null, emptyList(), false),
    val isStreaming: Boolean = false,
    val conversationError: String? = null,
    val notice: String? = null,
    val pendingApprovals: List<CodexPending> = emptyList(),
    val editor: Editor? = null,
    val input: DesktopComposer? = null,
    val turn: QueueTurn? = null,
    val question: CodexPending? = null,
    val suggestions: List<SlashCommandItem> = emptyList(),
    val queueView: QueueView? = null,
    val hasOlderHistory: Boolean = false,
    val reconciling: Boolean = false,
    val reconcileMessage: String? = null,
    val lastToast: String? = null,
    val mediaContext: DesktopMediaContext = DesktopMediaContext(),
) {
    val messages get() = feed.messages
    val isLoadingConversation get() = feed.loadingFor(currentConversation?.id)
}

/**
 * Owns one desktop Codex chat session bound to an attached local [BridgeGeneration].
 * All mutations serialize on the window dispatcher; detaching or switching endpoints cancels everything.
 */
internal class DesktopCodexController(
    private val scope: CoroutineScope,
    private val roots: DesktopRoots,
    private val preferences: Preferences,
    private val uiDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) : AutoCloseable {
    private val mutable = MutableStateFlow(DesktopCodexSnapshot())
    val state: StateFlow<DesktopCodexSnapshot> = mutable.asStateFlow()

    private var runJob: Job? = null
    private var commands: Channel<suspend () -> Unit>? = null
    private var activeSession: DesktopChatSession? = null
    private var activeBackend: CodexChatBackend? = null
    private var activePrefs: DesktopCodexPreferences? = null
    private var activeGeneration: BridgeGeneration? = null
    private var activeTransport: StateFlow<Connection>? = null
    private var activeWorkspace: Project? = null
    private var activeMediaContext: DesktopMediaContext = DesktopMediaContext()
    private var closed = false

    fun open(generation: BridgeGeneration, transport: StateFlow<Connection>, workspace: Project? = null) {
        if (closed) return
        val previous = runJob
        stopCurrent()
        if (!DesktopCodexRegistration.enabled) {
            mutable.value = DesktopCodexSnapshot(open = true, disabled = true)
            return
        }
        activeGeneration = generation
        activeTransport = transport
        activeWorkspace = workspace
        mutable.value = DesktopCodexSnapshot(
            open = true,
            probing = true,
            codexState = CodexState.CHECKING,
            selectedWorkspace = workspace,
        )
        runJob = scope.launch(uiDispatcher) {
            previous?.join()
            runSession(generation, transport, workspace)
        }
    }

    /** A deliberate window action drains pending draft writes before releasing the journal lock. */
    fun closePanel() {
        if (commands == null) closeCodex() else enqueue { _, _ -> closeCodex() }
    }

    fun closeCodex() {
        stopCurrent()
        mutable.value = DesktopCodexSnapshot()
    }

    override fun close() {
        closed = true
        closeCodex()
    }

    private fun stopCurrent() {
        runJob?.cancel()
        runJob = null
        commands?.close()
        commands = null
        activeBackend?.stop()
        activeBackend = null
        activeSession = null
        activePrefs = null
        activeGeneration = null
        activeTransport = null
        activeWorkspace = null
        activeMediaContext = DesktopMediaContext()
    }

    private suspend fun runSession(
        generation: BridgeGeneration,
        transport: StateFlow<Connection>,
        workspace: Project?,
    ) {
        while (currentCoroutineContext().isActive) {
            val currentAttached = transport.value as? Connection.Attached
            if (currentAttached == null || currentAttached.service !== generation) {
                mutable.value = DesktopCodexSnapshot(open = true, codexState = CodexState.OFFLINE)
                return
            }
            val probeClient = CodexBridgeClient(generation.codexTransport(), ioDispatcher)
            val statusResult = probeClient.status()
            val st = statusResult.getOrElse { e ->
                val codexState = when {
                    e is CodexUnavailableException && e.disabled -> CodexState.DISABLED
                    e is CodexUnavailableException && e.outdated -> CodexState.OUTDATED
                    e is IOException -> CodexState.OFFLINE
                    else -> CodexState.ERROR
                }
                mutable.value = DesktopCodexSnapshot(
                    open = true,
                    codexState = codexState,
                    status = CodexStatus(error = e.message),
                    selectedWorkspace = workspace,
                )
                return
            }
            if (!st.installed) {
                mutable.value = DesktopCodexSnapshot(
                    open = true,
                    codexState = CodexState.NOT_INSTALLED,
                    status = st,
                    selectedWorkspace = workspace,
                )
                return
            }
            val accountRes = probeClient.rpc("account/read", buildJsonObject { put("refreshToken", false) })
            val accountObj = accountRes.getOrElse { e ->
                mutable.value = DesktopCodexSnapshot(
                    open = true,
                    codexState = CodexState.ERROR,
                    status = st.copy(error = e.message),
                    selectedWorkspace = workspace,
                )
                return
            }.obj()
            val accJson = accountObj.o("account")
            val probedAccount = accJson?.let { CodexAccount(it.str("type").orEmpty(), it.str("email"), it.str("planType")) }
            val needsAuth = accountObj?.bool("requiresOpenaiAuth") == true
            val probedState = if (probedAccount == null && needsAuth) CodexState.SIGNED_OUT else CodexState.READY
            val probedProviders = probeClient.providers().getOrNull()?.takeIf { it.success }?.providers.orEmpty()
            val projects = runCatching { generation.projects() }.getOrDefault(emptyList())
            val resolvedAccount = resolveCodexAccount(probedState, probedAccount, probedProviders)
            if (resolvedAccount == null) {
                mutable.value = DesktopCodexSnapshot(
                    open = true,
                    codexState = CodexState.SIGNED_OUT,
                    status = st,
                    account = probedAccount,
                    projects = projects,
                    selectedWorkspace = workspace,
                )
                return
            }

            // Detect deleted/removed projects cleanly and fall back to Projectless without crashing.
            val requestedKey = workspace?.path?.takeIf { it.isNotBlank() }?.let { HostFileUri.folderKey(it) }
            val matchedWorkspace = if (requestedKey == null) null else {
                projects.firstOrNull { p -> p.path?.takeIf { it.isNotBlank() }?.let(HostFileUri::folderKey) == requestedKey }
            }
            val missingNotice = if (workspace != null && projects.isNotEmpty() && matchedWorkspace == null) {
                L.desktopNav.missingWorkspace
            } else null
            val effectiveWorkspaceChoice = if (missingNotice != null) null else (matchedWorkspace ?: workspace)
            activeWorkspace = effectiveWorkspaceChoice

            val workspaceScope = effectiveWorkspaceChoice?.path?.takeIf { it.isNotBlank() }?.let { Workspace.Project(WorkspaceId(it)) }
                ?: Workspace.Projectless
            val owner = SessionOwner(
                host = generation.owner.host,
                workspace = workspaceScope,
                account = resolvedAccount,
                kind = AgentKind.CODEX,
                agent = AgentId("codex"),
            )
            val prefFile = preferences.codex(owner)
            val initialPrefs: Pair<String?, CodexSessionPrefs> = when (val loaded = prefFile.read()) {
                Access.Problem.MISSING -> null to CodexSessionPrefs()
                is Access.Ready -> loaded.value.revision to loaded.value.preferences
                is Access.Problem -> {
                    mutable.value = DesktopCodexSnapshot(
                        open = true,
                        codexState = probedState,
                        status = st,
                        account = probedAccount,
                        storageProblem = loaded,
                        projects = projects,
                        selectedWorkspace = effectiveWorkspaceChoice,
                        missingWorkspaceNotice = missingNotice,
                    )
                    return
                }
            }

            val derivedConnection = MutableStateFlow<Connection>(Connection.Attached(CodexOwnerService(generation, owner)))
            var reopen = false
            coroutineScope {
                val watchTransport = launch(start = CoroutineStart.UNDISPATCHED) {
                    transport.first { (it as? Connection.Attached)?.service !== generation }
                    derivedConnection.value = Connection.Disconnected
                }
                try {
                    withDesktopChat(
                        roots = roots,
                        owner = owner,
                        connection = derivedConnection,
                        factory = DesktopAgentFactory { service, store, sessionScope ->
                            val codexService = service as CodexOwnerService
                            val codexPrefs = DesktopCodexPreferences(prefFile, sessionScope, initialPrefs.first, initialPrefs.second)
                            activePrefs = codexPrefs
                            val cacheRoot = roots.session(owner).cache
                            val mediaCache = DesktopInlineMediaCache(cacheRoot) { sessionScope.ensureActive() }
                            val codexTransport = codexService.codexTransport()
                            val bridgeBase = codexTransport.baseHttpUrl().trimEnd('/')
                            activeMediaContext = DesktopMediaContext(
                                inlineMediaCache = mediaCache,
                                bridgeBaseUrl = bridgeBase,
                                bridgeHttpClient = codexTransport.httpClient,
                                workspaceUri = effectiveWorkspaceChoice?.path,
                            )
                            val host = DesktopCodexBackendHost(
                                cache = mediaCache,
                                mediaDir = cacheRoot.resolve("inline-media"),
                                baseBridgeUrl = bridgeBase,
                                workspacePath = { effectiveWorkspaceChoice?.path },
                            )
                            val client = CodexBridgeClient(codexTransport, ioDispatcher)
                            CodexChatBackend(
                                backendScope = sessionScope,
                                store = store,
                                prefs = codexPrefs,
                                client = client,
                                host = host,
                                rememberChoices = true,
                                skipQuestions = false,
                                toolPreviews = true,
                                mainDispatcher = uiDispatcher,
                                worker = workerDispatcher,
                            ).also {
                                activeBackend = it
                                it.start()
                            }
                        },
                        dispatcher = uiDispatcher,
                    ) {
                        val session = this
                        val backend = requireNotNull(activeBackend)
                        val codexPrefs = requireNotNull(activePrefs)
                        activeSession = session
                        val cmdChannel = Channel<suspend () -> Unit>(Channel.UNLIMITED)
                        commands = cmdChannel

                        mutable.value = DesktopCodexSnapshot(
                            open = true,
                            codexState = probedState,
                            status = st,
                            account = probedAccount,
                            sessionReady = true,
                            ownerScopeKey = owner.key,
                            projects = projects,
                            selectedWorkspace = effectiveWorkspaceChoice,
                            missingWorkspaceNotice = missingNotice,
                            permissionMode = codexPrefs.permissionMode.value,
                            selectedModelId = codexPrefs.model.value,
                            effort = codexPrefs.effort.value,
                            savedDrafts = session.savedDrafts(),
                            editor = session.editor.value,
                            input = session.input,
                            queueView = session.queue.view.value,
                            mediaContext = activeMediaContext,
                        )

                        fun publish() {
                            val cur = backend.currentConversation.value
                            val messages = backend.messages.value
                            val loading = backend.isLoadingConversation.value
                            if (mutable.value.currentConversation?.id != cur?.id) backend.refreshSkills(force = false)
                            val previous = mutable.value.feed
                            val feed = if (previous.chatId == cur?.id && previous.messages === messages && previous.loading == loading)
                                previous else ScreenFeed(cur?.id, messages, loading)
                            val effectiveWorkspace = cur?.workspaceUri?.takeIf { it.isNotBlank() } ?: effectiveWorkspaceChoice?.path
                            val effectiveMedia = if (activeMediaContext.workspaceUri == effectiveWorkspace) {
                                activeMediaContext
                            } else {
                                activeMediaContext.copy(workspaceUri = effectiveWorkspace)
                            }
                            mutable.value = mutable.value.copy(
                                probing = false,
                                codexState = backend.chatState.value.let { if (it == CodexState.CHECKING) probedState else it },
                                status = backend.status.value ?: st,
                                account = backend.account.value ?: probedAccount,
                                storageProblem = codexPrefs.problem.value ?: if (session.storageError.value) Access.Problem.STORAGE_ERROR else null,
                                availableModels = backend.availableModels.value,
                                modelsError = backend.modelsError.value,
                                selectedModelId = backend.selectedModelId.value,
                                efforts = backend.efforts.value,
                                effort = backend.effort.value,
                                permissionMode = backend.permissionMode.value,
                                planMode = backend.planMode.value,
                                lastPlan = backend.lastPlan.value,
                                pendingProviderSwitch = backend.pendingProviderSwitch.value,
                                conversations = backend.conversations.value,
                                savedDrafts = session.savedDrafts(),
                                currentConversation = cur,
                                feed = feed,
                                isStreaming = backend.isStreaming.value,
                                conversationError = backend.conversationError.value,
                                notice = backend.notice.value,
                                pendingApprovals = backend.pendingApprovals.value.filter { cur != null && it.threadId == cur.id },
                                editor = session.editor.value,
                                input = session.input,
                                turn = backend.activeTurn.value?.takeIf { it.chat == cur?.id },
                                question = backend.pendingQuestion.value?.takeIf { it.threadId == cur?.id },
                                suggestions = backend.slashCommands.value,
                                reconcileMessage = mutable.value.reconcileMessage.takeIf { mutable.value.input === session.input },
                                queueView = session.queue.view.value,
                                hasOlderHistory = cur != null && backend.hasOlderHistory(cur.id),
                                mediaContext = effectiveMedia,
                            )
                        }

                        val commandLoop = launch(uiDispatcher) {
                            for (cmd in cmdChannel) {
                                cmd()
                                ensureActive()
                                publish()
                            }
                        }

                        val collector = launch(uiDispatcher) {
                            merge(
                                backend.state,
                                backend.chatState,
                                backend.status,
                                backend.account,
                                backend.providers,
                                backend.providersLoaded,
                                backend.availableModels,
                                backend.modelsError,
                                backend.selectedModelId,
                                backend.efforts,
                                backend.effort,
                                backend.permissionMode,
                                backend.planMode,
                                backend.lastPlan,
                                backend.pendingProviderSwitch,
                                backend.conversations,
                                backend.currentConversation,
                                backend.messages,
                                backend.isStreaming,
                                backend.isLoadingConversation,
                                backend.conversationError,
                                backend.notice,
                                backend.pendingApprovals,
                                backend.pendingQuestion,
                                backend.activeTurn,
                                backend.slashCommands,
                                session.editor,
                                session.queue.view,
                                session.storageError,
                                codexPrefs.problem,
                            ).collect {
                                publish()
                                val rawState = backend.state.value
                                if (backend.providersLoaded.value && rawState != CodexState.CHECKING &&
                                    rawState != CodexState.OFFLINE && rawState != CodexState.ERROR
                                ) {
                                    val latest = resolveCodexAccount(rawState, backend.account.value, backend.providers.value)
                                    if (latest == null || latest != owner.account) {
                                        reopen = true
                                        derivedConnection.value = Connection.Disconnected
                                    }
                                }
                            }
                        }

                        val toastCollector = launch(uiDispatcher) {
                            backend.toasts.collect { msg ->
                                mutable.value = mutable.value.copy(lastToast = msg)
                            }
                        }

                        try {
                            awaitCancellation()
                        } finally {
                            cmdChannel.close()
                            commandLoop.cancel()
                            collector.cancel()
                            toastCollector.cancel()
                            backend.stop()
                        }
                    }
                } catch (e: CancellationException) {
                    if (reopen && currentCoroutineContext().isActive &&
                        (transport.value as? Connection.Attached)?.service === generation
                    ) {
                        // Loop cleanly into a fresh probe under the updated account/state.
                    } else if (currentCoroutineContext().isActive &&
                        (transport.value as? Connection.Attached)?.service !== generation
                    ) {
                        // Detach also retires the viewport owner and all transcript references.
                        mutable.value = DesktopCodexSnapshot(open = true, codexState = CodexState.OFFLINE)
                    } else {
                        throw e
                    }
                } catch (e: IOException) {
                    val busy = e.message?.contains("Session busy", ignoreCase = true) == true
                    mutable.value = DesktopCodexSnapshot(
                        open = true,
                        codexState = probedState,
                        status = st,
                        account = probedAccount,
                        sessionBusy = busy,
                        sessionError = if (busy) L.desktopNav.sessionBusyBody else (e.message ?: "Could not open Codex session"),
                        projects = projects,
                        selectedWorkspace = effectiveWorkspaceChoice,
                        missingWorkspaceNotice = missingNotice,
                    )
                } finally {
                    watchTransport.cancel()
                    activeBackend?.stop()
                    activeSession = null
                    activeBackend = null
                    activePrefs = null
                    commands = null
                }
            }
            if (!reopen) return
        }
    }

    private fun enqueue(action: suspend (DesktopChatSession, CodexChatBackend) -> Unit) {
        val ch = commands ?: return
        ch.trySend {
            val session = activeSession ?: return@trySend
            val backend = activeBackend ?: return@trySend
            action(session, backend)
        }
    }

    fun newChat() = enqueue { session, backend ->
        val id = "codex-new-" + UUID.randomUUID()
        val ws = activeWorkspace?.path?.takeIf { it.isNotBlank() }?.let {
            if (it.startsWith("file://")) it else "file://$it"
        }.orEmpty()
        val draft = Conversation(
            id = id,
            title = "New Chat",
            modelId = backend.selectedModelId.value,
            sessionId = id,
            workspaceUri = ws,
            agent = AgentKind.CODEX,
        )
        session.select(id, draft)
    }

    fun selectConversation(id: String) = enqueue { session, _ ->
        session.select(id)
    }

    fun selectWorkspace(project: Project?) {
        val gen = activeGeneration ?: return
        val transport = activeTransport ?: return
        if (activeWorkspace?.path == project?.path && mutable.value.sessionReady) return
        if (commands == null) open(gen, transport, project) else enqueue { _, _ -> open(gen, transport, project) }
    }

    fun selectWorkspaceByPath(path: String?) {
        if (path.isNullOrBlank()) {
            selectWorkspace(null)
            return
        }
        val key = HostFileUri.folderKey(path)
        val existing = mutable.value.projects.firstOrNull { p -> p.path?.takeIf { it.isNotBlank() }?.let(HostFileUri::folderKey) == key }
        if (existing != null) {
            selectWorkspace(existing)
        } else {
            mutable.value = mutable.value.copy(missingWorkspaceNotice = L.desktopNav.missingWorkspace)
            selectWorkspace(null)
        }
    }

    fun dismissMissingWorkspaceNotice() {
        if (mutable.value.missingWorkspaceNotice != null) {
            mutable.value = mutable.value.copy(missingWorkspaceNotice = null)
        }
    }

    fun hasUnsavedBuffer(): Boolean {
        val snap = mutable.value
        val input = snap.input
        val hasDraftText = input != null && (input.field.text.isNotBlank() || input.pending != null || input.sending)
        val hasDraftAttachments = snap.editor?.message?.attachments?.isNotEmpty() == true
        val hasUnconfirmedQueue = snap.queueView?.queue?.paused == QueuePause.UNCONFIRMED
        return hasDraftText || hasDraftAttachments || hasUnconfirmedQueue
    }

    fun discardCurrentDraft() = enqueue { session, _ ->
        session.clearCurrentDraft()
    }

    fun renameConversation(id: String, newTitle: String) = enqueue { session, backend ->
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return@enqueue
        if (session.renameLocal(id, trimmed)) return@enqueue
        backend.renameConversation(id, trimmed)
    }

    fun setArchived(id: String, archived: Boolean) = enqueue { _, backend ->
        backend.setArchived(id, archived)
    }

    fun forkConversation(id: String) = enqueue { session, backend ->
        if (backend.isStreaming.value || backend.isLoadingConversation.value) return@enqueue
        val fork = backend.forkThread(id)
        if (fork != null) session.select(fork)
    }

    fun deleteConversation(id: String) = enqueue { session, backend ->
        if (session.deleteLocal(id)) return@enqueue
        backend.deleteConversation(id)
    }

    fun refreshThreads() = enqueue { _, backend ->
        backend.refreshThreads()
    }

    suspend fun loadHistoryMessages(conversation: Conversation): List<ChatMessage> {
        val snap = mutable.value
        if (snap.currentConversation?.id == conversation.id && snap.messages.isNotEmpty()) {
            return snap.messages
        }
        val backend = activeBackend ?: return emptyList()
        return backend.loadMessages(conversation.id)
    }

    /** Capture the activation at the event source. A → B → A also retires old callbacks. */
    private fun selected(
        shown: DesktopCodexSnapshot,
        action: suspend (DesktopChatSession, CodexChatBackend) -> Unit,
    ) = enqueue { session, backend ->
        if (shown.input == null || session.input !== shown.input || shown.feedOwner !== state.value.feedOwner ||
            backend.currentConversation.value?.id != shown.currentConversation?.id ||
            backend.currentConversation.value?.readOnly != false) return@enqueue
        action(session, backend)
    }

    fun changeDraft(input: DesktopComposer, next: TextFieldValue) {
        if (input !== state.value.input || !input.change(next) || input.saveScheduled) return
        // Coalesce edits while the last write is on disk. Always enqueue before a send or switch.
        input.saveScheduled = true
        enqueue { session, _ ->
            input.saveScheduled = false
            if (session.input === input) save(session, input)
        }
    }

    fun editDraft(text: String, anchor: Int = text.length, cursor: Int = anchor) {
        val input = state.value.input ?: return
        changeDraft(input, TextFieldValue(text, TextRange(anchor.coerceIn(0, text.length), cursor.coerceIn(0, text.length))))
    }

    private suspend fun save(
        session: DesktopChatSession,
        input: DesktopComposer,
        files: List<ChatAttachment> = session.editor.value?.message?.attachments.orEmpty(),
    ): Boolean {
        val editor = session.editor.value ?: return false
        val value = input.committed
        return try {
            session.edit(editor.id, value.text, files, value.selection.start, value.selection.end)
            true
        } catch (_: IllegalArgumentException) {
            input.error = C.draftLimit
            false
        } catch (_: IOException) {
            input.error = C.storageProblem
            false
        }
    }

    fun attach(input: DesktopComposer, batch: AttachmentBatch) {
        if (state.value.input !== input || input.pending != null || input.sending) return
        input.pending = batch
        input.error = null
        enqueue { session, _ ->
            try {
                if (session.input !== input || batch.cancelled) return@enqueue
                val message = session.editor.value?.message
                val files = message?.attachments.orEmpty()
                val encoded = (message?.media?.values?.sum() ?: 0) + files.sumOf { it.base64.orEmpty().length }
                val added = withContext(ioDispatcher) { batch.read(files.size, encoded) }
                if (!batch.cancelled && input === session.input) {
                    batch.committing = true
                    save(session, input, files + added)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (!batch.cancelled) input.error = C.attachmentError
            } finally {
                if (input.pending === batch) input.pending = null
            }
        }
    }

    fun removeFile(input: DesktopComposer, id: String) = enqueue { session, _ ->
        if (session.input === input) {
            val files = session.editor.value?.message?.attachments.orEmpty()
            if (files.any { it.id == id }) save(session, input, files.filterNot { it.id == id })
        }
    }

    fun sendDraft(shown: DesktopCodexSnapshot = state.value, confirmed: Boolean = false) {
        val input = shown.input ?: return
        if (input !== state.value.input || input.sending || input.pending != null || input.field.composition != null ||
            shown.codexState.isBlocking || shown.isLoadingConversation || shown.currentConversation?.readOnly != false) return
        input.sending = true
        enqueue { session, backend ->
            try {
                if (session.input !== input) return@enqueue
                if (backend.chatState.value.isBlocking || backend.isLoadingConversation.value) {
                    input.error = C.sendFailed
                    return@enqueue
                }
                val entry = session.editor.value ?: return@enqueue
                val message = entry.message ?: return@enqueue
                if (message.text != input.committed.text || backend.currentConversation.value?.id != entry.id) {
                    input.error = C.sendFailed
                    return@enqueue
                }
                val raw = PromptText.collapse(message.text).trim()
                val command = raw.substringBefore(' ').lowercase()
                if (command in CodexChatBackend.SESSION_COMMANDS) {
                    if (message.attachments.isNotEmpty() || backend.isStreaming.value || session.queue.view.value != null ||
                        entry.local != null || command == "/stop" || command == "/compact" && !confirmed) {
                        input.error = C.commandUnavailable
                        return@enqueue
                    }
                    val fork = if (command == "/fork") backend.forkForComposer(entry.id) else null
                    if (fork == null && !backend.runSessionCommand(entry.id, raw)) {
                        input.error = C.sendFailed
                        return@enqueue
                    }
                    session.edit(entry.id, "", emptyList())
                    input.consumed()
                    if (fork != null) session.select(fork)
                    return@enqueue
                }
                if (session.submit(entry)) input.consumed() else input.error = C.sendFailed
            } finally {
                input.sending = false
            }
        }
    }

    fun stop(shown: DesktopCodexSnapshot = state.value) = selected(shown) { session, backend ->
        val turn = shown.turn ?: return@selected
        if (backend.activeTurn.value == turn) {
            session.queue.finished(backend.kind, turn.chat, stopped = true, userStop = true)
            backend.stopTurn(turn)
        }
    }

    fun regenerate(assistantMessageId: String, shown: DesktopCodexSnapshot = state.value) = selected(shown) { session, backend ->
        val message = shown.messages.firstOrNull { it.id == assistantMessageId && it.role == MessageRole.ASSISTANT }
            ?: return@selected
        if (backend.isStreaming.value || backend.isLoadingConversation.value || session.queue.view.value != null) return@selected
        val id = backend.prepareRetry(message.conversationId, message, session.queue::stageRetry)
        val view = session.queue.view.value
        if (id != null && view != null && view.canSend && view.queue.key.chat == message.conversationId) {
            session.queue.send(view.queue.key, id)
        } else shown.input?.error = C.sendFailed
    }

    /** Fork the history, keeping unsent text and files with their original thread. */
    fun fork(shown: DesktopCodexSnapshot) = selected(shown) { session, backend ->
        if (backend.isStreaming.value || backend.isLoadingConversation.value || session.queue.view.value != null) return@selected
        val fork = backend.forkForComposer(shown.currentConversation?.id ?: return@selected)
        if (fork != null) session.select(fork) else shown.input?.error = C.sendFailed
    }

    fun reuse(shown: DesktopCodexSnapshot, message: ChatMessage) = selected(shown) { session, backend ->
        val input = shown.input ?: return@selected
        if (input.field.text.isNotEmpty() || input.pending != null || session.editor.value?.message != null ||
            message.role != MessageRole.USER || message !in backend.messages.value) return@selected
        val text = PromptText.collapse(message.content)
        if (input.change(TextFieldValue(text, TextRange(text.length))) || text.isEmpty()) {
            save(session, input, message.attachments)
            input.focusRequest++
        }
    }

    /** A queued viewport callback must still belong to the same live session and selected thread. */
    private fun feedCommand(owner: Any, id: String?, action: (CodexChatBackend) -> Unit) = enqueue { _, backend ->
        if (id != null && mutable.value.feedOwner === owner && backend.currentConversation.value?.id == id &&
            !backend.isLoadingConversation.value) action(backend)
    }

    fun loadOlder(owner: Any = state.value.feedOwner, id: String? = state.value.feed.chatId) =
        feedCommand(owner, id) { it.loadOlder() }

    fun trimFeed(owner: Any, id: String) = feedCommand(owner, id) {
        if (!it.isStreaming.value && it.pendingApprovals.value.isEmpty()) it.trimToNewest()
    }

    fun requestToolDetail(toolCall: ToolCall, owner: Any = state.value.feedOwner, id: String? = state.value.feed.chatId) =
        feedCommand(owner, id) { it.requestToolDetail(toolCall) }

    fun retryConnections() {
        val backend = activeBackend
        if (backend != null) {
            backend.retryConnections()
            return
        }
        val gen = activeGeneration ?: return
        val transport = activeTransport ?: return
        open(gen, transport, activeWorkspace)
    }

    fun selectModel(modelId: String) = enqueue { _, backend -> backend.selectModel(modelId) }
    fun confirmProviderSwitch() = enqueue { _, backend -> backend.confirmProviderSwitch() }
    fun cancelProviderSwitch() = enqueue { _, backend -> backend.cancelProviderSwitch() }
    fun startNewChatWithPendingModel() = enqueue { session, backend ->
        val sw = backend.pendingProviderSwitch.value ?: return@enqueue
        backend.cancelProviderSwitch()
        val id = "codex-new-" + UUID.randomUUID()
        val ws = backend.currentConversation.value?.workspaceUri.orEmpty()
        val draft = Conversation(
            id = id,
            title = "New Chat",
            modelId = sw.modelId,
            sessionId = id,
            workspaceUri = ws,
            agent = AgentKind.CODEX,
        )
        session.select(id, draft)
        backend.selectModel(sw.modelId)
    }

    fun selectEffort(effort: String) = enqueue { _, backend -> backend.selectEffort(effort) }
    fun setPermissionMode(mode: String) = enqueue { _, backend -> backend.setPermissionMode(mode) }
    fun setPlanMode(on: Boolean) = enqueue { _, backend -> backend.setPlanMode(on) }
    fun implementPlan(shown: DesktopCodexSnapshot) = selected(shown) { session, backend ->
        if (shown.lastPlan != null && backend.lastPlan.value == shown.lastPlan && !backend.isStreaming.value &&
            session.queue.view.value == null) backend.implementPlan()
    }

    fun approve(key: String, always: Boolean = false, shown: DesktopCodexSnapshot = state.value) =
        selected(shown) { _, backend ->
            val request = shown.pendingApprovals.singleOrNull { it.key == key } ?: return@selected
            backend.approve(key, always, request)
        }

    fun approveRule(key: String, shown: DesktopCodexSnapshot = state.value) = selected(shown) { _, backend ->
        val request = shown.pendingApprovals.singleOrNull { it.key == key } ?: return@selected
        backend.approveRule(key, request)
    }

    fun deny(key: String, feedback: String? = null, shown: DesktopCodexSnapshot = state.value) =
        selected(shown) { _, backend ->
            val request = shown.pendingApprovals.singleOrNull { it.key == key } ?: return@selected
            backend.deny(key, feedback, request)
        }

    fun submitChoices(tool: ToolCall, responses: List<AskQuestionResponseItemDto>?, shown: DesktopCodexSnapshot = state.value) =
        selected(shown) { _, backend ->
            val request = shown.question ?: return@selected
            if (tool.id != CodexTranscript.questionToolId(request.key) ||
                shown.messages.none { tool in it.toolCalls }) return@selected
            if (responses == null) backend.cancelChoices(tool, request) else backend.submitChoices(tool, responses, request)
        }

    /**
     * Reconciles unconfirmed sends against remote history before allowing any resend.
     * Confirmed items are retired; unconfirmed items remain user-paused for explicit action.
     */
    fun reconcileUnconfirmed(shown: DesktopCodexSnapshot = state.value) = selected(shown) { session, backend ->
        if (shown.queueView != session.queue.view.value) return@selected
        val view = session.queue.view.value ?: return@selected
        if (view.queue.paused != QueuePause.UNCONFIRMED) return@selected
        val key = view.queue.key
        val reviewed = view.queue.items
        val threadId = key.chat
        mutable.value = mutable.value.copy(reconciling = true, reconcileMessage = null)
        try {
            if (threadId.startsWith("codex-new-")) {
                backend.refreshThreads()
                session.queue.reconciled(key, reviewed, emptySet())
                session.flush()
                mutable.value = mutable.value.copy(
                    reconciling = false,
                    reconcileMessage = "Thread list refreshed. Review threads before resending.",
                )
                return@selected
            }
            val candidates = reviewed.associate { "agm_${it.id}" to it.id }
            val result = backend.reconcileHistory(threadId, candidates.keys)
            result.onSuccess { matchedClientIds ->
                val delivered = matchedClientIds.mapNotNullTo(HashSet()) { candidates[it] }
                session.queue.reconciled(key, reviewed, delivered)
                session.flush()
                val remaining = reviewed.size - delivered.size
                mutable.value = mutable.value.copy(
                    reconciling = false,
                    reconcileMessage = when {
                        delivered.isNotEmpty() && remaining == 0 -> "Confirmed in remote history. No resend needed."
                        delivered.isNotEmpty() -> "${delivered.size} confirmed in history; $remaining paused for review."
                        else -> "Not found in remote history. Paused for explicit resend or discard."
                    },
                )
            }.onFailure { err ->
                mutable.value = mutable.value.copy(
                    reconciling = false,
                    reconcileMessage = err.message ?: "Could not check remote history.",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(
                reconciling = false,
                reconcileMessage = e.message ?: "Reconciliation failed.",
            )
        }
    }

    private fun queueAction(shown: DesktopCodexSnapshot, action: (DesktopChatSession, QueueView) -> Unit) =
        selected(shown) { session, _ ->
            val view = shown.queueView ?: return@selected
            if (session.queue.view.value != view || view.queue.key.chat != shown.currentConversation?.id) return@selected
            action(session, view)
            session.flush()
        }

    fun sendQueued(itemId: String, shown: DesktopCodexSnapshot = state.value) = queueAction(shown) { session, view ->
        if (view.canSendNow) session.queue.send(view.queue.key, itemId, confirmedTurn = view.turn)
    }

    fun discardQueued(itemId: String, shown: DesktopCodexSnapshot = state.value) = queueAction(shown) { session, view ->
        session.queue.remove(view.queue.key, itemId)
    }

    fun editQueued(shown: DesktopCodexSnapshot, id: String, text: String) = queueAction(shown) { session, view ->
        if (PromptText.collapse(text).trim().substringBefore(' ').lowercase() in CodexChatBackend.SESSION_COMMANDS) {
            shown.input?.error = C.commandUnavailable
        } else if (view.queue.paused != QueuePause.UNCONFIRMED && !session.queue.edit(view.queue.key, id, text)) {
            shown.input?.error = C.draftLimit
        }
    }

    fun pauseQueue(shown: DesktopCodexSnapshot, pause: Boolean) = queueAction(shown) { session, view ->
        if (view.queue.paused != QueuePause.UNCONFIRMED) session.queue.pause(view.queue.key, pause)
    }

    internal suspend fun flushPrefs(): Boolean = activePrefs?.flush() ?: true

    internal suspend fun flushSession() {
        val done = CompletableDeferred<Unit>()
        val ch = commands ?: return
        if (!ch.trySend {
            try {
                activeSession?.flush()
            } finally {
                done.complete(Unit)
            }
        }.isSuccess) return
        val handle = runJob?.invokeOnCompletion { done.complete(Unit) }
        try {
            done.await()
        } finally {
            handle?.dispose()
        }
    }
}
