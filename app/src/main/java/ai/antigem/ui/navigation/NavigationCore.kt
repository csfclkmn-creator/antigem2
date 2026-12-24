package ai.antigem.ui.navigation

import ai.antigem.AppViewMode
import ai.antigem.domain.model.AgentKind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.Serializable

internal data class ChatTarget(val id: String, val agent: AgentKind, val team: String? = null)

/**
 * Stable string codec for persisted navigation routes and deep links.
 * Never parses or persists [AppViewMode.ordinal].
 */
internal object RouteCodec {
    val DESKTOP_EXCLUDED_MODES: Set<AppViewMode> = setOf(AppViewMode.BROWSER)

    val DESKTOP_EXCLUDED_SETTINGS_SECTIONS: Set<String> = setOf(
        "BROWSER",
        "MINI_APPS",
        "MINI_APP_DEVELOPER",
        "MINIAPPS",
        "UBUNTU_CHROOT",
        "UBUNTU_SESSION",
        "UBUNTU_STORAGE",
        "UBUNTU_NETWORK",
        "UBUNTU_PACKAGES",
        "UBUNTU_BACKUP",
        "UBUNTU_MAINTENANCE",
        "SHIZUKU",
        "TERMUX",
        "ANDROID_AUTOMATION",
        "FLOATING_BUBBLE",
        "HOME_SCREEN",
        "REA_GROUPS",
    )

    fun serializeViewMode(mode: AppViewMode): String = mode.name

    /** Exact enum-name match only. Rejects ordinals ("0", "3"), unknown names and blank strings. */
    fun parseViewMode(raw: String?): AppViewMode? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.all(Char::isDigit)) return null
        return AppViewMode.entries.find { it.name == text }
    }

    fun parseAgentKind(raw: String?): AgentKind? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.all(Char::isDigit)) return null
        return AgentKind.entries.find { it.name.equals(text, ignoreCase = true) }
    }

    fun validateDesktopViewMode(raw: String?, enabledModes: Set<AppViewMode>): AppViewMode? {
        val mode = parseViewMode(raw) ?: return null
        if (mode in DESKTOP_EXCLUDED_MODES) return null
        return mode.takeIf { it in enabledModes }
    }

    fun validateDesktopSettingsSection(raw: String?, enabledSections: Set<String>): String? {
        val normalized = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (normalized.all(Char::isDigit)) return null
        if (normalized in DESKTOP_EXCLUDED_SETTINGS_SECTIONS) return null
        if ("BROWSER" in normalized || "MINI_APP" in normalized || "MINIAPP" in normalized) return null
        return normalized.takeIf { it in enabledSections }
    }

    fun isSafeIdentifier(raw: String?, maxLength: Int = 256): Boolean {
        if (raw.isNullOrBlank() || raw.length > maxLength) return false
        return raw.none { it.isISOControl() || it == '\u0000' }
    }
}

/**
 * Pure portable representation of `antigem://` deep links (mirrors Android [ai.antigem.data.homescreen.HomeLinks]).
 */
internal sealed interface AppDeepLink {
    data class Chat(val agent: AgentKind, val id: String) : AppDeepLink
    data class Reply(val agent: AgentKind, val id: String) : AppDeepLink
    data class NewChat(val agent: AgentKind?) : AppDeepLink
    data class OpenPage(val modeName: String) : AppDeepLink
    data class Settings(val section: String? = null) : AppDeepLink
    data class TeamChat(val id: String) : AppDeepLink
    data object TeamNeeds : AppDeepLink
    data class RunEntry(val id: String) : AppDeepLink
    data class Web(val url: String) : AppDeepLink
    data object MiniApps : AppDeepLink
    data class AndroidOnly(val kind: String) : AppDeepLink
}

/** Pure JVM parser for `antigem://` and `conversation://` deep links (no `android.net.Uri`). */
internal object DeepLinkCodec {
    private const val SCHEME = "antigem"

