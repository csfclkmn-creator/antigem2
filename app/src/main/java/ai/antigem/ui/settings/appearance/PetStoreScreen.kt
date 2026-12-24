package ai.antigem.ui.settings.appearance

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.PetSession
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PackInfo
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.components.pet.pack.PetStore
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Settings → Pets → Pet Store: pets published on GitHub (the AntiGem Pets repository, plus any repository the user adds
 * by link). Tabs All / Installed / Updates (swipe between them); a pet is downloaded once with Get, then Use; Update
 * appears when the store has a newer zip than the one installed from it.
 */

private const val TAB_ALL = 0
private const val TAB_INSTALLED = 1
private const val TAB_UPDATES = 2

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PetStoreScreen(edit: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { AuthPreferences(context) }
    val petJson by prefs.petSettingsJson.collectAsState(initial = null)
    val settings = remember(petJson) { petJson?.let { PetSettings.fromJson(it) } }
    val sources by PetStore.sources.collectAsState()
    val catalogs by PetStore.catalogs.collectAsState()
    val busy by PetStore.busy.collectAsState()
    val packs by PetPacks.packs.collectAsState()
    var sourceFilter by rememberSaveable { mutableStateOf("") }
    val pager = rememberPagerState { 3 }
    var detailKey by rememberSaveable { mutableStateOf<String?>(null) }
    val searchRow = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var manage by rememberSaveable { mutableStateOf(searchRow in setOf("pets.store.shareTitle", "pets.store.openGithub", "pets.store.addSource")) }
    var removingSource by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshed by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        try {
            PetStore.refresh()
            refreshed = true
        } finally {
            refreshing = false
        }
    }
    val ready = LocalSettingsReady.current
    LaunchedEffect(ready) {
        if (ready) {
            if (sources.none { it.key == sourceFilter }) sourceFilter = ""
            if (!refreshed || catalogs.isEmpty()) refresh()
        }
    }
    val shown = sources.filter { sourceFilter.isEmpty() || it.key == sourceFilter }
    val all = remember(catalogs, shown) { PetStore.all(catalogs, shown).distinctBy { it.key } }
    val states = remember(all, packs) { all.associate { it.key to PetStore.stateOf(it, packs) } }
    val installed = remember(states, all) {
        all.filter { states[it.key] == PetStore.State.INSTALLED || states[it.key] == PetStore.State.UPDATE }
    }
    val updates = remember(installed, states) { installed.filter { states[it.key] == PetStore.State.UPDATE } }
    // A failed, removed or empty catalog cannot take a locally installed pack with it.
    val local = remember(installed, packs, sourceFilter) {
        val ids = installed.mapTo(hashSetOf()) { it.id }
        packs.filter { (sourceFilter.isEmpty() || it.storeSource == sourceFilter) && it.id !in ids }
    }

    val usePet: (String) -> Unit = { id ->
        scope.launch {
            prefs.updatePetSettingsJson { old -> PetSettings.fromJson(old).withPack(id).toJson() }
            prefs.setGemmyEnabled(true)
            prefs.setHasSeenGemmyIntro(true)
            PetSession.hidden.value = false
        }
    }
    val install: (PetStore.Entry) -> Unit = { e ->
        scope.launch {
            PetStore.install(e)
                .onSuccess { r -> Toast.makeText(context, L.pets.packs.imported(r.info.name), Toast.LENGTH_SHORT).show() }
                .onFailure { x -> Toast.makeText(context, L.pets.store.failed(x.message ?: x.javaClass.simpleName), Toast.LENGTH_LONG).show() }
        }
    }
    val get: (PetStore.Entry) -> Unit = { e ->
        if (PetStore.stateOf(e, packs) == PetStore.State.OTHER) replacing = e.key else install(e)
    }
    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
        val grid = rememberLazyGridState()
        if (ready && searchRow != null && page == pager.currentPage) LaunchedEffect(searchRow) {
            grid.scrollToItem(0)
        }
        val list = when (page) {
            TAB_INSTALLED -> installed
            TAB_UPDATES -> updates
            else -> all
        }
        val extra = if (page == TAB_INSTALLED) local else emptyList()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(148.dp), state = grid,
            contentPadding = settingsPadding(grid, gutter = true, track = pager.currentPage == page),
            horizontalArrangement = Arrangement.spacedBy(SettingsGap),
            verticalArrangement = Arrangement.spacedBy(SettingsGap),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                SettingsCardRow {
                    SearchableSetting(SettingsSection.PET_STORE, L.pets.store.tabAll, keywords = "installed updates pet store") {
                        TargetGrid(page, listOf(0 to L.pets.store.tabAll, 1 to L.pets.store.tabInstalled(installed.size + local.size),
                        2 to L.pets.store.tabUpdates(updates.size))) { scope.launch { pager.animateScrollToPage(it) } }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.PET_STORE, L.settings.alpha.sources, keywords = "catalog filter") {
                        SettingsChoice(L.settings.alpha.sources, sourceFilter,
                            listOf("" to L.pets.store.allSources) + sources.map { it.key to it.name }) { sourceFilter = it }
                    }
                    SettingsRule()
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        StoreStatus(shown, catalogs, refreshing, list.isEmpty() && extra.isEmpty(), page, { manage = true }) {
                            scope.launch { refresh() }
                        }
                    }
                }
            }
            items(list, key = { "store:" + it.key }) { e ->
                StoreCard(e, states.getValue(e.key),
                    settings?.kind == PetKind.PACK && settings.packId == e.id,
                    busy[e.key], { detailKey = e.key }, { get(e) }, { usePet(e.id) })
            }
            items(extra, key = { "local:" + it.id }) { info ->
                SettingsCardRow {
                    Column(Modifier.fillMaxWidth().clickable { edit("pack:" + info.id) }.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        PackThumb(info, Modifier.size(94.dp))
                        Text(info.name, fontWeight = FontWeight.SemiBold)
                        if (settings?.usesPack == true && settings.packId == info.id) Text(L.pets.settings.inUse)
                        else TextButton({ usePet(info.id) }) { Text(L.pets.settings.use) }
                    }
                }
            }
        }
    }

    if (!LocalSettingsPresented.current) return
    val detail = all.firstOrNull { it.key == detailKey }
    val removal = packs.firstOrNull { it.id == deleting }
    val replacement = all.firstOrNull { it.key == replacing }
    val pendingSource = sources.firstOrNull { it.key == removingSource && !it.builtIn }
    when {
        pendingSource != null -> SettingsRemoval(L.pets.store.removeSource(pendingSource.name), L.settings.alpha.removeSource,
            cancel = { removingSource = null }) {
            removingSource = null
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { PetStore.removeSource(pendingSource.key) } }
                    .onSuccess { if (sourceFilter == pendingSource.key) sourceFilter = "" }
                    .onFailure { error = L.pets.store.sourceError(pendingSource.name, it.message ?: L.common.failed) }
            }
        }
        replacement != null -> AlertDialog(
            onDismissRequest = { replacing = null },
            title = { Text(L.pets.store.replaceConfirm(packs.firstOrNull { it.id == replacement.id }?.name ?: replacement.name)) },
            text = { Text(L.pets.store.replaceHint) },
            confirmButton = { Button(onClick = { replacing = null; install(replacement) }) { Text(L.pets.store.replace) } },
            dismissButton = { TextButton(onClick = { replacing = null }) { Text(L.common.cancel) } }
        )
        removal != null -> SettingsRemoval(L.pets.packs.deleteConfirm(removal.name), L.pets.packs.deleteSub,
            cancel = { deleting = null }) {
            deleting = null
            detailKey = null
            scope.launch { if (!deletePetPack(context, removal.id)) error = L.pets.packs.deleteFailed }
        }
        detail != null -> StoreDetail(
            e = detail,
            state = PetStore.stateOf(detail, packs),
            info = packs.firstOrNull { it.id == detail.id },
            inUse = settings?.kind == PetKind.PACK && settings.packId == detail.id,
            progress = busy[detail.key],
            onGet = { get(detail) },
            onUse = { usePet(detail.id); detailKey = null },
            onRemove = { deleting = detail.id },
            onEdit = { detailKey = null; edit("pack:" + detail.id) },
            onClose = { detailKey = null }
        )
        adding -> AddSourceDialog(onDismiss = { adding = false })
        error != null -> AlertDialog(onDismissRequest = { error = null }, text = { Text(error.orEmpty()) },
            confirmButton = { TextButton({ error = null }) { Text(L.common.close) } })
        manage -> SettingsSheet({ manage = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                SettingsGroupLabel(L.settings.alpha.sources)
                sources.forEach { source ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(source.name, Modifier.weight(1f))
                        if (!source.builtIn) IconButton({ removingSource = source.key }) {
                            Icon(Icons.Outlined.Close, L.pets.store.removeSource(source.name))
                        }
                    }
                    SettingsRule()
                }
                TextButton({ adding = true }, Modifier.searchableSetting(SettingsSection.PET_STORE,
                    L.pets.store.addSource, keywords = "repository github index")) { Text(L.pets.store.addSource) }
                SearchableSetting(SettingsSection.PET_STORE, L.pets.store.shareTitle, hint = L.pets.store.shareSub) { RepoCard() }
            }
        }
    }
}

