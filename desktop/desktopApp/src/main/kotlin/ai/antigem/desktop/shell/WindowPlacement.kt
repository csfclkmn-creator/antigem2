package ai.antigem.desktop.shell

import ai.antigem.AppViewMode
import ai.antigem.desktop.profile.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.navigation.NavigationStack
import ai.antigem.ui.navigation.RouteCodec
import ai.antigem.ui.navigation.SavedVisitRecord
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import kotlinx.serialization.Serializable

internal enum class DesktopLayoutMode {
    COMPACT,
    SPLIT,
    WIDE;

    companion object {
        const val SPLIT_MIN_WIDTH_DP = 720
        const val WIDE_MIN_WIDTH_DP = 1180

        fun forWidth(widthDp: Int): DesktopLayoutMode = when {
            widthDp < SPLIT_MIN_WIDTH_DP -> COMPACT
            widthDp < WIDE_MIN_WIDTH_DP -> SPLIT
            else -> WIDE
        }
    }
}

@Serializable
internal data class WorkspacePanelState(
    val sidebarWidthDp: Int = DEFAULT_SIDEBAR_WIDTH_DP,
    val sidebarExpanded: Boolean = true,
    val inspectorExpanded: Boolean = false,
    val inspectorWidthDp: Int = DEFAULT_INSPECTOR_WIDTH_DP,
) {
    fun clamped(): WorkspacePanelState = copy(
        sidebarWidthDp = sidebarWidthDp.coerceIn(MIN_SIDEBAR_WIDTH_DP, MAX_SIDEBAR_WIDTH_DP),
        inspectorWidthDp = inspectorWidthDp.coerceIn(MIN_INSPECTOR_WIDTH_DP, MAX_INSPECTOR_WIDTH_DP),
    )

    companion object {
        const val DEFAULT_SIDEBAR_WIDTH_DP = 280
        const val MIN_SIDEBAR_WIDTH_DP = 220
        const val MAX_SIDEBAR_WIDTH_DP = 420
        const val DEFAULT_INSPECTOR_WIDTH_DP = 300
        const val MIN_INSPECTOR_WIDTH_DP = 260
        const val MAX_INSPECTOR_WIDTH_DP = 460
    }
}

internal data class SanitizedPlacement(
    val placement: Placement,
    val layoutReset: Boolean,
)

@Serializable
internal data class Placement(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val profile: ProfileId? = null,
    val endpoint: EndpointId? = null,
    val peer: String? = null,
    val workspacePanels: Map<String, WorkspacePanelState> = emptyMap(),
    val navigation: List<SavedVisitRecord> = emptyList(),
    val selectedWorkspacePath: String? = null,
    val groupByWorkspace: Boolean = false,
    val showArchived: Boolean = false,
) {
    init {
        require((profile == null) == (endpoint == null))
        require(peer == null || profile != null && peer.matches(Regex("[0-9a-f]{64}")))
    }

    /** Work in AWT logical coordinates, including negative multi-monitor origins. */
    fun clamp(displays: List<Rectangle>): Placement {
        val visible = displays.filter { !it.isEmpty }
        val saved = Rectangle(x, y, width, height)
        fun area(screen: Rectangle): Long {
            val common = screen.intersection(saved)
            return if (common.isEmpty) 0 else common.width.toLong() * common.height
        }
        val screen = requireNotNull(visible.maxByOrNull(::area))
        val w = width.coerceAtLeast(380).coerceAtMost(screen.width)
        val h = height.coerceAtLeast(360).coerceAtMost(screen.height)
        val centered = area(screen) == 0L
        return copy(
            x = if (centered) screen.x + (screen.width - w) / 2 else x.coerceIn(screen.x, screen.x + screen.width - w),
            y = if (centered) screen.y + (screen.height - h) / 2 else y.coerceIn(screen.y, screen.y + screen.height - h),
            width = w, height = h,
        )
    }

    /**
     * Validate and sanitize saved layout and navigation identifiers without discarding profile bindings or bounds.
     * Rejects unknown routes, numeric ordinals, and excluded desktop destinations (Browser, Mini Apps).
     */
    fun sanitized(
        enabledModes: Set<AppViewMode>,
        enabledSettingsSections: Set<String>,
        enabledAgents: Set<AgentKind> = AgentKind.entries.toSet(),
    ): SanitizedPlacement {
        var reset = false
        val restored = NavigationStack.restoreEntries(
            records = navigation,
            enabledModes = enabledModes,
            enabledSettingsSections = enabledSettingsSections,
            enabledAgents = enabledAgents,
        )
        if (restored.droppedUnsupported) reset = true
        val safeNav = restored.entries.map { entry ->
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
        val safePanels = LinkedHashMap<String, WorkspacePanelState>()
        for ((key, value) in workspacePanels) {
            if (safePanels.size >= MAX_WORKSPACE_PANELS) {
                reset = true
                break
            }
            if (!RouteCodec.isSafeIdentifier(key, 512)) {
                reset = true
                continue
            }
            val clamped = value.clamped()
            if (clamped != value) reset = true
            safePanels[key] = clamped
        }
        val safeWorkspace = selectedWorkspacePath?.takeIf { RouteCodec.isSafeIdentifier(it, 1024) }
        if (selectedWorkspacePath != null && safeWorkspace == null) reset = true
        return SanitizedPlacement(
            placement = copy(
                workspacePanels = safePanels,
                navigation = safeNav,
                selectedWorkspacePath = safeWorkspace,
            ),
            layoutReset = reset,
        )
    }

    fun panelFor(workspaceKey: String): WorkspacePanelState =
        (workspacePanels[workspaceKey] ?: WorkspacePanelState()).clamped()

    fun withPanel(workspaceKey: String, panel: WorkspacePanelState): Placement {
        if (!RouteCodec.isSafeIdentifier(workspaceKey, 512)) return this
        val next = LinkedHashMap(workspacePanels)
        next.remove(workspaceKey)
        next[workspaceKey] = panel.clamped()
        while (next.size > MAX_WORKSPACE_PANELS) {
            val oldest = next.keys.firstOrNull() ?: break
            next.remove(oldest)
        }
        return copy(workspacePanels = next)
    }

    companion object {
        const val MAX_WORKSPACE_PANELS = 32
        const val DEFAULT_WORKSPACE_KEY = "default"

        fun desktop() = GraphicsEnvironment.getLocalGraphicsEnvironment().run {
            (listOf(defaultScreenDevice) + screenDevices).distinct().map {
                val config = it.defaultConfiguration
                val bounds = config.bounds
                val insets = Toolkit.getDefaultToolkit().getScreenInsets(config)
                Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                    bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom)
            }
        }

        fun initial() = Placement(Int.MIN_VALUE, Int.MIN_VALUE, 1060, 720)
    }
}
