package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.CustomFonts
import ai.antigem.theme.FontOption
import ai.antigem.theme.FontTarget
import ai.antigem.theme.ThemeTerminal
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val IMPORT = "import"
private const val REMOVE = "remove"

/** One picker per visit. Keep its destination across activity recreation and lazy row disposal. */
@Composable
internal fun CustomFontsPage(chatScale: Float, fromTerminal: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var choosing by rememberSaveable { mutableStateOf<FontTarget?>(null) }
    var removing by rememberSaveable { mutableStateOf<FontTarget?>(null) }
    var replacement by rememberSaveable { mutableStateOf<Uri?>(null) }
    var updating by remember { mutableStateOf<FontTarget?>(null) }
    if (LocalSettingsReady.current) DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) ThemeTerminal.refreshIfChangedAsync(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun change(target: FontTarget, action: suspend () -> Boolean) {
        if (updating != null) return
        updating = target
        scope.launch {
            try {
                if (!action()) Toast.makeText(context, L.settings.fonts.failed, Toast.LENGTH_LONG).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(context, L.settings.fonts.failed, Toast.LENGTH_LONG).show()
            } finally {
                updating = null
            }
        }
    }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        val target = choosing
        choosing = null
        if (target != null && uri != null) {
            if (target == FontTarget.TERMINAL && ThemeTerminal.hasCustomFont) replacement = uri
            else change(target) { CustomFonts.importFile(target, uri) }
        }
    }
    val choose: (FontTarget, String) -> Unit = { target, key ->
        if (updating == null && choosing == null) when (key) {
            IMPORT -> {
                choosing = target
                picker.launch(arrayOf("*/*"))
            }
            REMOVE -> removing = target
            else -> change(target) {
                val option = FontOption.valueOf(key)
                // Releasing a terminal override follows Termux again, including external changes.
                val follow = target == FontTarget.TERMINAL && option == FontOption.FILE
                CustomFonts.select(target, if (follow) FontOption.DEFAULT else option)
            }
        }
    }
    val row = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var area by rememberSaveable { mutableStateOf(when (row) {
        "settings.fonts.chat" -> FontTarget.CHAT
        "settings.dialog.terminalFont" -> FontTarget.TERMINAL
        "settings.fonts.editor" -> FontTarget.EDITOR
        "settings.fonts.app" -> FontTarget.APP
        "settings.fonts.remove", "settings.alpha.replaceFont" ->
            FontTarget.entries.firstOrNull { CustomFonts.savedFile(it) != null } ?: FontTarget.APP
        else -> if (fromTerminal) FontTarget.TERMINAL else FontTarget.APP
    }) }
    val saved = CustomFonts.savedFile(area)
    val busy = updating != null || choosing != null
    ai.antigem.ui.settings.search.searchDependency(saved == null, "settings.alpha.importFont", L.settings.alpha.importFont) {
        it == "settings.fonts.remove" || it == "settings.alpha.replaceFont"
    }
    ai.antigem.ui.settings.search.searchDependency(saved != null, "settings.alpha.replaceFont", L.settings.alpha.replaceFont) {
        it == "settings.alpha.importFont"
    }
    SettingsForm {
        part("area", "target") {
            SettingsCardRow {
                TargetGrid(area, listOf(FontTarget.APP to L.components.interactiveUiView.app,
                    FontTarget.CHAT to L.common.chat, FontTarget.TERMINAL to L.common.terminal,
                    FontTarget.EDITOR to L.settings.alpha.editor)) { if (!busy) area = it }
            }
        }
        part("preview", "preview") { FontSample(area, chatScale) }
        part("faces", "font", "settings.fonts.app", "settings.fonts.chat", "settings.dialog.terminalFont", "settings.fonts.editor") {
            val faces: @Composable () -> Unit = { Families(area, busy, choose) }
            when (area) {
                FontTarget.APP -> SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.fonts.app,
                    hint = L.settings.fonts.appHint, keywords = "typeface custom ttf otf interface") { faces() }
                FontTarget.CHAT -> SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.fonts.chat,
                    hint = L.settings.fonts.chatHint, keywords = "typeface custom ttf otf messages composer markdown") { faces() }
                FontTarget.TERMINAL -> SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.dialog.terminalFont,
                    hint = L.settings.fonts.terminalHint, keywords = "typeface ttf otf nerd font powerlevel10k termux") { faces() }
                FontTarget.EDITOR -> SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.fonts.editor,
                    hint = L.settings.fonts.editorHint, keywords = "typeface custom ttf otf ide monospace code editor") { faces() }
            }
        }
        part("files", "actions", "settings.alpha.importFont", "settings.alpha.replaceFont", "settings.fonts.remove") {
            SettingsCardRow {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (saved == null) SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.alpha.importFont, keywords = "file ttf otf") {
                    FontAction(L.settings.alpha.importFont, !busy) { choose(area, IMPORT) }
                } else {
                    SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.alpha.replaceFont) {
                        FontAction(L.settings.alpha.replaceFont, !busy) { choose(area, IMPORT) }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.CUSTOM_FONTS, L.settings.fonts.remove) {
                        FontAction(L.settings.fonts.remove, !busy) { choose(area, REMOVE) }
                    }
                }
            }
        }
    }
    if (!LocalSettingsPresented.current) return
    removing?.let { target ->
        SettingsRemoval(target.heading + " · " + L.settings.fonts.remove, if (target == FontTarget.TERMINAL)
            L.settings.fonts.removeTerminal else L.settings.fonts.removeCopy, cancel = { removing = null }) {
            removing = null
            change(target) { CustomFonts.removeFile(target) }
        }
    }
    replacement?.let { uri ->
        AlertDialog(
            onDismissRequest = { replacement = null },
            title = { Text(L.settings.dialog.terminalFont) },
            text = { Text(L.settings.fonts.replaceTerminal) },
            confirmButton = {
                Button(onClick = {
                    replacement = null
                    change(FontTarget.TERMINAL) { CustomFonts.importFile(FontTarget.TERMINAL, uri) }
                }) { Text(L.settings.fonts.replace) }
            },
            dismissButton = { TextButton({ replacement = null }) { Text(L.common.cancel) } }
        )
    }
}