/** Where the lists come from, how fresh they are, errors, Refresh; and what an empty tab means. */
@Composable
private fun StoreStatus(
    sources: List<PetStore.Source>,
    catalogs: Map<String, PetStore.Catalog>,
    refreshing: Boolean,
    empty: Boolean,
    page: Int,
    onManage: () -> Unit,
    onRefresh: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        SettingsActions(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(onManage, Modifier.searchableSetting(SettingsSection.PET_STORE, L.settings.alpha.manageSources)) {
                Text(L.settings.alpha.manageSources)
            }
            TextButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.searchableSetting(SettingsSection.PET_STORE,
                L.pets.store.refresh, keywords = "pet store reload")) {
                if (refreshing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(L.pets.store.refresh)
            }
        }
        Spacer(Modifier.height(6.dp))
        sources.forEach { s ->
            catalogs[s.key]?.error?.let { err ->
                Text(L.pets.store.sourceError(s.name, err), fontSize = 12.sp, lineHeight = 16.sp, color = ai.antigem.theme.AppColors.warning)
            }
        }
        if (empty && !refreshing) {
            Spacer(Modifier.height(24.dp))
            Text(
                when (page) {
                    TAB_INSTALLED -> L.pets.store.emptyInstalled
                    TAB_UPDATES -> if (sources.any { catalogs[it.key]?.error != null }) L.pets.store.offline else L.pets.store.emptyUpdates
                    else -> L.pets.store.emptyAll
                },
                fontSize = 13.sp, color = muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Where the store's pets live: the AntiGem Pets repository on GitHub, how to make and share your own pet there. */
@Composable
private fun RepoCard() {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(L.pets.store.shareTitle, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(L.pets.store.shareSub, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(modifier = Modifier.searchableSetting(SettingsSection.PET_STORE, L.pets.store.openGithub), onClick = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${PetStore.DEFAULT_REPO}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }) { Text(L.pets.store.openGithub) }
    }
}

@Composable
private fun StorePicture(e: PetStore.Entry, modifier: Modifier) {
    val context = LocalContext.current
    var visible by remember(e.key) { mutableStateOf(false) }
    Box(
        modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty },
        contentAlignment = Alignment.Center
    ) {
        if (visible && LocalSettingsReady.current && e.previewUrl.isNotEmpty()) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context).data(e.previewUrl).crossfade(true).build(),
                contentDescription = e.name,
                contentScale = ContentScale.Fit,
                filterQuality = if (e.pixelArt) FilterQuality.None else FilterQuality.Low,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
        } else {
            Icon(ai.antigem.ui.settings.home.SettingsHomeIcons.Paw, e.name, Modifier.size(24.dp))
        }
    }
}

