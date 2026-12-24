package ai.antigem.ui.bubble

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import ai.antigem.SafeComponentActivity
import ai.antigem.ui.navigation.*
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import ai.antigem.ui.components.hiddenWhileOffscreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ai.antigem.AppViewMode
import ai.antigem.MainActivity
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.homescreen.HomeLinks
import ai.antigem.data.service.AntiGemService
import ai.antigem.data.service.BackgroundRecovery
import ai.antigem.theme.GeminiTheme
import ai.antigem.theme.isSystemInDarkThemeRobust
import ai.antigem.ui.browser.BrowserScreen
import ai.antigem.ui.chat.ChatScreen
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.chat.ChatViewModelHolder
import ai.antigem.ui.components.LocalTerminalContent
import ai.antigem.ui.components.pet.PetFloating
import ai.antigem.ui.ide.IdeScreen

class FloatingChatActivity : SafeComponentActivity() {

    private val chatViewModel: ChatViewModel by lazy { ChatViewModelHolder.get(application) }

    /** The app text size this window started with (Settings → Appearance → App text size), and the saved one then. */
    private var chatLink by mutableStateOf<ChatTarget?>(null)
    private var appFontScale = 1f
    private var appFontScaleSaved = 1f

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        appFontScaleSaved = ai.antigem.theme.AppFontScale.read(newBase)
        appFontScale = ai.antigem.theme.AppFontScale.applyTo(this, newBase)
    }

    override fun onResume() {
        super.onResume()
        // the app text size was changed in the full app's Settings: start again with it
        if (ai.antigem.theme.AppFontScale.read(this) != appFontScaleSaved) recreate()
    }

    override fun onStart() {
        super.onStart()
        ai.antigem.data.local.LocalServerManager.onChatVisible(applicationContext)
        AntiGemService.startForChatScreen(this)
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BackgroundRecovery.onUserOpened(this)
        IdeDaemonManager.init(this)
        if (savedInstanceState == null) openRequestedChat(intent)
        PetFloating.attach(this, chatViewModel)
        enableEdgeToEdge()
        overridePendingTransition(0, 0)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))

        // Android 7-8 focus the first focusable view on their own, which inside Compose is the first text field (the
        // Browser's address bar opens its search panel by itself). The content frame takes that focus instead (see MainActivity).
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            findViewById<android.view.View>(android.R.id.content).isFocusableInTouchMode = true
        }

        setContent {
            val initialThemeMode = remember { chatViewModel.authPreferences.getThemeModeSync() }
            val themeMode by chatViewModel.themeMode.collectAsState(initial = initialThemeMode)
            val isSystemDark = isSystemInDarkThemeRobust()
            val useDarkTheme = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> isSystemDark
            }

            // TalkBack on: small buttons get a 48dp touch target (LocalTalkBackOn; nothing changes while it's off)
            val talkBackOnRoot = ai.antigem.ui.components.rememberTalkBackOn()
            // chat messages divide the app text size out again (Settings → Appearance; see AppFontScale)
            androidx.compose.runtime.CompositionLocalProvider(
                ai.antigem.theme.LocalAppFontScale provides appFontScale,
                ai.antigem.ui.components.LocalTalkBackOn provides talkBackOnRoot
            ) {
            GeminiTheme(darkTheme = useDarkTheme) {
                FloatingChatWindow(
                    viewModel = chatViewModel,
                    chatLink = chatLink,
                    consumed = { if (chatLink == it) chatLink = null },
                    onOpenFullApp = {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        startActivity(intent)
                        finish()
                        overridePendingTransition(0, 0)
                    },
                    onMinimize = {
                        finish()
                    }
                )
            }
            }
        }
        // Guards Android's copy/paste bar bug (crash in LocalFloatingToolbarPopup), see SafeActionModeLayout
        ai.antigem.ui.components.SafeActionModeLayout.wrapContent(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequestedChat(intent)
    }

    private fun openRequestedChat(intent: Intent) {
        val target = HomeLinks.parse(intent.data) as? HomeLinks.Target.Chat ?: return
        chatLink = ChatTarget(target.id, target.agent)
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FloatingChatWindow(
    viewModel: ChatViewModel,
    chatLink: ChatTarget? = null,
    consumed: (ChatTarget) -> Unit = {},
    onOpenFullApp: () -> Unit,
    onMinimize: () -> Unit
) {
    val history = rememberWindowHistory(AppViewMode.CHAT, floating = true)
    val nav = rememberWindowNavigation(history, viewModel, onRoot = onMinimize)
    LaunchedEffect(chatLink) {
        if (chatLink != null) {
            nav.openChatLink(chatLink)
            consumed(chatLink)
        }
    }
    val currentViewMode = history.pane
    val visibleMode = history.activeMode
    val visitId = nav.visitId
    var hasEverOpenedTerminal by rememberSaveable { mutableStateOf(false) }

    if (currentViewMode == AppViewMode.TERMINAL) {
        hasEverOpenedTerminal = true
    }

    val density = LocalDensity.current
    var historyOpen by remember { mutableStateOf(false) }
    val inHistory = visibleMode == AppViewMode.CHAT && historyOpen
    // The outer card consumes the IME before it reaches the sidebar. Follow the keyboard
    // for history, and keep the instant target inset for the chat editor.
    val imeInsets = if (visibleMode == AppViewMode.CHAT && !inHistory) WindowInsets.imeAnimationTarget else WindowInsets.ime
    val navInsets = WindowInsets.navigationBars
    val isKeyboardOpen by remember(imeInsets, navInsets, density, inHistory) {
        derivedStateOf { !inHistory && imeInsets.getBottom(density) > navInsets.getBottom(density) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onMinimize() }
            )
            .statusBarsPadding()
            .windowInsetsPadding(imeInsets)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = 8.dp,
                    bottom = if (isKeyboardOpen) 0.dp else 16.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = if (isKeyboardOpen) {
                    Modifier
                        .fillMaxWidth(0.98f)
                        .weight(1f)
                } else {
                    Modifier
                        .fillMaxWidth(0.98f)
                        .fillMaxHeight(0.92f)
                }
            ) {
                // Multitasking Floating Window Card
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {} // Consume clicks inside card
                        ),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 0.dp,
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    WindowContent(nav, viewModel, covered = false) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Persistent Floating Chat Screen
                        PaneBox(visibleMode == AppViewMode.CHAT,
                            modifier = Modifier
                                .fillMaxSize()
                                .paneLayer(nav, AppViewMode.CHAT)
                                // hidden: out of TalkBack's and the keyboard's reach (draws the same)
                                .hiddenWhileOffscreen(visibleMode == AppViewMode.CHAT)
                        ) {
                            ChatScreen(
                                viewModel = viewModel,
                                isInFloatingWindow = true,
                                onHistoryOpenChanged = { historyOpen = it },
                                windowVisible = visibleMode == AppViewMode.CHAT,
                                onOpenFullScreen = onOpenFullApp,
                                onMinimizeWindow = onMinimize,
                                onNavigateToIde = { nav.open(AppViewMode.IDE) },
                                onNavigateToTerminal = { nav.open(AppViewMode.TERMINAL) },
                                onNavigateToBrowser = { nav.open(AppViewMode.BROWSER) }
                            )
                        }

                        // Persistent Floating IDE Screen
                        PaneBox(visibleMode == AppViewMode.IDE,
                            modifier = Modifier
                                .fillMaxSize()
                                .paneLayer(nav, AppViewMode.IDE)
                                // hidden: out of TalkBack's and the keyboard's reach (draws the same)
                                .hiddenWhileOffscreen(visibleMode == AppViewMode.IDE)
                        ) {
                            IdeScreen(
                                viewModel = viewModel,
                                isVisible = visibleMode == AppViewMode.IDE,
                                onExecuteRunCommand = { cmd ->
                                    // Connect with terminal / chat execution
                                },
                                onNavigateToTerminal = { nav.open(AppViewMode.TERMINAL) },
                                onNavigateToBrowser = { nav.open(AppViewMode.BROWSER) }
                            )
                        }

                        // Persistent Floating Terminal Screen
                        PaneBox(visibleMode == AppViewMode.TERMINAL,
                            modifier = Modifier
                                .fillMaxSize()
                                .paneLayer(nav, AppViewMode.TERMINAL)
                                // hidden: out of TalkBack's and the keyboard's reach (draws the same)
                                .hiddenWhileOffscreen(visibleMode == AppViewMode.TERMINAL)
                        ) {
                            val terminalSessions by ai.antigem.data.local.LocalTerminalManager.sessions.collectAsState()
                            if (currentViewMode == AppViewMode.TERMINAL || (hasEverOpenedTerminal && terminalSessions.isNotEmpty())) {
                                LocalTerminalContent(
                                    onClose = { if (history.activeMode == AppViewMode.TERMINAL) nav.back(visitId) },
                                    isVisible = visibleMode == AppViewMode.TERMINAL
                                )
                            }
                        }

                        // Persistent Floating Browser Screen
                        PaneBox(visibleMode == AppViewMode.BROWSER,
                            modifier = Modifier
                                .fillMaxSize()
                                .paneLayer(nav, AppViewMode.BROWSER)
                                // hidden: out of TalkBack's and the keyboard's reach (draws the same)
                                .hiddenWhileOffscreen(visibleMode == AppViewMode.BROWSER)
                        ) {
                            BrowserScreen(
                                isVisible = visibleMode == AppViewMode.BROWSER,
                                onClose = { if (history.activeMode == AppViewMode.BROWSER) nav.back(visitId) }
                            )
                        }
                        WindowSettingsLayer(viewModel, covered = false)
                    }
                    }
                }
            }
        }
    }
}
