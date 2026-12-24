// Adapted from Mangi-11/Eta 0fbbd4b, AgentAppShell.kt, TopBarButtons.kt,
// SymbolIcons.kt and ConversationPaneChrome.kt, 2026-12-15, GPL-3.0.
package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.adjustBlur
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
internal fun chatSymbolVector(symbol: VariableSymbol): ImageVector =
    remember(symbol) { symbol.toImageVector(weight = symbol.defaultWeight, defaultSize = 24.dp) }

@Composable
internal fun ChatCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalChatPage.current,
    size: Dp = GlassTopAppBarDefaults.ButtonSize,
    content: @Composable () -> Unit
) {
    val config = LocalUiSurfaceConfig.current
    // Miuix 0.9.5-rc06 GlassIconButton always disables shading internally.
    if (backdrop != null && config.liquid == null) {
        GlassIconButton(
            onClick = onClick,
            backdrop = backdrop,
            // The explicit backdrop already includes the header band at the selected strength.
            inheritTopBarMaterial = false,
            material = GlassTopAppBarDefaults.buttonMaterial().adjustBlur(config.blurPercent),
            size = size,
            modifier = modifier,
            content = content
        )
    } else {
        val interaction = remember { MutableInteractionSource() }
        val reducedMotion = LocalReducedMotion.current
        val paint = if (backdrop == null) {
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)
                .border(.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = .5f), CircleShape)
        } else {
            Modifier.appGlassPanel(
                backdrop = backdrop,
                shape = remember(size) { GlassShape(size / 2) },
                style = GlassDefaults.style(isAppInDarkTheme()),
                material = GlassTopAppBarDefaults.buttonMaterial(),
                stroke = GlassTopAppBarDefaults.buttonStroke(),
            ).clip(CircleShape)
        }
        Box(
            modifier.size(size).then(paint)
                .then(if (reducedMotion) Modifier else Modifier.glassPress(interaction))
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

internal val ChatActionSlot = 48.dp
internal val ChatActionCircle = 40.dp
internal val ChatActionIcon = 24.dp
internal val NewChatIconSize = 22.dp
internal val ChatTitleGap = 4.dp

/** Reserve the full Compose minimum touch area without enlarging the painted
 * glass or the bounds used to animate the More menu. */
@Composable
internal fun ChatHeaderButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    anchor: ChatAnchor? = null,
    content: @Composable () -> Unit
) {
    val slot = Modifier.size(ChatActionSlot).wrapContentSize(Alignment.Center)
    ChatCircleButton(
        onClick = onClick,
        backdrop = backdrop,
        size = ChatActionCircle,
        modifier = if (anchor == null) slot else slot.chatAnchor(anchor, ChatActionCircle / 2),
        content = content
    )
}

@Composable
internal fun ChatSymbolButton(
    symbol: VariableSymbol,
    label: String,
    onClick: () -> Unit,
    backdrop: Backdrop? = LocalChatPage.current,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    anchor: ChatAnchor? = null
) {
    ChatHeaderButton(onClick, backdrop, anchor) {
        Icon(
            rememberSymbolPainter(symbol), label,
            Modifier.size(ChatActionIcon).chatAnchorContent(anchor), tint = tint
        )
    }
}

@Composable
internal fun ChatDrawerButton(
    label: String,
    onClick: () -> Unit,
    backdrop: Backdrop? = LocalChatPage.current,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    ChatHeaderButton(onClick, backdrop) {
        Icon(Icons.Default.Menu, label, Modifier.size(ChatActionIcon), tint = tint)
    }
}

internal val NewChatIcon: ImageVector get() = Icons.Outlined.AddComment

@Composable
internal fun NewChatButton(onClick: () -> Unit, backdrop: Backdrop? = LocalChatPage.current) {
    ChatHeaderButton(onClick, backdrop) {
        Icon(NewChatIcon, L.chat.screen.newChat, Modifier.size(NewChatIconSize), tint = MaterialTheme.colorScheme.onSurface)
    }
}