    fun parse(rawUri: String?): AppDeepLink? {
        val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != SCHEME) return null
        val authority = uri.authority?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val segments = uri.rawPath
            .orEmpty()
            .split('/')
            .filter { it.isNotEmpty() }
            .map { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val query = parseQuery(uri.rawQuery)

        return when (authority) {
            "chat" -> {
                val agent = RouteCodec.parseAgentKind(segments.getOrNull(0)) ?: return null
                val id = segments.getOrNull(1)?.takeIf { RouteCodec.isSafeIdentifier(it) } ?: return null
                AppDeepLink.Chat(agent, id)
            }
            "reply" -> {
                val agent = RouteCodec.parseAgentKind(segments.getOrNull(0)) ?: return null
                val id = segments.getOrNull(1)?.takeIf { RouteCodec.isSafeIdentifier(it) } ?: return null
                AppDeepLink.Reply(agent, id)
            }
            "new" -> {
                val rawAgent = segments.getOrNull(0)
                val agent = when {
                    rawAgent.isNullOrBlank() || rawAgent.equals("default", ignoreCase = true) -> null
                    else -> RouteCodec.parseAgentKind(rawAgent) ?: return null
                }
                AppDeepLink.NewChat(agent)
            }
            "page" -> {
                val page = segments.getOrNull(0)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
                AppDeepLink.OpenPage(page)
            }
            "settings" -> {
                val section = segments.getOrNull(0)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                AppDeepLink.Settings(section)
            }
            "team" -> {
                val id = segments.getOrNull(0)?.takeIf { RouteCodec.isSafeIdentifier(it) } ?: return null
                AppDeepLink.TeamChat(id)
            }
            "team-needs" -> AppDeepLink.TeamNeeds
            "run" -> {
                val id = segments.getOrNull(0)?.takeIf { RouteCodec.isSafeIdentifier(it) } ?: return null
                AppDeepLink.RunEntry(id)
            }
            "web" -> {
                val url = query["u"]?.takeIf { it.isNotBlank() } ?: return null
                AppDeepLink.Web(url)
            }
            "miniapps", "mini-apps", "mini_apps" -> AppDeepLink.MiniApps
            "script", "terminal-window", "voice", "jarvis", "float" -> AppDeepLink.AndroidOnly(authority)
            else -> null
        }
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
            val decodedValue = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            out[decodedKey] = decodedValue
        }
        return out
    }
}

internal sealed interface DesktopDeepLinkDecision {
    data class Accept(val link: AppDeepLink) : DesktopDeepLinkDecision
    data class Reject(val reason: Reason) : DesktopDeepLinkDecision

    enum class Reason {
        INVALID_URI,
        BROWSER_EXCLUDED,
        MINI_APPS_EXCLUDED,
        ANDROID_ONLY,
        FEATURE_DISABLED,
        UNKNOWN_DESTINATION,
    }
}

/**
 * Enforces desktop platform boundaries on incoming links:
 * Browser and Mini Apps destinations can NEVER be opened or restored on desktop.
 */
internal object DesktopDeepLinkPolicy {
    fun evaluate(
        rawUri: String?,
        enabledModes: Set<AppViewMode>,
        enabledAgents: Set<AgentKind>,
        enabledSettingsSections: Set<String>,
    ): DesktopDeepLinkDecision {
        val parsed = DeepLinkCodec.parse(rawUri)
            ?: return DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.INVALID_URI)
        return when (parsed) {
            is AppDeepLink.Web -> DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED)
            AppDeepLink.MiniApps -> DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED)
            is AppDeepLink.AndroidOnly -> DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.ANDROID_ONLY)
            is AppDeepLink.Chat -> {
                if (parsed.agent !in enabledAgents) DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
                else DesktopDeepLinkDecision.Accept(parsed)
            }
            is AppDeepLink.Reply -> {
                if (parsed.agent !in enabledAgents) DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
                else DesktopDeepLinkDecision.Accept(parsed)
            }
            is AppDeepLink.NewChat -> {
                if (parsed.agent != null && parsed.agent !in enabledAgents) {
                    DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
                } else {
                    DesktopDeepLinkDecision.Accept(parsed)
                }
            }
            is AppDeepLink.OpenPage -> {
                when (parsed.modeName) {
                    "BROWSER" -> DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED)
                    "MINIAPPS", "MINI_APPS", "MINI-APPS" -> DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED)
                    else -> {
                        val mode = RouteCodec.parseViewMode(parsed.modeName)
                            ?: return DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.UNKNOWN_DESTINATION)
                        if (mode in RouteCodec.DESKTOP_EXCLUDED_MODES) {
                            DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED)
                        } else if (mode !in enabledModes) {
                            DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
                        } else {
                            DesktopDeepLinkDecision.Accept(parsed)
                        }
                    }
                }
            }
            is AppDeepLink.Settings -> {
                val requested = parsed.section
                if (requested == null) {
                    DesktopDeepLinkDecision.Accept(AppDeepLink.Settings("MAIN"))
                } else if ("BROWSER" in requested) {
                    DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED)
                } else if ("MINI_APP" in requested || "MINIAPP" in requested) {
                    DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED)
                } else {
                    val valid = RouteCodec.validateDesktopSettingsSection(requested, enabledSettingsSections)
                    if (valid != null) DesktopDeepLinkDecision.Accept(AppDeepLink.Settings(valid))
                    else DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
                }
            }
            is AppDeepLink.TeamChat, AppDeepLink.TeamNeeds -> {
                if (AppViewMode.TEAMS in enabledModes) DesktopDeepLinkDecision.Accept(parsed)
                else DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
            }
            is AppDeepLink.RunEntry -> {
                if (AppViewMode.RUN in enabledModes) DesktopDeepLinkDecision.Accept(parsed)
                else DesktopDeepLinkDecision.Reject(DesktopDeepLinkDecision.Reason.FEATURE_DISABLED)
            }
        }
    }
}

