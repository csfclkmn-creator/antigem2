package ai.antigem.data.preferences

/** The stored strings predate the single tap-action choice. OFF disables only overview. */
internal enum class PillMode(val stored: String) {
    ICONS("OFF"), OVERVIEW("SWITCHER"), BOTH("OWN_PILL");

    val hasPanel get() = this != OVERVIEW
    val hasOverview get() = this != ICONS
    val separateOverview get() = this == BOTH

    companion object {
        fun from(stored: String) = entries.firstOrNull { it.stored == stored } ?: ICONS
    }
}

enum class EdgeHandleDesign { CAPSULE, COMPACT_PILL, SLIM_NOTCH, HALF_MOON, DUAL_LINE, EDGE_BAR }
enum class EdgeExpansion { ANCHORED, INLINE, DETACHED, UNIFIED }

data class SwitcherAppearance(
    val design: EdgeHandleDesign = EdgeHandleDesign.CAPSULE,
    val expansion: EdgeExpansion = EdgeExpansion.ANCHORED,
    val idleOpacity: Float = 1f,
    val edgeScale: Float = 1f,
    val pillScale: Float = 1f,
    val iconScale: Float = 1f,
) {
    companion object {
        // Old installations used one scale for the floating pill and its open panel.
        // Read it only as a seed. Changing either new setting leaves the other alone.
        internal fun restored(
            design: String?, expansion: String?, opacity: Float?, edge: Float?,
            pill: Float?, icons: Float?, legacyScale: Float?
        ): SwitcherAppearance {
            fun Float?.bounded(min: Float, max: Float) =
                this?.takeIf { it.isFinite() }?.coerceIn(min, max) ?: 1f
            return SwitcherAppearance(
                design = EdgeHandleDesign.entries.find { it.name == design } ?: EdgeHandleDesign.CAPSULE,
                expansion = EdgeExpansion.entries.find { it.name == expansion } ?: EdgeExpansion.ANCHORED,
                idleOpacity = opacity.bounded(.1f, 1f),
                edgeScale = edge.bounded(.7f, 2f),
                pillScale = (pill ?: legacyScale).bounded(.6f, 1.4f),
                iconScale = (icons ?: legacyScale).bounded(.6f, 1.4f),
            )
        }
    }
}
