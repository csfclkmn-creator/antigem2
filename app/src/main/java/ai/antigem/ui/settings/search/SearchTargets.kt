package ai.antigem.ui.settings.search

import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsSection
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester

/** A token is scoped to one result visit. Static IDs come from generateSettingsIndex,
 * dynamic IDs are the entity keys, never the displayed (possibly duplicate) names. */
internal data class SearchTarget(
    val section: SettingsSection,
    val id: String,
    val page: String?,
    val title: String,
    val token: Long,
    val row: String = id.substringAfter('/'),
    val dependency: String? = null,
    val generatedRow: Int? = null,
    val keywords: String? = null
) {
    // Re-read the tagged accessor after a locale swap. The saved label is never
    // used as a route, item key or subpage identifier.
    fun matches(label: String, tags: String?): Boolean {
        if (dependency != null) return title == label
        if (keywords != null && keywords != tags.orEmpty().replace('\t', ' ').replace('\n', ' ')) return false
        return (generatedRow?.let { GeneratedSettingsIndex.title(it) } ?: title) == label
    }
}

internal val LocalSettingsSearchNav = compositionLocalOf<SettingsSearchNav?> { null }

internal class SettingsSearchNav {
    val titleFocus = FocusRequester()
    var target by mutableStateOf<SearchTarget?>(null)
    var titleVisit by mutableStateOf<Long?>(null)
    var unavailableVisit by mutableStateOf<Long?>(null)
    var backToResults by mutableStateOf(false)

    fun clear() {
        target = null
        titleVisit = null
        unavailableVisit = null
    }

    fun consume(token: Long) {
        if (target?.token == token) target = null
    }

    fun missing(t: SearchTarget) {
        if (target != t) return
        target = null
        titleVisit = t.token
        unavailableVisit = t.token
    }

    companion object {
        const val TARGET_MARK = "settings-search-target"
        const val SEARCH_MARK = "settings-search-button"
        const val PAGE_TITLE_MARK = "settings-page-title"
    }
}

/** Called by the owner of a conditional group, after its actual state is known. */
@Composable
internal fun searchDependency(hidden: Boolean, key: String, title: String, matches: (String) -> Boolean) {
    val nav = LocalSettingsSearchNav.current ?: return
    val target = nav.target ?: return
    if (hidden && matches(target.row) && target.row != key) {
        SideEffect {
            if (nav.target == target) nav.target = target.copy(row = key, title = title, dependency = title)
        }
    }
}

@Composable
internal fun missingSearchItem(missing: Boolean) {
    val nav = LocalSettingsSearchNav.current ?: return
    val target = nav.target ?: return
    if (missing && LocalSettingsReady.current) LaunchedEffect(target) { nav.missing(target) }
}