/**
 * Persisted identifier-only navigation visit record for desktop window state.
 * Never stores ordinals, UI managers, full transcripts, or transient search queries.
 */
@Serializable
internal data class SavedVisitRecord(
    val id: Long,
    val pane: String,
    val settingsSection: String? = null,
    val fromDrawer: Boolean = false,
    val chatId: String? = null,
    val chatAgent: String? = null,
    val teamId: String? = null,
    val drawerOpen: Boolean = false,
    val workspacePath: String? = null,
)

/**
 * Portable caller-history visit used by desktop navigation (and shared navigation tests).
 * Keeps [anchor] in memory only; never serialized.
 */
internal class NavigationEntry(
    val id: Long,
    val pane: AppViewMode,
    initialSettingsSection: String? = null,
    val fromDrawer: Boolean = false,
) {
    var settingsSection by mutableStateOf(initialSettingsSection)
    var chat: ChatTarget? = null
    var drawerOpen: Boolean = false
    var workspacePath: String? = null
    var anchor: HistoryListAnchor? = null
    val isSettings: Boolean get() = settingsSection != null
}

/**
 * Pure caller-history stack matching Android [WindowHistory] invariants:
 * - Monotonic unique visit IDs; stale [pop] completions are inert.
 * - Exact caller restoration across panes, chats, drawers, and nested Settings visits.
 * - Unsupported or disabled modes are stripped safely without exposing invalid callers under Settings.
 */
