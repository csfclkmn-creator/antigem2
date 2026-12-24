package ai.antigem.ui.onboarding

import ai.antigem.BuildConfig
import ai.antigem.i18n.L
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.ui.components.ChatSurface
import ai.antigem.ui.components.chatGlass
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.random.Random

private const val STABLE_VERSION = "2.0.9"
private const val STABLE_URL = "https://github.com/antigem/antigem/releases/tag/v$STABLE_VERSION"

/** Shown before MainActivity creates the chat model or resumes an incomplete setup. */
@Composable
internal fun AlphaPreviewScreen(onConfirmed: () -> Unit) {
    val context = LocalContext.current
    var showChallenge by rememberSaveable { mutableStateOf(false) }
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    EtaSurface(LocalChatScheme.current) {
        val colors = MaterialTheme.colorScheme
        SetupBody(
            modifier = Modifier.background(colors.surface).safeDrawingPadding(),
            centerContent = true,
            bottom = {
                SetupPrimaryButton(
                    L.onboarding.alpha.download(STABLE_VERSION),
                    onClick = {
                        linkFailed = runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(STABLE_URL)))
                        }.isFailure
                    },
                    icon = Icons.AutoMirrored.Outlined.OpenInNew
                )
                SetupTextButton(L.onboarding.alpha.proceed, onClick = { showChallenge = true })
            }
        ) {
            HeroIcon(Icons.Outlined.Science, colors.primary)
            Spacer(Modifier.height(16.dp))
            Text(
                L.onboarding.alpha.title, Modifier.semantics { heading() }.staggerIn(0),
                fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                color = colors.onSurface, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                L.onboarding.alpha.warning, Modifier.staggerIn(1),
                fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.fillMaxWidth().staggerIn(2).chatGlass(SetupShape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FeatureRow(Icons.Outlined.Layers, L.onboarding.alpha.separateTitle,
                    L.onboarding.alpha.separateBody(BuildConfig.APPLICATION_ID))
                FeatureRow(Icons.Outlined.Verified, L.onboarding.alpha.stableTitle, L.onboarding.alpha.stableBody)
            }
            if (linkFailed) {
                Spacer(Modifier.height(12.dp))
                SelectionContainer {
                    Text(
                        L.chat.linkOpener.couldNotOpenExternal + "\n" + STABLE_URL,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.error, textAlign = TextAlign.Center
                    )
                }
            }
        }
        if (showChallenge) {
            AlphaChallengeDialog(onDismiss = { showChallenge = false }, onConfirmed = onConfirmed)
        }
    }
}

@Composable
private fun AlphaChallengeDialog(onDismiss: () -> Unit, onConfirmed: () -> Unit) {
    // A deliberate opt-in, not authentication. Compute the same loop locally without executing input.
    val seed = rememberSaveable { Random.nextInt(12, 100) }
    val code = "n = $seed\nfor i in range(1, 5):\n    n = n * 2 + i\nprint(n)"
    val expected = (1 until 5).fold(seed) { n, i -> n * 2 + i }.toString()
    var answer by rememberSaveable { mutableStateOf("") }
    var incorrect by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    fun submit() {
        if (answer == expected) {
            confirmHaptic(view)
            onConfirmed()
        } else {
            incorrect = true
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier.padding(18.dp).widthIn(max = 420.dp).fillMaxWidth()
                .chatGlass(RoundedCornerShape(24.dp), ChatSurface.MENU)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                L.onboarding.alpha.challengeTitle, Modifier.semantics { heading() },
                fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface
            )
            Text(L.onboarding.alpha.challengeHint, fontSize = 14.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant)
            SelectionContainer {
                Text(
                    code,
                    Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp))
                        .horizontalScroll(rememberScrollState()).padding(14.dp),
                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 22.sp,
                        textDirection = TextDirection.Ltr, textAlign = TextAlign.Left),
                    color = colors.onSurface
                )
            }
            OutlinedTextField(
                value = answer,
                onValueChange = {
                    answer = it.trim().take(10)
                    incorrect = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(L.onboarding.alpha.password) },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                isError = incorrect,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() })
            )
            if (incorrect) {
                Text(
                    L.onboarding.alpha.incorrect, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontSize = 13.sp, lineHeight = 18.sp, color = colors.error
                )
            }
            SetupPrimaryButton(L.onboarding.alpha.confirm, onClick = { submit() }, enabled = answer.isNotEmpty())
            SetupTextButton(L.common.cancel, onClick = onDismiss)
        }
    }
}
