package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

@Composable
internal fun PetCollection(s: PetSettings, update: PetUpdate, edit: (String) -> Unit, open: (SettingsSection) -> Unit) {
    val packs = PetPacks.packs.homeValue()
    val builtIn = PetKind.drawn
    val listed = PetPacks.listed.homeValue()
    SettingsList {
        item("links") {
            ai.antigem.ui.settings.home.DirectoryLinks(SettingsSection.PET_ADD to ai.antigem.ui.settings.home.SettingsHomeIcons.Add,
                SettingsSection.PET_STORE to ai.antigem.ui.settings.home.SettingsHomeIcons.Store, open = open)
            Spacer(Modifier.height(SettingsGap))
        }
        itemsIndexed(builtIn, key = { _, kind -> kind.id }) { index, kind ->
            SettingsCardRow(index, builtIn.size) {
                PetRecord(s.look(kind).name(kind), s.kind == kind, { edit(kind.id) }, { update { it.copy(kind = kind) } }) {
                    SettingsPetSample(kind, s.look(kind), zoom = .68f, interactive = false, haptics = false,
                        packId = null, packLook = s.packLook(), workAnim = s.workAnim, live = false)
                }
            }
        }
        item("pictures") {
            Spacer(Modifier.height(SettingsGap))
            SettingsGroupLabel(L.pets.packs.title)
            if (packs.isEmpty()) SettingsCardRow { Text(if (listed) L.pets.settings.noPacks else L.common.loading, Modifier.padding(16.dp)) }
        }
        itemsIndexed(packs, key = { _, pack -> "pack:" + pack.id }) { index, info ->
            SettingsCardRow(index, packs.size) {
                PetRecord(s.packLook(info.id).nickname.trim().ifEmpty { info.name }, s.usesPack && s.packId == info.id,
                    { edit("pack:" + info.id) }, { update { it.withPack(info.id) } }) {
                    PackThumb(info, Modifier.size(56.dp))
                }
            }
        }
    }
}

@Composable
private fun PetRecord(name: String, selected: Boolean, edit: () -> Unit, use: () -> Unit, art: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).settingsFocusRing().clickable(onClickLabel = L.pets.settings.customizeName(name), onClick = edit)
            .heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { art() }
            Text(name, style = MaterialTheme.typography.titleMedium)
        }
        if (selected) Icon(Icons.Filled.CheckCircle, L.pets.settings.inUse, tint = MaterialTheme.colorScheme.primary)
        else TextButton(use) { Text(L.pets.settings.use) }
    }
}

/** A pack's thumbnail (its first idle picture), decoded off the main thread. */
@Composable
internal fun PackThumb(info: ai.antigem.ui.components.pet.pack.PackInfo, modifier: Modifier) {
    var visible by remember(info.id) { mutableStateOf(false) }
    Box(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }, contentAlignment = Alignment.Center) {
        if (visible && LocalSettingsReady.current) {
            val img by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, info.thumb, info.importedAt) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    info.thumb?.let { file -> runCatching { android.graphics.BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull() }
                }
            }
            val bmp = img
            if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                filterQuality = if (info.pixelArt) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Low)
            else Icon(ai.antigem.ui.settings.home.SettingsHomeIcons.Paw, null)
        }
    }
}

