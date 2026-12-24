package ai.antigem.ui.donate

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.PetPreview
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.rememberPetPreviewController
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The ask's host: nothing at all while donate is off ([Donate.enabled]) or the ask is over (answered, or asked the last
 * time). Otherwise [ReplyWatcher] waits for a reply to finish and opens the ask when [Donate] says it is due.
 */
@Composable
fun DonateAskHost(prefs: AuthPreferences, working: StateFlow<Boolean>) {
    if (!Donate.enabled) return
    val app = LocalContext.current.applicationContext
    var watching by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    // whether the ask may still come: read off the main thread at start, and again each time the ask closes
    LaunchedEffect(open) {
        if (!open) watching = withContext(Dispatchers.IO) { Donate.stillAsking(app) }
    }
    if (watching && !open) ReplyWatcher(working, onDue = { open = true })
    if (open) DonateAskSheet(prefs, onClosed = { open = false })
}

/**
 * Watches for an agent reply to finish ([working] going from true to false) and calls [onDue] a moment later when the
 * ask is due: only while the app is in front, quiet (no start-up notice open or waiting) and the keyboard is down.
 * Only composed while the ask may still come, so the keyboard is not followed otherwise.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyWatcher(working: StateFlow<Boolean>, onDue: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val imeOpen by rememberUpdatedState(WindowInsets.isImeVisible)
    val due by rememberUpdatedState(onDue)
    LaunchedEffect(Unit) {
        var was = working.value
        working.collectLatest { now ->
            val finished = was && !now
            was = now
            if (!finished) return@collectLatest
            if (!withContext(Dispatchers.IO) { Donate.replyFinished(app) }) return@collectLatest
            // the reply settles on screen first
            delay(2_500)
            val calm = !working.value && !imeOpen && ai.antigem.ui.onboarding.StartupGate.quiet.value &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!calm) return@collectLatest
            withContext(Dispatchers.IO) { Donate.asked(app) }
            due()
        }
    }
}

private enum class Step { ASK, LOVE, THANKS, LATER, BROKE, MEH }

/**
 * The ask: the user's pet peeks over a bottom sheet. "Is AntiGem being good to you?" → only "Love it" goes on to the
 * donate step; the other answers are thanked and never asked again. Only its buttons close it (no Back, no tap outside).
 */
@Composable
private fun DonateAskSheet(prefs: AuthPreferences, onClosed: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val pet = rememberPetPreviewController()
    var step by rememberSaveable { mutableStateOf(Step.ASK) }
    var hearts by remember { mutableIntStateOf(0) }
    var rain by remember { mutableIntStateOf(0) }
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { shown.targetState = false }
    val answered = { scope.launch(Dispatchers.IO) { Donate.answered(app) } }

    LaunchedEffect(shown.isIdle, shown.targetState) {
        if (shown.isIdle && !shown.targetState) onClosed()
    }
    // donated: the momos rain once the user is back from the donate page
    LaunchedEffect(step) {
        if (step != Step.THANKS) return@LaunchedEffect
        withTimeoutOrNull(1_500) { lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.RESUMED) } }
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        delay(300)
        rain++
        pet.dance()
    }

    // it can appear while the user is tapping something: a tap outside or Back must not close it by accident, only
    // its own buttons do (every step has one)
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(800); ready = true }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = false, dismissOnClickOutside = false
        )
    ) {
        // our own scrim fades in and out with the sheet (the window's dim would just pop)
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val scrim by animateFloatAsState(if (shown.targetState) 0.55f else 0f, tween(280), label = "scrim")
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrim)),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visibleState = shown,
                enter = slideInVertically(spring(dampingRatio = 0.72f, stiffness = 260f)) { it } + fadeIn(tween(160)),
                exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(200))
            ) {
                Box(
                    Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        // its buttons ignore taps while it slides in (a tap meant for the chat must not answer it)
                        .then(if (ready) Modifier else Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        })
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(top = 62.dp).fillMaxWidth()
                    ) {
                        Column(
                            Modifier
                                .navigationBarsPadding()
                                .padding(start = 22.dp, end = 22.dp, top = 54.dp, bottom = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AnimatedContent(
                                targetState = step,
                                transitionSpec = {
                                    (fadeIn(tween(220, delayMillis = 80)) + slideInVertically(tween(280)) { it / 8 }) togetherWith
                                        fadeOut(tween(100)) using SizeTransform(clip = false)
                                },
                                label = "donateStep"
                            ) { s ->
                                StepContent(
                                    step = s,
                                    onLove = {
                                        hearts++
                                        pet.celebrate()
                                        scope.launch { delay(650); step = Step.LOVE }
                                    },
                                    onMeh = { answered(); step = Step.MEH },
                                    onDonate = {
                                        answered()
                                        Donate.open(context, Donate.links.first().url)
                                        step = Step.THANKS
                                    },
                                    onLater = { pet.wave(); step = Step.LATER },
                                    onBroke = { answered(); pet.dance(); step = Step.BROKE },
                                    onShare = { Donate.shareApp(context); close() },
                                    onClose = close
                                )
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.TopCenter)) { AskPet(prefs, pet) }
                    EmojiBurst(hearts, "❤️", Modifier.align(Alignment.Center))
                }
            }
            EmojiRain(rain, Modifier.fillMaxSize())
        }
    }
}

