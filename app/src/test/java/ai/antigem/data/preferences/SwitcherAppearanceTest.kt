package ai.antigem.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class SwitcherAppearanceTest {
    @Test fun storedOverviewChoicesKeepTheirOriginalTapActions() {
        val cases = mapOf(
            "OFF" to Triple(true, false, false),
            "SWITCHER" to Triple(false, true, false),
            "OWN_PILL" to Triple(true, true, true)
        )
        for ((stored, expected) in cases) {
            val mode = PillMode.from(stored)
            assertEquals(stored, mode.stored)
            assertEquals(expected, Triple(mode.hasPanel, mode.hasOverview, mode.separateOverview))
        }
        assertEquals(PillMode.ICONS, PillMode.from("unknown"))
    }

    @Test fun unchangedInstallUsesTheCapsuleAndAnchoredDock() {
        assertEquals(SwitcherAppearance(), SwitcherAppearance.restored(null, null, null, null, null, null, null))
    }

    @Test fun oldSizeSeedsBothControlsUntilEachHasItsOwnValue() {
        val legacy = SwitcherAppearance.restored(null, null, null, 1.5f, null, null, .85f)
        assertEquals(SwitcherAppearance(edgeScale = 1.5f, pillScale = .85f, iconScale = .85f), legacy)
        assertEquals(legacy.copy(pillScale = .7f),
            SwitcherAppearance.restored(null, null, null, 1.5f, .7f, null, .85f))
        assertEquals(legacy.copy(iconScale = 1.2f),
            SwitcherAppearance.restored(null, null, null, 1.5f, null, 1.2f, .85f))
    }

    @Test fun everyHandleWorksWithEveryLayoutAtMinimumOpacity() {
        for (handle in EdgeHandleDesign.entries) for (layout in EdgeExpansion.entries) {
            val saved = SwitcherAppearance.restored(handle.name, layout.name, .1f, .7f, 1.4f, .6f, 1f)
            assertEquals(SwitcherAppearance(handle, layout, .1f, .7f, 1.4f, .6f), saved)
        }
    }

    @Test fun unknownOptionsAndDamagedSizesHaveSafeFallbacks() {
        assertEquals(SwitcherAppearance(edgeScale = 2f, idleOpacity = .1f, iconScale = 1.4f),
            SwitcherAppearance.restored("unknown", "unknown", 0f, 3f, Float.NaN, 4f, null))
        assertEquals(SwitcherAppearance(edgeScale = .7f, pillScale = .6f),
            SwitcherAppearance.restored(null, null, 2f, -.5f, .2f, Float.POSITIVE_INFINITY, null))
    }
}
