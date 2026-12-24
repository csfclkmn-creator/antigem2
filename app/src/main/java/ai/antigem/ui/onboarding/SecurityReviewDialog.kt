package ai.antigem.ui.onboarding

import ai.antigem.i18n.L
import ai.antigem.ui.components.chatGlass
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val SAFETY_GUIDE_URL = "https://github.com/antigem/antigem/blob/main/docs/safety.md"

private data class SecurityOption(
    val text: String,
    val isCorrect: Boolean
)

private data class SecurityQuestion(
    val topic: String,
    val question: String,
    val options: List<SecurityOption>
)

/**
 * The quiz, built on every read so the texts follow a language switch. Options are listed with the right one first
 * (A); the screen always shows them shuffled. Keep the three options of a question about the same length in English,
 * so the longest or most careful-sounding one is not a giveaway.
 */
private val securityQuestions: List<SecurityQuestion>
    get() {
        val t = L.onboarding.securityReview
        return listOf(
            SecurityQuestion(
                topic = t.q1Topic,
                question = t.q1Question,
                options = listOf(
                    SecurityOption(t.q1OptionA, isCorrect = true),
                    SecurityOption(t.q1OptionB, isCorrect = false),
                    SecurityOption(t.q1OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q2Topic,
                question = t.q2Question,
                options = listOf(
                    SecurityOption(t.q2OptionA, isCorrect = true),
                    SecurityOption(t.q2OptionB, isCorrect = false),
                    SecurityOption(t.q2OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q3Topic,
                question = t.q3Question,
                options = listOf(
                    SecurityOption(t.q3OptionA, isCorrect = true),
                    SecurityOption(t.q3OptionB, isCorrect = false),
                    SecurityOption(t.q3OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q4Topic,
                question = t.q4Question,
                options = listOf(
                    SecurityOption(t.q4OptionA, isCorrect = true),
                    SecurityOption(t.q4OptionB, isCorrect = false),
                    SecurityOption(t.q4OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q5Topic,
                question = t.q5Question,
                options = listOf(
                    SecurityOption(t.q5OptionA, isCorrect = true),
                    SecurityOption(t.q5OptionB, isCorrect = false),
                    SecurityOption(t.q5OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q6Topic,
                question = t.q6Question,
                options = listOf(
                    SecurityOption(t.q6OptionA, isCorrect = true),
                    SecurityOption(t.q6OptionB, isCorrect = false),
                    SecurityOption(t.q6OptionC, isCorrect = false)
                )
            ),
            SecurityQuestion(
                topic = t.q7Topic,
                question = t.q7Question,
                options = listOf(
                    SecurityOption(t.q7OptionA, isCorrect = true),
                    SecurityOption(t.q7OptionB, isCorrect = false),
                    SecurityOption(t.q7OptionC, isCorrect = false)
                )
            )
        )
    }

/** A fresh random order of the options of every question (indexes into [SecurityQuestion.options]). */
private fun shuffledOptionOrder(questions: List<SecurityQuestion>): List<List<Int>> =
    questions.map { it.options.indices.shuffled() }

private sealed interface SecurityReviewStage {
    data object Intro : SecurityReviewStage
    data class Quiz(val attempt: Int, val index: Int) : SecurityReviewStage
    data class Result(val wrongCount: Int, val total: Int) : SecurityReviewStage
}

/**
 * Full-screen, non-dismissible security review for people who used the app before it existed (the first setup has it
 * as its own step, see [SecurityReviewFlow]). Only calls [onComplete] when the user passes every question or
 * explicitly confirms skipping security. If the app is closed before that, it stays uncompleted and starts again
 * from the intro next launch.
 */
@Composable
fun SecurityReviewDialog(
    onComplete: () -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SecurityReviewFlow(continueLabel = L.onboarding.securityReview.continueToApp, onComplete = { onComplete() })
            }
        }
    }
}

/**
 * The security review itself: the intro, the 7 questions (options shuffled on every attempt), the result. [onComplete]
 * gets true when every answer was right, false when the user confirmed going on without (the confirmation slides up
 * on this same screen). [onBackFromIntro]: what Back does on the intro (null: nothing, Back can't skip the review);
 * during the quiz and on the result Back does nothing. [onIntroShown] tells whether the intro is on screen.
 */
@Composable
fun SecurityReviewFlow(
    continueLabel: String,
    onComplete: (passed: Boolean) -> Unit,
    onBackFromIntro: (() -> Unit)? = null,
    onIntroShown: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val questions = securityQuestions
    var stage by remember { mutableStateOf<SecurityReviewStage>(SecurityReviewStage.Intro) }
    var attempt by remember { mutableIntStateOf(0) }
    // a new order for every attempt (set in startQuiz); kept as indexes so the texts can follow a language switch
    var optionOrder by remember { mutableStateOf(shuffledOptionOrder(questions)) }
    var selectedOptionIdx by remember { mutableStateOf<Int?>(null) }
    var wrongCount by remember { mutableIntStateOf(0) }
    var showNeglectConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(stage is SecurityReviewStage.Intro) { onIntroShown(stage is SecurityReviewStage.Intro) }

    val openSafetyGuide: () -> Unit = {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(SAFETY_GUIDE_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val startQuiz: () -> Unit = {
        attempt += 1
        optionOrder = shuffledOptionOrder(questions)
        selectedOptionIdx = null
        wrongCount = 0
        stage = SecurityReviewStage.Quiz(attempt = attempt, index = 0)
    }

    // Back: closes the confirmation; on the intro it goes where the caller says; it never skips the review
    BackHandler(enabled = true) {
        when {
            showNeglectConfirm -> showNeglectConfirm = false
            stage is SecurityReviewStage.Intro -> onBackFromIntro?.invoke()
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (slideInHorizontally(
                    animationSpec = tween(320, easing = FastOutSlowInEasing),
                    initialOffsetX = { direction * it / 3 }
                ) + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        targetOffsetX = { -direction * it / 3 }
                    ) + fadeOut(tween(200)))
            },
            label = "security_review_stage"
        ) { currentStage ->
            when (currentStage) {
                SecurityReviewStage.Intro -> {
                    SecurityIntroContent(
                        questionCount = questions.size,
                        onStartQuiz = startQuiz,
                        onSkipRequested = { showNeglectConfirm = true }
                    )
                }

                is SecurityReviewStage.Quiz -> {
                    val idx = currentStage.index
                    val q = questions[idx]
                    val options = optionOrder[idx].map { q.options[it] }
                    SecurityQuestionContent(
                        index = idx,
                        total = questions.size,
                        accent = accent,
                        question = q,
                        options = options,
                        selectedOptionIdx = selectedOptionIdx,
                        onSelectOption = { selectedOptionIdx = it },
                        onNext = {
                            val chosen = selectedOptionIdx ?: return@SecurityQuestionContent
                            val isRight = options[chosen].isCorrect
                            val nextWrong = if (isRight) wrongCount else wrongCount + 1
                            wrongCount = nextWrong
                            selectedOptionIdx = null
                            if (idx + 1 < questions.size) {
                                stage = SecurityReviewStage.Quiz(attempt = currentStage.attempt, index = idx + 1)
                            } else {
                                stage = SecurityReviewStage.Result(
                                    wrongCount = nextWrong,
                                    total = questions.size
                                )
                            }
                        }
                    )
                }

                is SecurityReviewStage.Result -> {
                    SecurityResultContent(
                        wrongCount = currentStage.wrongCount,
                        total = currentStage.total,
                        continueLabel = continueLabel,
                        onContinuePassed = { onComplete(true) },
                        onLearnMore = openSafetyGuide,
                        onRetake = startQuiz,
                        onIgnoreRequested = { showNeglectConfirm = true }
                    )
                }
            }
        }

        // "Proceed without the check?": a sheet over this screen (no second window on top)
        AnimatedVisibility(visible = showNeglectConfirm, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showNeglectConfirm = false }
            )
        }
        AnimatedVisibility(
            visible = showNeglectConfirm,
            enter = slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .widthIn(max = SetupMaxWidth)
                    .fillMaxWidth()
                    // taps on the sheet stay on it
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                    )
                    Spacer(Modifier.height(16.dp))
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = QuotaRed, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = L.onboarding.securityReview.skipConfirmTitle,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = L.onboarding.securityReview.skipConfirmText,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.height(18.dp))
                    SetupPrimaryButton(L.onboarding.securityReview.goBack, { showNeglectConfirm = false })
                    Spacer(Modifier.height(8.dp))
                    SetupTextButton(L.onboarding.securityReview.proceedAnyway, {
                        showNeglectConfirm = false
                        onComplete(false)
                    })
                }
            }
        }
    }
}

@Composable
private fun SecurityIntroContent(
    questionCount: Int,
    onStartQuiz: () -> Unit,
    onSkipRequested: () -> Unit
) {
    val copy = L.onboarding.securityReview
    SetupPage(
        icon = Icons.Outlined.Shield,
        title = copy.title,
        subtitle = copy.introLead,
        bottom = {
            SetupPrimaryButton(copy.startQuiz, onStartQuiz, icon = Icons.AutoMirrored.Filled.ArrowForward)
            SetupTextButton(copy.skipReview, onSkipRequested, Modifier.fillMaxWidth())
        }
    ) {
        SetupCard(Modifier.staggerIn(2)) {
            Text(copy.introBody(questionCount), fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(18.dp))
            Text(copy.coversTitle, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Text(copy.coversList, fontSize = 14.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f))
        }
    }
}

@Composable
private fun SecurityQuestionContent(
    index: Int,
    total: Int,
    accent: Color,
    question: SecurityQuestion,
    options: List<SecurityOption>,
    selectedOptionIdx: Int?,
    onSelectOption: (Int) -> Unit,
    onNext: () -> Unit
) {
    SetupBody(
        bottom = {
            SetupPrimaryButton(
                text = if (index == total - 1) L.onboarding.securityReview.seeResults else L.onboarding.securityReview.nextQuestion,
                onClick = onNext,
                enabled = selectedOptionIdx != null,
                icon = Icons.AutoMirrored.Filled.ArrowForward
            )
        }
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = L.onboarding.securityReview.questionProgress(index + 1, total),
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Surface(
                    modifier = Modifier.weight(1f, fill = false),
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = question.topic,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = question.question,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 27.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(20.dp))

            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                options.forEachIndexed { optionIdx, option ->
                    val selected = selectedOptionIdx == optionIdx
                    val highlight = if (selected) Modifier.background(accent.copy(alpha = .10f), SetupShape)
                        .border(1.5.dp, accent, SetupShape) else Modifier
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .chatGlass(SetupShape)
                            .then(highlight)
                            // the whole row is one radio item for TalkBack ("selected, radio button"), the radio only draws
                            .selectable(selected = selected, role = Role.RadioButton) { onSelectOption(optionIdx) }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = accent,
                                unselectedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.size(22.dp).padding(top = 2.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = option.text,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }

    }
}

@Composable
private fun SecurityResultContent(
    wrongCount: Int,
    total: Int,
    continueLabel: String,
    onContinuePassed: () -> Unit,
    onLearnMore: () -> Unit,
    onRetake: () -> Unit,
    onIgnoreRequested: () -> Unit
) {
    val passed = wrongCount == 0
    val correctCount = total - wrongCount
    val accent = if (passed) QuotaGreen else QuotaRed

    val copy = L.onboarding.securityReview
    SetupPage(
        icon = if (passed) Icons.Outlined.VerifiedUser else Icons.Outlined.GppBad,
        tint = accent,
        title = if (passed) copy.passedTitle else copy.failedTitle,
        subtitle = null,
        bottom = {
            if (passed) {
                SetupPrimaryButton(continueLabel, onContinuePassed)
                SetupTextButton(copy.readGuide, onLearnMore, Modifier.fillMaxWidth())
            } else {
                SetupPrimaryButton(copy.learnSecurity, onLearnMore, icon = Icons.AutoMirrored.Outlined.MenuBook)
                SetupTextButton(copy.retakeQuiz, onRetake, icon = Icons.Outlined.Refresh)
                SetupTextButton(copy.ignoreWarning, onIgnoreRequested, Modifier.fillMaxWidth())
            }
        }
    ) {
        SetupCard(Modifier.staggerIn(2), tint = accent) {
            Text(
                if (passed) copy.scorePassed(correctCount, total) else copy.scoreFailed(wrongCount, correctCount, total),
                fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (passed) copy.passedBody else copy.failedBody(wrongCount, total),
                fontSize = 15.sp, lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .82f)
            )
        }
    }
}
