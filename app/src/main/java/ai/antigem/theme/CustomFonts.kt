package ai.antigem.theme

import ai.antigem.R
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal val AndroidChatMono by lazy {
    FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
    )
}

internal class SelectedFont(val option: FontOption, val face: Typeface) {
    val family = when (option) {
        FontOption.DEFAULT -> FontFamily.Default
        FontOption.MONO -> FontFamily.Monospace
        FontOption.SERIF -> FontFamily.Serif
        FontOption.JETBRAINS -> AndroidChatMono
        FontOption.FILE -> FontFamily(face)
    }
}

/** Font selection is independent of theme, density and zoom. Terminal files stay owned by Termux. */
internal object CustomFonts {
    private val normal = SelectedFont(FontOption.DEFAULT, Typeface.DEFAULT)
    private val mono = SelectedFont(FontOption.MONO, Typeface.MONOSPACE)
    private val serif = SelectedFont(FontOption.SERIF, Typeface.SERIF)
    private val selected = FontTarget.entries.associateWith { mutableStateOf<SelectedFont?>(null) }
    private val imports = mutableStateMapOf<FontTarget, String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locks = FontTarget.entries.associateWith { Mutex() }
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private var jetBrains: SelectedFont? = null
    private var bound = false

    fun bindThemeFonts() {
        if (bound) return
        bound = true
        ThemeFonts.bind(app = { appFamily }, chat = { chatFamily }, mono = AndroidChatMono)
    }

    val appFamily get() = current(FontTarget.APP).family
    val chatFamily get() = current(FontTarget.CHAT).family
    val editorFace get() = current(FontTarget.EDITOR).face
    val terminalFace get() = current(FontTarget.TERMINAL).face

    fun current(target: FontTarget): SelectedFont {
        selected.getValue(target).value?.let { return it }
        return when (target) {
            FontTarget.TERMINAL -> if (ThemeTerminal.hasCustomFont)
                SelectedFont(FontOption.FILE, ThemeTerminal.typeface) else mono
            FontTarget.EDITOR -> mono
            else -> normal
        }
    }

    private fun file(target: FontTarget) = File(app.filesDir, "fonts/${target.key}.ttf")

    fun init(context: Context) {
        bindThemeFonts()
        app = context.applicationContext
        prefs = app.getSharedPreferences("appearance_fonts", Context.MODE_PRIVATE)
        for (target in FontTarget.entries) {
            prefs.getString(target.key + "_name", null)?.let { imports[target] = it }
            val saved = prefs.getString(target.key, null) ?: continue
            val option = FontOption.entries.find { it.name == saved } ?: continue
            scope.launch {
                locks.getValue(target).withLock {
                    val font = resolve(target, option)
                    if (font != null) selected.getValue(target).value = font
                    else prefs.edit().remove(target.key).apply()
                }
            }
        }
    }

    private suspend fun resolve(target: FontTarget, option: FontOption): SelectedFont? = when (option) {
        FontOption.DEFAULT -> null
        FontOption.SERIF -> serif.takeUnless { target.fixedWidth }
        FontOption.MONO -> mono
        FontOption.JETBRAINS -> jetBrains ?: withContext(Dispatchers.IO) {
            runCatching { ResourcesCompat.getFont(app, R.font.jetbrains_mono_regular) }.getOrNull()
        }?.let { SelectedFont(option, it).also { font -> jetBrains = font } }
        FontOption.FILE -> if (target == FontTarget.TERMINAL) null else withContext(Dispatchers.IO) {
            val source = file(target)
            FontFiles.load(source)?.let { SelectedFont(option, it) }
        }
    }

    /** The default terminal selection follows ~/.termux/font.ttf, including termux-reload-settings. */
    suspend fun select(target: FontTarget, option: FontOption): Boolean = locks.getValue(target).withLock {
        val font = resolve(target, option)
        if (font == null && option != FontOption.DEFAULT) return@withLock false
        selected.getValue(target).value = font
        prefs.edit().apply {
            if (font == null) remove(target.key) else putString(target.key, option.name)
        }.apply()
        true
    }

    suspend fun importedFamily(target: FontTarget): FontFamily? = locks.getValue(target).withLock {
        when {
            target == FontTarget.TERMINAL -> FontFamily(ThemeTerminal.typeface)
            current(target).option == FontOption.FILE -> current(target).family
            else -> resolve(target, FontOption.FILE)?.family
        }
    }

    fun savedFile(target: FontTarget): String? =
        if (target == FontTarget.TERMINAL) ThemeTerminal.customFontLabel else imports[target]

    suspend fun removeFile(target: FontTarget): Boolean = locks.getValue(target).withLock {
        val removed = if (target == FontTarget.TERMINAL) ThemeTerminal.resetFont(app)
            else withContext(Dispatchers.IO) {
                val path = file(target)
                !path.exists() || path.delete()
            }
        if (!removed) return@withLock false
        imports.remove(target)
        val edit = prefs.edit().remove(target.key + "_name")
        if (selected.getValue(target).value?.option == FontOption.FILE) {
            selected.getValue(target).value = null
            edit.remove(target.key)
        }
        edit.apply()
        true
    }

    suspend fun importFile(target: FontTarget, uri: Uri): Boolean = locks.getValue(target).withLock {
        if (target == FontTarget.TERMINAL) {
            if (!ThemeTerminal.importFont(app, uri)) return@withLock false
            selected.getValue(target).value = null
            prefs.edit().remove(target.key).apply()
            return@withLock true
        }
        val result = withContext(Dispatchers.IO) { FontFiles.replace(app, uri, file(target)) } ?: return@withLock false
        val label = result.second ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        prefs.edit().putString(target.key, FontOption.FILE.name)
            .putString(target.key + "_name", label).apply()
        imports[target] = label
        selected.getValue(target).value = SelectedFont(FontOption.FILE, result.first)
        true
    }
}
