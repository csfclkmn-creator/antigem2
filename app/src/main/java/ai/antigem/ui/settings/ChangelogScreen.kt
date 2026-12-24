package ai.antigem.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsDetailRow
import ai.antigem.ui.settings.components.SettingsList
import ai.antigem.ui.settings.components.settingsCardColor
import ai.antigem.BuildConfig
import ai.antigem.data.changelog.ChangeKind
import ai.antigem.data.changelog.Changelog
import ai.antigem.data.changelog.ChangelogVersion
import ai.antigem.theme.AppColors
import ai.antigem.i18n.L

// Timeline geometry: the rail runs down the left gutter, each version's dot sits level with its card's title.
private val RailWidth = 34.dp
private val RailX = 13.dp
private val DotY = 23.dp
private val LineWidth = 2.dp

private fun ChangeKind.color(): Color = when (this) {
    ChangeKind.NEW -> AppColors.success
    ChangeKind.FIXED -> AppColors.warning
    ChangeKind.IMPROVED -> AppColors.info
    ChangeKind.REMOVED -> AppColors.danger
}

private fun ChangeKind.icon(): ImageVector = when (this) {
    ChangeKind.NEW -> Icons.Outlined.AutoAwesome
    ChangeKind.FIXED -> Icons.Outlined.Build
    ChangeKind.IMPROVED -> Icons.Outlined.Bolt
    ChangeKind.REMOVED -> Icons.Outlined.RemoveCircleOutline
}

/** Settings → About & Info → What's new: every version, newest first, on a timeline. */
@Composable
fun ChangelogScreen() {
    val cardBg = settingsCardColor()
    // Built once from the generated list; the page itself only lays out what is on screen (LazyColumn)
    val versions = remember { Changelog.versions }
    val totalChanges = remember { versions.sumOf { it.lines.size } }
    val firstDate = remember { Changelog.firstDateLabel }
    val since = remember { Changelog.firstMonthLabel }
    // newest three start open; the rest open on tap
    var expanded by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(versions.take(3).map { it.versionCode }.toIntArray())
    }
    val railColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)

    SettingsList {
        item(key = "hero") {
            HeroCard(versions.size, totalChanges, since, versions.firstOrNull())
            Spacer(Modifier.height(20.dp))
        }
        versions.forEachIndexed { index, version ->
            val month = version.monthLabel
            if (month != null && month != versions.getOrNull(index - 1)?.monthLabel) {
                item(key = "month-$month-$index") {
                    MonthMarker(month, isFirst = index == 0, railColor = railColor)
                }
            }
            item(key = version.versionCode) {
                VersionNode(
                    version = version,
                    expanded = version.versionCode in expanded,
                    onToggle = {
                        val code = version.versionCode
                        expanded = if (code in expanded) expanded.filterNot { it == code }.toIntArray() else expanded + code
                    },
                    isFirst = index == 0 && month == null,
                    railColor = railColor,
                    cardBg = cardBg
                )
            }
        }
        item(key = "origin") { OriginMarker(firstDate, railColor) }
    }
}

/** The release artwork sits within the shared card, including on pure-black themes. */
@Composable
private fun ReleaseCard(content: @Composable ColumnScope.() -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val teal = AppColors.accentTeal
    val gradient = Brush.linearGradient(listOf(
        primary.copy(alpha = .23f), AppColors.accentAlt.copy(alpha = .16f), teal.copy(alpha = .14f)
    ))
    SettingsCardRow {
        Column(
            Modifier.fillMaxWidth().background(gradient).drawBehind {
                val edge = if (layoutDirection == LayoutDirection.Ltr) size.width else 0f
                val center = Offset(edge, 0f)
                drawCircle(teal.copy(alpha = .12f), 68.dp.toPx(), center)
                drawCircle(teal.copy(alpha = .16f), 82.dp.toPx(), center, style = Stroke(1.dp.toPx()))
            }.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content
        )
    }
}

