package ai.antigem.ui.models

import ai.antigem.domain.model.AiModel
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerTest {
    private fun model(level: String, default: Boolean = false) = AiModel(
        id = "test-$level", displayName = "Neon ($level)", baseName = "Neon",
        tier = if (level == "xhigh") "Extra High" else level, levelKey = level, isDefault = default
    )

    @Test fun keepsCurrentModelAndCarriesCompatibleLevels() {
        val family = groupModelsByBaseName(listOf(model("high"), model("xhigh"), model("low", true))).single()
        assertEquals("test-high", family.pickVariant("test-high", "low").model.id)
        assertEquals("test-xhigh", family.pickVariant("other", "xhigh").model.id)
        assertEquals("test-xhigh", family.pickVariant("other", "Extra High").model.id)
        assertEquals("test-high", family.pickVariant("other", "High").model.id)
    }

    @Test fun fallsBackToServerDefaultThenMediumThenFirstLevel() {
        val models = listOf(model("high"), model("medium"), model("low"))
        fun fallback(rows: List<AiModel>) = groupModelsByBaseName(rows).single().pickVariant("other", "max").model.id
        assertEquals("test-high", fallback(listOf(model("high", true), model("medium"))))
        assertEquals("test-medium", fallback(models))
        assertEquals("test-low", fallback(listOf(model("high"), model("low"))))
    }

    @Test fun groupsOnceAndOrdersTheThinkingSelector() {
        val family = groupModelsByBaseName(listOf(model("high"), model("low"), model("xhigh"), model("low"))).single()
        assertEquals(listOf("low", "high", "xhigh"), family.variants.map { it.model.levelKey })
    }

    @Test fun searchIncludesVariantMetadataAndRetainsItsSiblings() {
        val family = groupModelsByBaseName(listOf(model("high"), model("low").copy(description = "Quick edits"))).single()
        assertTrue(family.matchesSearch("NEON"))
        assertTrue(family.matchesSearch("test-LOW"))
        assertTrue(family.matchesSearch("quick"))
        assertFalse(family.matchesSearch("missing"))
        assertEquals(2, family.variants.size)
    }

    @Test fun compactListsLeaveRoomForUsageAndSearch() {
        assertEquals(288.dp, modelPickerHeightCap(1))
        assertEquals(416.dp, modelPickerHeightCap(3))
        assertEquals(608.dp, modelPickerHeightCap(6))
        assertEquals(620.dp, modelPickerHeightCap(7))
        assertEquals(620.dp, modelPickerHeightCap(8))
        assertEquals(620.dp, modelPickerHeightCap(9))
        assertEquals(620.dp, modelPickerHeightCap(12))
        assertEquals(620.dp, modelPickerHeightCap(0))
    }

    @Test fun selectedRowIncludesGroupHeadingsAndLeadingTools() {
        val groups = listOf(listOf("A", "B"), listOf("C"))
        assertEquals(6, selectedModelRow(groups, offset = 2) { it == "C" })
        assertEquals(2, selectedModelRow(groups, headers = false) { it == "C" })
        assertEquals(-1, selectedModelRow(groups) { it == "hidden" })
    }
}
