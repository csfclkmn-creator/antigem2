package ai.antigem.ui.donate

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsRow
import ai.antigem.ui.settings.SettingsRowItem
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.home.homeAccents
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.setupForeground
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

@Composable
internal fun DonatePage() {
    if (!Donate.enabled) return
    val context = LocalContext.current
    val p = L.donate.page
    val accents = homeAccents()
    val fill = settingsCardColor()
    ConnectionColumn {
        SettingsCardRow { DonationHero() }
        Column {
            SearchableSetting(SettingsSection.DONATE, L.donate.page.freeWays) {
                SettingsGroupLabel(p.freeWays)
            }
            SearchableSetting(SettingsSection.DONATE, L.donate.page.tellFriend,
                hint = L.donate.page.tellFriendText, keywords = "share recommend") {
                SettingsRow(SettingsRowItem(Icons.Outlined.Share, accents[0], p.tellFriend) {
                    Donate.shareApp(context)
                }, 0, 3, fill)
            }
            SearchableSetting(SettingsSection.DONATE, L.donate.page.reportBug,
                hint = L.donate.page.reportBugText, keywords = "issue github problem") {
                SettingsRow(SettingsRowItem(Icons.Outlined.BugReport, accents[3], p.reportBug) {
                    Donate.open(context, Donate.ISSUES_URL)
                }, 1, 3, fill)
            }
            SearchableSetting(SettingsSection.DONATE, L.donate.page.madeWithHelp,
                hint = L.donate.page.madeWithHelpText, keywords = "contributors credits thanks github") {
                SettingsRow(SettingsRowItem(Icons.Outlined.Groups, accents[4], p.madeWithHelp) {
                    Donate.open(context, Donate.CONTRIBUTORS_URL)
                }, 2, 3, fill)
            }
        }
    }
}

@Composable
private fun DonationHero() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    val motion = visible && setupForeground() && motionOn()
    val phase = if (motion) {
        rememberInfiniteTransition(label = "donation").animateFloat(
            0f, 1f, infiniteRepeatable(tween(7200, easing = LinearEasing)), label = "hearts and border"
        )
    } else null
    val colors = remember { listOf(DonatePink, DonateOrange, DonateViolet, DonatePink) }
    Column(
        Modifier.fillMaxWidth().onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
            .drawBehind {
                val shift = (phase?.value ?: 0f) * size.width
                drawRoundRect(
                    brush = Brush.horizontalGradient(colors, shift, shift + size.width, TileMode.Repeated),
                    cornerRadius = CornerRadius(SettingsCorner.toPx()), style = Stroke(4.dp.toPx())
                )
            }.padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(104.dp).clearAndSetSemantics {}.drawBehind {
                val radius = size.height * .85f
                drawCircle(Brush.radialGradient(listOf(DonateOrange.copy(alpha = .24f),
                    DonatePink.copy(alpha = 0f)), center, radius), radius)
            },
            contentAlignment = Alignment.Center
        ) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            // Keep the hearts in the illustration, clear of the text and button.
            repeat(6) { i ->
                Icon(Icons.Filled.Favorite, null, tint = colors[i % 3],
                    modifier = Modifier.size((10 + i % 3 * 3).dp).graphicsLayer {
                        val p = ((phase?.value ?: 0f) * (1 + i % 2) + (i + .5f) / 6f) % 1f
                        val side = if (i < 3) -1f else 1f
                        translationX = side * width * (.21f + i % 3 * .1f) + sin(p * 6.28f) * 6.dp.toPx()
                        translationY = (.5f - p) * height
                        rotationZ = side * 15f
                        alpha = .72f * sin(p * 3.14f)
                    })
            }
            SteamingMomo(64.dp, motion = motion)
        }
        Text(L.donate.page.heroTitle, Modifier.searchableSetting(SettingsSection.DONATE, L.donate.page.heroTitle,
            keywords = "donate sponsor support momo money tip buymemomo"), fontSize = 21.sp, lineHeight = 27.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(L.donate.page.heroText, Modifier.padding(top = 8.dp, bottom = 16.dp), fontSize = 13.5.sp,
            lineHeight = 20.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Donate.links.forEachIndexed { index, link ->
            val interaction = remember { MutableInteractionSource() }
            var burst by remember(motion) { mutableIntStateOf(0) }
            Box(contentAlignment = Alignment.Center) {
                val target = if (index == 0) Modifier.searchableSetting(SettingsSection.DONATE, L.donate.page.buyMeAMomo)
                    else Modifier
                Button(
                    onClick = {
                        if (motion) burst++
                        Donate.open(context, link.url)
                    },
                    interactionSource = interaction,
                    modifier = target.fillMaxWidth().heightIn(min = 50.dp)
                        .then(if (motion) Modifier.pressBounce(interaction) else Modifier)
                ) {
                    Icon(Icons.Filled.Favorite, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(link.name(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
                if (burst > 0) EmojiBurst(burst, link.emoji, Modifier.clearAndSetSemantics {})
            }
            Text(link.note, Modifier.padding(top = 6.dp), fontSize = 12.sp, lineHeight = 16.sp,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
