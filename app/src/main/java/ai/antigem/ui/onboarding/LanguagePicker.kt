package ai.antigem.ui.onboarding

import ai.antigem.i18n.L
import ai.antigem.i18n.LanguageManager
import ai.antigem.i18n.LanguageRepo
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Downloads community language [pack] if it isn't on the phone yet (or has an update), then shows the app in it.
 * The same steps as Settings → Language. False (and a toast saying why) when it didn't work.
 */
internal suspend fun useLanguagePack(pack: LanguageRepo.Pack): Boolean {
    if (LanguageRepo.stateOf(pack.id) != LanguageRepo.State.INSTALLED) {
        val failed = LanguageRepo.install(pack).exceptionOrNull()
        if (failed != null) {
            AppToastHelper.showToast(ai.antigem.ui.settings.repoErrorText(failed), ChatToastType.ERROR)
            return false
        }
    }
    return useLanguage(pack.localId, pack.label)
}

/** Shows the app in the language [id] that is on the phone (it redraws at once). */
internal suspend fun useLanguage(id: String, label: String): Boolean {
    val ok = withContext(Dispatchers.IO) {
        runCatching { LanguageManager.refreshList() }
        LanguageManager.apply(id)
    }
    if (!ok) AppToastHelper.showToast(L.settings.language.couldNotLoad(label), ChatToastType.ERROR)
    return ok
}

@Composable
internal fun LanguagePickerContent(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    // the language (or pack) being switched to / downloaded now
    var busy by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { LanguageManager.refreshList() } }
        LanguageRepo.refresh(maxAgeMs = 2 * 60_000L)
    }
    val current = LanguageManager.currentId
    val q = query.trim()
    fun matches(vararg texts: String) = q.isEmpty() || texts.any { it.contains(q, ignoreCase = true) }
    val onPhone = LanguageManager.languages.filter { matches(it.label, it.name, it.nativeName, it.code) }
    // the community's packs that are not on the phone yet (the downloaded ones are in the list above)
    val packs = LanguageRepo.packs
        .filter { LanguageRepo.stateOf(it.id) == LanguageRepo.State.AVAILABLE }
        .filter { matches(it.label, it.name, it.nativeName, it.code) }
        .sortedByDescending { it.percent }

    fun use(id: String, label: String) {
        if (busy != null) return
        if (id == current) { onDone(); return }
        busy = id
        scope.launch {
            val ok = useLanguage(id, label)
            busy = null
            if (ok) { delay(250); onDone() }
        }
    }

    fun download(pack: LanguageRepo.Pack) {
        if (busy != null) return
        busy = pack.localId
        scope.launch {
            val ok = useLanguagePack(pack)
            busy = null
            if (ok) { delay(250); onDone() }
        }
    }

    val list = rememberLazyListState()
    val search = query.isNotEmpty() || LanguageManager.languages.size + LanguageRepo.packs.size > 4
    LaunchedEffect(q) { list.scrollToItem(0) }
    Column(Modifier.fillMaxWidth()) {
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 14.dp)
        ) {
            if (search) item(key = "search") { LanguageSearch(query) { query = it } }
            if (onPhone.isNotEmpty()) item(key = "installed") {
                SetupSectionTitle(L.onboarding.languagePicker.onThisPhone, Modifier.padding(horizontal = 8.dp))
            }
            items(onPhone, key = { "on:" + it.id }) { info ->
                val percent = if (info.total <= 0) 100 else (info.translated * 100L / info.total).toInt()
                LanguageRow(
                    code = info.code,
                    title = LanguageManager.labelOf(info.nativeName.ifBlank { info.name }, info.name, info.variant),
                    subtitle = if (info.id == LanguageManager.ENGLISH) L.onboarding.languagePicker.builtIn
                    else L.onboarding.languagePicker.percentTranslated(percent),
                    selected = info.id == current,
                    busy = busy == info.id,
                    download = false,
                    onClick = { use(info.id, info.label) }
                )
            }
            if (packs.isNotEmpty() || q.isEmpty()) item(key = "community") {
                SetupSectionTitle(L.onboarding.languagePicker.community, Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp))
                if (packs.isNotEmpty() && q.isEmpty()) {
                    Text(
                        L.onboarding.languagePicker.subtitle, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
                        fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
                    )
                }
            }
            when {
                packs.isEmpty() && LanguageRepo.loading -> item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(L.onboarding.languagePicker.loadingList, fontSize = 13.5.sp, color = AppColors.textSecondary)
                    }
                }
                packs.isEmpty() && LanguageRepo.error != null && LanguageRepo.packs.isEmpty() -> item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp)) {
                        Text(ai.antigem.ui.settings.repoErrorText(LanguageRepo.error), fontSize = 13.sp, lineHeight = 18.sp, color = AppColors.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        SetupTextButton(L.common.retry, { scope.launch { LanguageRepo.refresh() } }, Modifier)
                    }
                }
                packs.isEmpty() && (q.isEmpty() || onPhone.isEmpty()) -> item {
                    Text(
                        if (q.isNotEmpty()) L.onboarding.languagePicker.noMatches else L.onboarding.languagePicker.allOnPhone,
                        fontSize = 13.sp,
                        color = AppColors.textSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                }
                else -> items(packs, key = { "repo:" + it.id }) { pack ->
                    LanguageRow(
                        code = pack.code,
                        title = LanguageManager.labelOf(pack.nativeName.ifBlank { pack.name }, pack.name, pack.variant),
                        subtitle = listOfNotNull(
                            L.onboarding.languagePicker.percentTranslated(pack.percent),
                            ai.antigem.ui.settings.byLine(pack.authors)
                        ).joinToString(" · "),
                        selected = false,
                        busy = busy == pack.localId || pack.id in LanguageRepo.downloading,
                        download = true,
                        onClick = { download(pack) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageSearch(query: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val hint = L.common.search
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(CircleShape).background(colors.onSurface.copy(alpha = .07f))
            .border(.5.dp, colors.onSurface.copy(alpha = .12f), CircleShape)
            .semantics { contentDescription = hint },
        textStyle = TextStyle(fontSize = 16.sp, color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
    ) { field ->
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = colors.onSurface.copy(alpha = .7f))
            Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                if (query.isEmpty()) Text(hint, color = colors.onSurface.copy(alpha = .66f), fontSize = 16.sp)
                field()
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Box(Modifier.size(32.dp).setupGlass(16), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, L.common.clear, Modifier.size(18.dp), tint = colors.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(
    code: String,
    title: String,
    subtitle: String,
    selected: Boolean,
    busy: Boolean,
    download: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val action = if (download) Modifier.clickable(enabled = !busy, role = Role.Button, onClick = onClick)
        else Modifier.selectable(selected, enabled = !busy, role = Role.RadioButton, onClick = onClick)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(if (selected) accent.copy(alpha = .13f) else Color.Transparent)
            .then(action).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val badge = code.ifBlank { title }.substringBefore('-').substringBefore('_').take(3).uppercase(java.util.Locale.ROOT)
        Box(
            Modifier.size(40.dp).background(if (selected) accent else colors.onSurface.copy(alpha = .07f), CircleShape)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            Text(badge, color = if (selected) colors.onPrimary else colors.onSurface, maxLines = 1,
                fontSize = if (badge.length > 2) 11.sp else 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurface.copy(alpha = .72f))
        }
        when {
            busy -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            selected -> Icon(Icons.Filled.Check, null, Modifier.size(23.dp), tint = accent)
            download -> Icon(Icons.Outlined.CloudDownload, L.common.download, Modifier.size(22.dp), tint = accent)
        }
    }
}
