package ai.antigem.ui.settings.appearance

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.PetSession
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.components.pet.pack.PetStore
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.navigation.SettingsRoute
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

internal typealias PetUpdate = ((PetSettings) -> PetSettings) -> Unit

internal class PetPreferences(
    private val prefs: AuthPreferences,
    private val scope: CoroutineScope
) {
    // Keep the last sample across child pages. No collection until a pet page needs it.
    val values by lazy {
        combine(prefs.isGemmyEnabled.distinctUntilChanged(), prefs.petSettingsJson.distinctUntilChanged()) { enabled, json ->
            enabled to PetSettings.fromJson(json)
        }.stateIn(scope, SharingStarted.WhileSubscribed(), null)
    }

    fun update(change: (PetSettings) -> PetSettings) {
        scope.launch { prefs.updatePetSettingsJson { old -> change(PetSettings.fromJson(old)).toJson() } }
    }

    fun show(value: Boolean) {
        scope.launch {
            prefs.setGemmyEnabled(value)
            prefs.setHasSeenGemmyIntro(true)
            if (value) PetSession.hidden.value = false
        }
    }
}

@Composable
internal fun PetDestination(
    prefs: PetPreferences,
    route: SettingsRoute, open: (SettingsSection) -> Unit, edit: (String) -> Unit,
    done: () -> Unit, back: () -> Unit, gone: () -> Unit
) {
    if (route.section == PET_STORE) {
        PetStoreScreen(edit)
        return
    }
    val values = prefs.values.collectAsState().value
    if (values == null) {
        SettingsList { item { SettingsStatus(SettingsState.Busy, L.common.loading) } }
        return
    }
    val (enabled, s) = values
    when (route.section) {
        PETS -> PetsPage(prefs, enabled, s, open, edit)
        MY_PETS -> PetCollection(s, prefs::update, edit, open)
        PET_ADD -> AddPetPage(prefs::update, done) { open(PET_STORE) }
        PET_BEHAVIOR -> PetBehavior(s, prefs::update)
        PET_OUTSIDE -> PetOutside(s, enabled, prefs::update)
        PET_POWER -> PetPowerPage(s, prefs::update)
        PET_EDIT -> {
            val id = (route as SettingsRoute.Pet).id
            val kind = PetKind.entries.firstOrNull { it != PetKind.PACK && it.id == id }
            when {
                id.startsWith("pack:") -> PackEditScreen(id.removePrefix("pack:"), s, prefs::update, back) { open(PET_STORE) }
                kind != null -> PetEditScreen(kind, s, prefs::update)
                LocalSettingsReady.current -> LaunchedEffect(id) { gone() }
            }
        }
        else -> error("Unexpected pet destination")
    }
}

@Composable
private fun PetsPage(prefs: PetPreferences, enabled: Boolean, s: PetSettings, open: (SettingsSection) -> Unit, edit: (String) -> Unit) {
    val hidden = PetSession.hidden.homeValue()
    val packs = PetPacks.packs.homeValue()
    val listed = PetPacks.listed.homeValue()
    val missing = listed && s.kind == PetKind.PACK && packs.none { it.id == s.packId }
    searchDependency(!hidden || !enabled, "pets.settings.showPet", L.pets.settings.showPet) {
        it == "pets.settings.showNow"
    }
    SettingsForm {
        part("current", "pet", "pets.settings.showPet", "pets.settings.showNow") {
            SettingsCardRow {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!missing) {
                        SettingsPetSample(s.kind, s.look(), zoom = .95f, modifier = Modifier.alpha(if (enabled) 1f else .45f),
                            packId = s.packId.takeIf { s.usesPack }, packLook = s.packLook(), workAnim = s.workAnim,
                            interactive = false, haptics = false, live = LocalSettingsReady.current && enabled)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (missing) L.pets.packs.missing else s.displayName(), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = {
                            if (missing) open(MY_PETS) else edit(if (s.usesPack) "pack:${s.packId}" else s.kind.id)
                        }) { Text(if (missing) L.pets.settings.collection else L.pets.settings.customize) }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PETS, L.pets.settings.showPet, hint = L.pets.settings.showPetSub,
                    keywords = "gemmy companion buddy animal") {
                    SettingsSwitch(L.pets.settings.showPet, enabled, prefs::show)
                }
                if (hidden && enabled) SearchableSetting(SettingsSection.PETS, L.pets.settings.showNow) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L.pets.settings.hiddenNow, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { PetSession.hidden.value = false }) { Text(L.pets.settings.showNow) }
                    }
                }
            }
        }
        part("pets", "links") {
            with(ai.antigem.ui.settings.home.SettingsHomeIcons) {
                ai.antigem.ui.settings.home.DirectoryLinks(MY_PETS to Paw, PET_ADD to Add, PET_STORE to Store, open = open)
            }
        }
        part("options", "links") {
            with(ai.antigem.ui.settings.home.SettingsHomeIcons) {
                ai.antigem.ui.settings.home.DirectoryLinks(PET_BEHAVIOR to Appearance, PET_OUTSIDE to Connections,
                    PET_POWER to Power, open = open)
            }
        }
    }
}

/** Both deletion entry points finish the selection repair before leaving the editor. */
internal suspend fun deletePetPack(context: android.content.Context, id: String): Boolean {
    val prefs = AuthPreferences(context.applicationContext)
    return kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        runCatching {
            if (!PetPacks.delete(id)) return@runCatching false
            prefs.updatePetSettingsJson { old ->
                val pet = PetSettings.fromJson(old)
                if (pet.usesPack && pet.packId == id) pet.copy(kind = PetKind.GEMMY).toJson() else old
            }
            true
        }.getOrDefault(false)
    }
}