@Composable
private fun StoreCard(
    e: PetStore.Entry,
    state: PetStore.State,
    inUse: Boolean,
    progress: Float?,
    onOpen: () -> Unit,
    onGet: () -> Unit,
    onUse: () -> Unit
) {
    val shape = RoundedCornerShape(SettingsCorner)
    Column(
        Modifier
            .clip(shape)
            .background(settingsCardColor()).settingsFocusRing()
            .clickable(onClick = onOpen)
            .padding(bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StorePicture(e, Modifier.fillMaxWidth().height(116.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            e.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Text(
            listOfNotNull(e.authors.firstOrNull(), sizeLabel(e.size)).joinToString(" · "), fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp)
        )
        Spacer(Modifier.height(8.dp))
        StoreButton(state, inUse, progress, onGet, onUse, Modifier.padding(horizontal = 10.dp).fillMaxWidth())
    }
}

/** Get / downloading / Use / In use / Update / Replace (a pet with this id from somewhere else is installed). */
@Composable
private fun StoreButton(state: PetStore.State, inUse: Boolean, progress: Float?, onGet: () -> Unit, onUse: () -> Unit, modifier: Modifier) {
    val small = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    when {
        progress != null -> Column(modifier.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
            Text(L.pets.store.downloading((progress * 100).toInt()), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        state == PetStore.State.GET -> Button(onClick = onGet, modifier = modifier.heightIn(min = 48.dp), contentPadding = small) { Text(L.pets.store.get, fontSize = 12.5.sp) }
        state == PetStore.State.UPDATE -> Button(onClick = onGet, modifier = modifier.heightIn(min = 48.dp), contentPadding = small) { Text(L.pets.store.update, fontSize = 12.5.sp) }
        state == PetStore.State.OTHER -> TextButton(onClick = onGet, modifier = modifier.heightIn(min = 48.dp), contentPadding = small) { Text(L.pets.store.replace, fontSize = 12.5.sp) }
        inUse -> Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Text(L.pets.settings.inUse, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        }
        else -> TextButton(onClick = onUse, modifier = modifier.heightIn(min = 48.dp), contentPadding = small) { Text(L.pets.settings.use, fontSize = 12.5.sp) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreDetail(
    e: PetStore.Entry,
    state: PetStore.State,
    info: PackInfo?,
    inUse: Boolean,
    progress: Float?,
    onGet: () -> Unit,
    onUse: () -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(e.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StorePicture(e, Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(SettingsCorner)))
                Spacer(Modifier.height(10.dp))
                if (e.description.isNotBlank()) Text(e.description, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(8.dp))
                val by = e.authors.joinToString(", ")
                if (by.isNotEmpty()) Text(L.pets.packs.by(by), fontSize = 12.5.sp, color = muted)
                Text(listOfNotNull(L.pets.store.version(e.version), e.license, sizeLabel(e.size)).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.5.sp, color = muted)
                Text(L.pets.store.stats(e.animations, e.frames, e.states.size), fontSize = 12.5.sp, color = muted)
                if (info != null && info.storeVersion.isNotEmpty()) {
                    Text(L.pets.store.installedVersion(info.storeVersion), fontSize = 12.5.sp, color = muted)
                }
                if (info != null && state != PetStore.State.OTHER) {
                    TextButton(onClick = onEdit) { Text(L.pets.settings.customizeName(info.name)) }
                    if (state == PetStore.State.UPDATE && !inUse) {
                        TextButton(onClick = onUse) { Text(L.pets.settings.useName(info.name)) }
                    }
                }
                if (e.tags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        e.tags.forEach { t ->
                            Text("#$t", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TextButton(
                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                    contentPadding = PaddingValues(0.dp)
                ) { Text(L.pets.store.viewSource(e.source.name), fontSize = 12.5.sp) }
                if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            when {
                progress != null -> {}
                state == PetStore.State.GET -> Button(onClick = onGet) { Text(L.pets.store.get) }
                state == PetStore.State.UPDATE -> Button(onClick = onGet) { Text(L.pets.store.update) }
                state == PetStore.State.OTHER -> Button(onClick = onGet) { Text(L.pets.store.replace) }
                inUse -> TextButton(onClick = onClose) { Text(L.common.close) }
                else -> Button(onClick = onUse) { Text(L.pets.settings.use) }
            }
        },
        dismissButton = {
            SettingsActions(horizontalArrangement = Arrangement.End) {
                if (state in listOf(PetStore.State.INSTALLED, PetStore.State.UPDATE) && progress == null) TextButton(onClick = onRemove) { Text(L.pets.packs.delete, color = MaterialTheme.colorScheme.error) }
                if (!(inUse && state == PetStore.State.INSTALLED)) TextButton(onClick = onClose) { Text(L.common.close) }
            }
        }
    )
}

@Composable
private fun AddSourceDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.pets.store.addTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L.pets.store.addSub, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; error = null },
                    singleLine = true,
                    placeholder = { Text(L.pets.store.example) },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = link.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    runCatching { PetStore.addSource(link).getOrThrow() }
                        .onSuccess { onDismiss() }
                        .onFailure { error = L.pets.store.addFailed(it.message ?: L.common.failed) }
                    busy = false
                }
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(L.pets.store.add)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

private fun sizeLabel(bytes: Long): String? = when {
    bytes <= 0 -> null
    bytes < 1024 * 1024 -> L.pets.store.kilobytes((bytes + 1023) / 1024)
    else -> L.pets.store.megabytes("%.1f".format(bytes / 1048576.0))
}