private val FontTarget.heading: String get() = when (this) {
    FontTarget.APP -> L.settings.fonts.app
    FontTarget.CHAT -> L.settings.fonts.chat
    FontTarget.TERMINAL -> L.settings.dialog.terminalFont
    FontTarget.EDITOR -> L.settings.fonts.editor
}

@Composable
private fun FontAction(label: String, enabled: Boolean, action: () -> Unit) {
    TextButton(action, Modifier.fillMaxWidth(), enabled = enabled) {
        Text(label, Modifier.weight(1f).padding(horizontal = 4.dp), fontFamily = FontFamily.Default)
    }
}

@Composable
private fun Families(target: FontTarget, busy: Boolean, choose: (FontTarget, String) -> Unit) {
    val current = CustomFonts.current(target)
    val file = CustomFonts.savedFile(target)
    val options = buildList {
        if (!target.fixedWidth) {
            add(FontOption.DEFAULT.name to L.common.default)
            add(FontOption.SERIF.name to L.settings.fonts.serif)
        }
        add(FontOption.MONO.name to if (target.fixedWidth) L.settings.fonts.defaultMono else L.settings.fonts.mono)
        add(FontOption.JETBRAINS.name to L.settings.fonts.jetbrains)
        if (file != null) add(FontOption.FILE.name to file.ifBlank { L.settings.fonts.imported })
    }
    val ready = LocalSettingsReady.current
    val imported by produceState<FontFamily?>(null, target, file, current.face, ready) {
        value = if (!ready || file == null) null else CustomFonts.importedFamily(target)
    }
    Column {
        SettingsGroupLabel(target.heading, recovery = true)
        SettingsCardRow {
            options.forEachIndexed { index, (key, name) ->
                if (index > 0) SettingsRule()
                val family = when (FontOption.valueOf(key)) {
                    FontOption.DEFAULT -> FontFamily.Default
                    FontOption.SERIF -> FontFamily.Serif
                    FontOption.MONO -> FontFamily.Monospace
                    FontOption.JETBRAINS -> ai.antigem.theme.ChatMono
                    FontOption.FILE -> imported ?: FontFamily.Default
                }
                CheckedSetting(name, current.option.name == key, family, !busy, L.settings.alpha.specimen) { choose(target, key) }
            }
        }
    }
}

@Composable
private fun FontSample(target: FontTarget, chatScale: Float) {
    val current = CustomFonts.current(target)
    val colors = MaterialTheme.colorScheme
    val canvas = when (target) {
        FontTarget.APP -> colors.surface
        FontTarget.CHAT -> ai.antigem.theme.LocalChatScheme.current.material.surface
        FontTarget.TERMINAL -> ThemeTerminal.bg
        FontTarget.EDITOR -> AppColors.editorBg
    }
    val uneven = remember(target, current.face) {
        target.fixedWidth && current.option == FontOption.FILE && android.graphics.Paint().run {
            typeface = current.face
            textSize = 64f
            kotlin.math.abs(measureText("i") - measureText("W")) > 1f
        }
    }
    if (target == FontTarget.TERMINAL) {
        val app = LocalContext.current.applicationContext
        val prefs = remember(app) { ai.antigem.data.preferences.AuthPreferences(app) }
        ai.antigem.ui.settings.terminal.ShellPreview(prefs, warning = if (uneven) L.settings.fonts.proportional else null)
        return
    }
    SettingsPreview {
            Surface(shape = RoundedCornerShape(12.dp), color = canvas) {
                Box(Modifier.fillMaxWidth().padding(12.dp)) {
                    when (target) {
                        FontTarget.CHAT -> MessageSample(chatScale)
                        FontTarget.APP -> AppTextSample(current.family)
                        FontTarget.EDITOR -> Text(L.settings.fonts.codeSample,
                            fontFamily = current.family, color = AppColors.editorText,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                        FontTarget.TERMINAL -> Unit
                    }
                }
            }
            if (uneven) Text(L.settings.fonts.proportional, style = MaterialTheme.typography.bodySmall,
                color = colors.error, fontFamily = FontFamily.Default)
    }
}
