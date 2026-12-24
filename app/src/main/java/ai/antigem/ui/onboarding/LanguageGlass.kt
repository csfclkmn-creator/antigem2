// Page capsule and overlay source adapted from Mangi-11/Eta 0fbbd4b,
// components/AgentModelPicker.kt and GlassBackdrop.kt (GPL-3.0).
package ai.antigem.ui.onboarding

import ai.antigem.i18n.L
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.components.ChatBackdrop
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun WelcomeLanguageButton(page: ChatBackdrop?, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = "${L.common.language}, $label"
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.CenterEnd) {
        Row(
            Modifier.setupGlass(20, page)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .heightIn(min = 40.dp).padding(start = 13.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(Icons.Outlined.Language, null, Modifier.size(20.dp), tint = colors.onSurface)
            Text(
                label, Modifier.weight(1f, fill = false).clearAndSetSemantics { },
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurface
            )
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(20.dp), tint = colors.onSurface.copy(alpha = .76f))
        }
    }
}

@Composable
internal fun LanguagePickerSheet(
    visibility: MutableTransitionState<Boolean>,
    scene: ChatBackdrop?,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = visibility.targetState, onBack = onDismiss)
    AnimatedVisibility(
        visibleState = visibility, modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(180)), exit = fadeOut(tween(210))
    ) {
        val colors = MaterialTheme.colorScheme
        val title = L.onboarding.languagePicker.title
        val density = LocalDensity.current
        val threshold = with(density) { 72.dp.toPx() }
        var drag by remember { mutableFloatStateOf(0f) }
        val offset by animateFloatAsState(
            drag, if (drag == 0f) spring(dampingRatio = 1f, stiffness = 500f) else snap(),
            label = "languageSheetDrag"
        )
        val handle = rememberDraggableState { dy -> drag = (drag + dy).coerceAtLeast(0f) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isAppInDarkTheme()) .40f else .22f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .clearAndSetSemantics { })
        val slide = Modifier.animateEnterExit(
            enter = slideInVertically(tween(360, easing = EnterEasing)) { it },
            exit = slideOutVertically(tween(210, easing = ExitEasing)) { it }
        )
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val compact = maxHeight < 480.dp * density.fontScale
            val limit = if (compact) maxHeight else (maxHeight * .78f).coerceAtMost(700.dp)
            Column(
                Modifier.widthIn(max = SetupMaxWidth).fillMaxWidth().heightIn(max = limit)
                    .then(slide)
                    .offset { IntOffset(0, offset.roundToInt()) }
                    .setupGlass(32, scene)
                    .background(colors.surfaceContainer.copy(alpha = .68f))
                    .semantics { paneTitle = title }
                    .onPreviewKeyEvent {
                        if (it.key == Key.Escape && it.type == KeyEventType.KeyUp) {
                            onDismiss()
                            true
                        } else false
                    }
                    // Catch taps between rows without exposing a second button to TalkBack.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Column(
                    Modifier.fillMaxWidth().draggable(
                        state = handle, orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (drag > threshold || (drag > 0f && velocity > threshold * 10f)) onDismiss()
                            else drag = 0f
                        }
                    ).padding(top = 10.dp, start = 20.dp, end = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.padding(end = 10.dp).size(38.dp, 4.dp).background(colors.onSurface.copy(alpha = .24f), CircleShape))
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title, Modifier.weight(1f).semantics { heading() },
                            fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, color = colors.onSurface,
                            maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = onDismiss) {
                            Box(Modifier.size(34.dp).setupGlass(17),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, L.common.close, Modifier.size(18.dp), tint = colors.onSurface)
                            }
                        }
                    }
                }
                LanguagePickerContent(onDismiss)
            }
        }
    }
}