/** The user's own pet (or a steaming momo when pets are off), peeking over the top of the sheet. */
@Composable
private fun AskPet(prefs: AuthPreferences, pet: ai.antigem.ui.components.PetPreviewController) {
    val petOn by prefs.isGemmyEnabled.collectAsState(initial = null)
    val petJson by prefs.petSettingsJson.collectAsState(initial = null)
    val json = petJson
    when {
        petOn == true && json != null -> {
            val s = remember(json) { PetSettings.fromJson(json) }
            if (s.kind == PetKind.PACK && s.packId.isNotEmpty()) {
                PetPreview(
                    PetKind.PACK, zoom = 1.1f, controller = pet, showBubble = false,
                    packId = s.packId, packLook = s.packLook(), workAnim = s.workAnim
                )
            } else {
                PetPreview(s.kind, s.look(), zoom = 1.1f, controller = pet, showBubble = false)
            }
        }
        petOn == false -> Box(Modifier.padding(top = 14.dp)) { SteamingMomo(76.dp) }
        else -> Spacer(Modifier.height(106.dp))
    }
}

@Composable
private fun StepContent(
    step: Step,
    onLove: () -> Unit,
    onMeh: () -> Unit,
    onDonate: () -> Unit,
    onLater: () -> Unit,
    onBroke: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val T = L.donate.ask
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (step) {
            Step.ASK -> {
                Title(T.quickQuestion)
                Body(T.isItGood)
                GradientButton(T.loveIt, onClick = onLove)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton(T.itsOkay, Modifier.weight(1f), onMeh)
                    SoftButton(T.notReally, Modifier.weight(1f), onMeh)
                }
            }
            Step.LOVE -> {
                Title(T.madeOurDay)
                Body(T.pitch)
                GradientButton(T.buyMomo, onClick = onDonate)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton(T.maybeLater, Modifier.weight(1f), onLater)
                    SoftButton(T.brokeToo, Modifier.weight(1f), onBroke)
                }
            }
            Step.THANKS -> {
                Title(T.legend)
                Body(T.legendText)
                SoftButton(T.backToWork, Modifier.fillMaxWidth(), onClose)
            }
            Step.LATER -> {
                Title(T.noPressure)
                Body(T.noPressureText)
                SoftButton(T.deal, Modifier.fillMaxWidth(), onClose)
            }
            Step.BROKE -> {
                Title(T.sameHere)
                Body(T.sameHereText)
                GradientButton(T.tellFriend, onClick = onShare)
                SoftButton(L.common.close, Modifier.fillMaxWidth(), onClose)
            }
            Step.MEH -> {
                Title(T.fair)
                Body(T.fairText)
                SoftButton(L.common.close, Modifier.fillMaxWidth(), onClose)
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text, fontSize = 14.5.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}
