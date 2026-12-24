// Preview cards adapted from Mangi-11/Eta 0fbbd4b, AppearanceSettingsScreen.kt (GPL-3.0).
package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.theme.ThemeManager
import ai.antigem.theme.baseScheme
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.ThemeGallery
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.landscape
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun modeSummary(mode: String): String {
    val resolved = if (isAppInDarkTheme()) L.settings.themeQuick.dark else L.settings.themeQuick.light
    return if (mode.equals("SYSTEM", ignoreCase = true)) L.settings.eta.follows(resolved) else resolved
}

@Composable
internal fun ThemesPage(mode: String, select: (String) -> Unit) {
    val dark = isAppInDarkTheme()
    SettingsForm {
        part("mode", "choice", "settings.dialog.colorTheme") {
            SettingsCardRow {
            Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false, true).forEach { night ->
                    val scheme = baseScheme(ThemeManager.appearance, night, false).material
                    val selected = dark == night && !mode.equals("SYSTEM", ignoreCase = true)
                    val highlight by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        tween(180), label = "modeBorder")
                    val shape = RoundedCornerShape(26.dp)
                    Column(Modifier.weight(1f).clip(shape).settingsFocusRing()
                        .selectable(selected, role = Role.RadioButton) { select(if (night) "DARK" else "LIGHT") }
                        .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoxWithConstraints(Modifier.fillMaxWidth().border(3.dp, highlight, shape).padding(6.dp)) {
                            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
                            Box(Modifier.fillMaxWidth().height((maxWidth * .62f).coerceIn(76.dp, 128.dp))
                                .clip(RoundedCornerShape(20.dp)).landscape(scheme.surface, scheme.primary, night, widthPx))
                        }
                        Text(if (night) L.settings.themeQuick.dark else L.settings.themeQuick.light,
                            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
                SettingsRule()
                SearchableSetting(SettingsSection.THEMES, L.settings.dialog.colorTheme,
                    keywords = "dark light night mode system", jarvis = "theme_mode") {
                    SettingsChoice(L.settings.dialog.colorTheme, mode.uppercase(), listOf(
                        "SYSTEM" to L.settings.eta.system, "LIGHT" to L.settings.themeQuick.light,
                        "DARK" to L.settings.themeQuick.dark
                    ), select)
                }
                val c = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                    .background(c.surface, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(modeSummary(mode), Modifier.weight(1f), color = c.onSurface, style = MaterialTheme.typography.bodyMedium)
                    listOf(c.primary, c.primaryContainer, c.secondaryContainer, c.onSurface).forEach {
                        Spacer(Modifier.size(20.dp).background(it, CircleShape))
                    }
                }
            }
        }
        part("monet", "palette", "settings.eta.monet", "settings.eta.palette", "settings.eta.accent", "settings.eta.black") {
            ThemeGallery(settingsCardColor())
        }
    }
}