internal class NavigationStack(
    initial: AppViewMode = AppViewMode.CHAT,
    private val supported: (AppViewMode) -> Boolean,
    restored: List<NavigationEntry> = emptyList(),
) {
    private val visits = mutableStateListOf<NavigationEntry>().apply {
        addAll(restored.filter { supported(it.pane) })
        if (isEmpty()) add(NavigationEntry(1L, initial.takeIf(supported) ?: AppViewMode.CHAT))
    }
    private var nextId: Long = (visits.maxOfOrNull { it.id } ?: 0L).coerceAtLeast(1L) + 1L

    val top: NavigationEntry get() = visits.last()
    val pane: AppViewMode get() = top.pane
    val activeMode: AppViewMode? get() = pane.takeUnless { top.isSettings }
    val stack: List<NavigationEntry> get() = visits.toList()
    val chatVisit: NavigationEntry? get() = visits.lastOrNull { !it.isSettings && it.pane == AppViewMode.CHAT }
    val settingsVisits: List<NavigationEntry> get() = visits.filter { it.isSettings }
    val hasCaller: Boolean get() = visits.size > 1
    val nextVisitId: Long get() = nextId
    val caller: NavigationEntry? get() = visits.getOrNull(visits.lastIndex - 1)

    fun push(mode: AppViewMode, chat: ChatTarget? = null, workspacePath: String? = null): Boolean {
        if (!supported(mode)) return false
        if (activeMode == mode &&
            (chat == null || chat == top.chat) &&
            (workspacePath == null || workspacePath == top.workspacePath)
        ) return false
        visits.add(
            NavigationEntry(nextId++, mode).also {
                it.chat = chat
                it.workspacePath = workspacePath
            }
        )
        return true
    }

    fun settings(section: String, fromDrawer: Boolean = false) {
        if (top.isSettings) {
            top.settingsSection = section
        } else {
            visits.add(NavigationEntry(nextId++, pane, section, fromDrawer))
        }
    }

    /** Consume exactly the visit that initiated the action. A stale completion is inert. */
    fun pop(expected: Long): Boolean {
        if (top.id != expected || !hasCaller) return false
        visits.removeAt(visits.lastIndex)
        return true
    }

    /** Removes visits for disabled/unsupported modes while keeping active Settings safely rebased. */
    fun removeUnsupported(isSupported: (AppViewMode) -> Boolean = supported) {
        if (visits.all { isSupported(it.pane) }) return
        var underlying = AppViewMode.CHAT
        val kept = mutableListOf<NavigationEntry>()
        for (visit in visits) {
            if (isSupported(visit.pane)) {
                kept.add(visit)
                if (!visit.isSettings) underlying = visit.pane
            } else if (visit.isSettings) {
                if (kept.isEmpty()) kept.add(NavigationEntry(nextId++, underlying))
                kept.add(NavigationEntry(visit.id, underlying, visit.settingsSection, visit.fromDrawer))
            }
        }
        if (kept.isEmpty()) kept.add(NavigationEntry(nextId++, AppViewMode.CHAT))
        visits.clear()
        visits.addAll(kept)
    }

    fun toSavedRecords(maxEntries: Int = MAX_SAVED_VISITS): List<SavedVisitRecord> =
        visits.takeLast(maxEntries.coerceAtLeast(1)).map { entry ->
            SavedVisitRecord(
                id = entry.id,
                pane = RouteCodec.serializeViewMode(entry.pane),
                settingsSection = entry.settingsSection,
                fromDrawer = entry.fromDrawer,
                chatId = entry.chat?.id,
                chatAgent = entry.chat?.agent?.name,
                teamId = entry.chat?.team,
                drawerOpen = entry.drawerOpen,
                workspacePath = entry.workspacePath,
            )
        }

    companion object {
        const val MAX_SAVED_VISITS = 24

        data class RestoreResult(
            val entries: List<NavigationEntry>,
            val droppedUnsupported: Boolean,
        )

        /**
         * Validates persisted records strictly:
         * - Rejects unknown modes, numeric ordinals, and excluded desktop modes (e.g., BROWSER, MINI_APPS).
         * - Rejects unknown/forbidden settings sections.
         * - Guarantees unique positive visit IDs and safe fallback when all entries are rejected.
         */
        fun restoreEntries(
            records: List<SavedVisitRecord>,
            enabledModes: Set<AppViewMode>,
            enabledSettingsSections: Set<String>,
            enabledAgents: Set<AgentKind> = AgentKind.entries.toSet(),
        ): RestoreResult {
            var dropped = false
            val restored = mutableListOf<NavigationEntry>()
            val seenIds = HashSet<Long>()
            var fallbackId = 1L

            for (record in records.takeLast(MAX_SAVED_VISITS)) {
                val mode = RouteCodec.validateDesktopViewMode(record.pane, enabledModes)
                if (mode == null) {
                    dropped = true
                    continue
                }
                val section = if (record.settingsSection != null) {
                    val valid = RouteCodec.validateDesktopSettingsSection(record.settingsSection, enabledSettingsSections)
                    if (valid == null) {
                        dropped = true
                        continue
                    }
                    valid
                } else null

                val id = if (record.id > 0L && seenIds.add(record.id)) {
                    record.id
                } else {
                    while (!seenIds.add(fallbackId)) fallbackId++
                    fallbackId++
                }
                val entry = NavigationEntry(id, mode, section, record.fromDrawer)
                val chatId = record.chatId?.takeIf { RouteCodec.isSafeIdentifier(it) }
                val chatAgent = RouteCodec.parseAgentKind(record.chatAgent)?.takeIf { it in enabledAgents }
                if (chatId != null && chatAgent != null) {
                    val teamId = record.teamId?.takeIf { RouteCodec.isSafeIdentifier(it) }
                    entry.chat = ChatTarget(chatId, chatAgent, teamId)
                } else if (record.chatId != null || record.chatAgent != null) {
                    dropped = true
                }
                entry.drawerOpen = record.drawerOpen
                entry.workspacePath = record.workspacePath?.takeIf { RouteCodec.isSafeIdentifier(it, 1024) }
                restored.add(entry)
            }
            return RestoreResult(restored, dropped)
        }
    }
}