@Composable
private fun HeroCard(releases: Int, changes: Int, since: String?, latest: ChangelogVersion?) {
    val scheme = MaterialTheme.colorScheme
    val upToDate = latest == null || latest.versionCode <= BuildConfig.VERSION_CODE
    ReleaseCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.NewReleases, null, tint = scheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(L.settings.changelog.whatsNew, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (upToDate) L.settings.changelog.youreOnVVersionNameThe(BuildConfig.VERSION_NAME)
                    else L.settings.changelog.youreOnVVersionName(BuildConfig.VERSION_NAME),
                    fontSize = 12.5.sp, lineHeight = 18.sp, color = scheme.onSurfaceVariant
                )
            }
        }
        val stats = listOf(
            L.settings.systemPages.releases to releases.toString(),
            L.settings.systemPages.changes to changes.toString(),
            L.settings.changelog.firstRelease to (since ?: "—")
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val panel = Modifier.clip(RoundedCornerShape(12.dp)).background(scheme.surface.copy(alpha = .66f))
            if (maxWidth < 264.dp * LocalDensity.current.fontScale) {
                Column(panel.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stats.forEach { (label, value) -> SettingsDetailRow(label, value) }
                }
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats.forEach { (label, value) ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight().then(panel).semantics(mergeDescendants = true) {}
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(value, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp, textAlign = TextAlign.Center)
                            Text(label, fontSize = 11.5.sp, lineHeight = 16.sp,
                                color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Draws the timeline rail in the gutter: from [from] to [to] (the row's top/bottom when null). */
private fun Modifier.rail(color: Color, from: Dp? = null, to: Dp? = null) = drawBehind {
    val x = RailX.toPx()
    val start = from?.toPx() ?: 0f
    val end = to?.toPx() ?: size.height
    if (end > start) drawLine(color, Offset(x, start), Offset(x, end), LineWidth.toPx(), StrokeCap.Round)
}

@Composable
private fun MonthMarker(label: String, isFirst: Boolean, railColor: Color) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).rail(railColor, from = if (isFirst) 20.dp else null),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(RailWidth)) {
            Box(
                Modifier.padding(start = RailX - 4.dp).size(8.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
            )
        }
        Text(
            label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun VersionNode(
    version: ChangelogVersion,
    expanded: Boolean,
    onToggle: () -> Unit,
    isFirst: Boolean,
    railColor: Color,
    cardBg: Color
) {
    Row(Modifier.fillMaxWidth().rail(railColor, from = if (isFirst) DotY else null)) {
        Box(Modifier.width(RailWidth)) {
            TimelineDot(version, Modifier.padding(start = RailX - 8.dp, top = DotY - 8.dp))
        }
        VersionCard(version, expanded, onToggle, cardBg, Modifier.weight(1f).padding(bottom = 14.dp))
    }
}

/** A ring for each version; filled for the installed one; the latest also glows. */
@Composable
private fun TimelineDot(version: ChangelogVersion, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val context = androidx.compose.ui.platform.LocalContext.current
    val motion = remember(context) { !animationsOff(context) }
    Box(modifier.size(16.dp), contentAlignment = Alignment.Center) {
        if (version.isLatest && motion && setupForeground()) {
            val pulse = rememberInfiniteTransition(label = "latestPulse")
            val scale by pulse.animateFloat(1f, 2.1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "scale")
            val alpha by pulse.animateFloat(0.45f, 0f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "alpha")
            Box(
                Modifier.size(16.dp).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
                    .clip(CircleShape).background(primary)
            )
        }
        when {
            version.isLatest || version.isInstalled -> Box(
                Modifier.size(16.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(primary, AppColors.accentAlt)))
                    .border(3.dp, surface.copy(alpha = 0.9f), CircleShape)
            )
            else -> Box(
                Modifier.size(13.dp).clip(CircleShape).background(surface)
                    .border(2.dp, primary.copy(alpha = 0.6f), CircleShape)
            )
        }
    }
}

@Composable
private fun VersionCard(
    version: ChangelogVersion,
    expanded: Boolean,
    onToggle: () -> Unit,
    cardBg: Color,
    modifier: Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, tween(220), label = "chevron")

    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = cardBg) {
        Column(Modifier.clickable(onClick = onToggle).padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("v${version.versionName}", fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                if (version.isLatest) VersionBadge(L.settings.changelog.latest, primary)
                if (version.isInstalled) {
                    if (version.isLatest) Spacer(Modifier.width(6.dp))
                    VersionBadge(L.common.installed, AppColors.success)
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Outlined.ExpandMore, if (expanded) L.common.collapse else L.common.expand,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp).rotate(chevron)
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CalendarToday, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    when {
                        version.dateLabel == null -> L.settings.changelog.notReleasedYet
                        version.relativeLabel == null -> version.dateLabel
                        else -> "${version.dateLabel}  ·  ${version.relativeLabel}"
                    },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(9.dp))
            KindSummary(version)
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
            ) {
                Column(Modifier.padding(top = 12.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                    version.lines.forEach { line -> ChangeRow(line.text, line.kind) }
                }
            }
        }
    }
}

@Composable
private fun VersionBadge(text: String, color: Color) {
    Text(
        text, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.5.dp)
    )
}

/** "2 New · 1 Fixed" as small coloured chips. */
@Composable
private fun KindSummary(version: ChangelogVersion) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChangeKind.entries.forEach { kind ->
            val n = version.counts[kind] ?: return@forEach
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(kind.color().copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(kind.color()))
                Spacer(Modifier.width(5.dp))
                Text("$n ${kind.label}", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = kind.color())
            }
        }
    }
}

@Composable
private fun ChangeRow(text: String, kind: ChangeKind) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(kind.color().copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(kind.icon(), kind.label, tint = kind.color(), modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f).padding(top = 2.dp))
    }
}

/** The bottom of the timeline: where it all began. */
@Composable
private fun OriginMarker(firstDate: String?, railColor: Color) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).rail(railColor, to = 18.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.width(RailWidth)) {
            Box(
                Modifier.padding(start = RailX - 9.dp, top = 9.dp).size(18.dp).clip(CircleShape)
                    .background(AppColors.success.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Eco, null, tint = AppColors.success, modifier = Modifier.size(12.dp))
            }
        }
        Column(Modifier.padding(top = 8.dp)) {
            Text(L.settings.changelog.whereItAllBegan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (firstDate != null) Text(firstDate, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

