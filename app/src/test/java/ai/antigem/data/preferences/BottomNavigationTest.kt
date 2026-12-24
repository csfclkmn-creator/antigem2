package ai.antigem.data.preferences

import ai.antigem.domain.model.AgentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomNavigationTest {
    @Test fun chatShortcutsRoundTripAlongsideAllPagesWithoutChangingOverview() {
        val first = NavigationChat("Chat,One", "Deploy, Friday", AgentKind.CODEX, "rocket")
        val second = NavigationChat("Chat%2COne", "Ideas", AgentKind.CLAUDE, image = "custom")
        val nav = BottomNavigation(style = NavigationStyle.BOTH, pins = BottomNavigation.pages)
            .withChat(first).withChat(second)
        val order = listOf(second.key, "chat", first.key) + (BottomNavigation.pages - "chat")
        val moved = nav.withVisiblePins(order, network = true)
        val restored = BottomNavigation.restore("BOTH", moved.pins.joinToString(","), null, null, null,
            savedChats = moved.savedChats())
        assertEquals(moved, restored)
        assertEquals(order, restored.pins)
        assertEquals(BottomNavigation.pages, restored.overview)
        assertEquals(second, restored.chats[second.key])
    }

    @Test fun editingAnIconKeepsItsSlotAndRemovingTheChatKeepsThePage() {
        val chat = NavigationChat("chat", "Planning", AgentKind.LOCAL, image = "custom")
        val saved = BottomNavigation().withChat(chat)
        val moved = saved.withVisiblePins(listOf(chat.key) + BottomNavigation.defaultPins, network = false)
        val edited = moved.withChat(chat.copy(icon = "idea", image = null))
        assertEquals(moved.pins, edited.pins)
        assertEquals("idea", edited.chats.getValue(chat.key).icon)
        assertEquals(BottomNavigation(), edited.withVisiblePins(edited.pins - chat.key, network = false))
        assertEquals(BottomNavigation(), edited.withoutChat(chat.id))
    }

    @Test fun shortcutsDoNotCountTowardTheMinimumWhenNetworkIsHidden() {
        val chat = NavigationChat("test", "Review", AgentKind.AGY)
        val nav = BottomNavigation(pins = listOf("notes", "network", "ide")).withChat(chat)
        assertEquals(nav, nav.withVisiblePins(nav.pins - "notes", network = true))
        assertEquals(listOf("notes", "ide", chat.key, "chat"), nav.visiblePins(false))
        val reordered = nav.withVisiblePins(nav.visiblePins(false).reversed(), network = false)
        assertEquals(listOf("chat", "network", chat.key, "ide", "notes"), reordered.visiblePins(true))
        assertEquals(listOf("chat", "ide", "notes"), reordered.withoutChat(chat.id).visiblePins(false))
    }

    @Test fun brokenOrMissingChatMetadataLeavesOrdinaryPagesUsable() {
        val pages = listOf("files", "notes", "chat")
        val pins = (pages + "conversation:unknown").joinToString(",")
        val nav = BottomNavigation.restore("BOTTOM", pins, null, null, null, savedChats = "{")
        assertTrue(nav.enabled)
        assertEquals(pages, nav.pins)
        assertTrue(nav.chats.isEmpty())
    }

    @Test fun existingUsersKeepPillsAndUnknownValuesHaveSafeDefaults() {
        assertEquals(BottomNavigation(), BottomNavigation.restore(null, null, null, null, null))
        val restored = BottomNavigation.restore("old", "chat,chat,unknown", "old", null, null)
        assertEquals(BottomNavigation(), restored)
        assertTrue(restored.showPills)
        assertFalse(restored.enabled)
    }

    @Test fun pinsAndOptionsRestoreIndependentlyFromThePill() {
        val restored = BottomNavigation.restore("BOTTOM", "ide,notes,notes,unknown,files,run,teams,chat",
            "LARGE", false, false)
        assertEquals(listOf("ide", "notes", "files", "run", "teams", "chat"), restored.pins)
        assertEquals(NavigationSize.LARGE, restored.size)
        assertFalse(restored.showPills)
        assertTrue(restored.enabled)
        assertFalse(restored.haptics || restored.hideWithKeyboard)
        val both = restored.copy(style = NavigationStyle.BOTH)
        assertTrue(both.showPills && both.enabled)
    }

    @Test fun aDisabledNetworkPageIsTemporarilyReplacedAndRetainsItsPosition() {
        val original = BottomNavigation(pins = listOf("notes", "network", "ide"))
        assertEquals(listOf("notes", "ide", "chat"), original.visiblePins(false))
        assertEquals(original.pins, original.visiblePins(true))
        val reordered = original.withVisiblePins(listOf("chat", "notes", "ide"), false)
        assertEquals(listOf("chat", "network", "notes", "ide"), reordered.visiblePins(true))
        assertEquals(listOf("chat", "notes", "ide"), reordered.visiblePins(false))
    }

    @Test fun allPagesCanBePinnedAndNetworkReturnsToItsSavedSlot() {
        val pins = BottomNavigation.pages.reversed()
        val saved = BottomNavigation.restore("BOTH", pins.joinToString(","), null, true, true)
        assertEquals(pins, saved.visiblePins(true))
        val offline = saved.visiblePins(false)
        assertEquals(pins - "network", offline)
        val reordered = saved.withVisiblePins(offline.reversed(), network = false)
        assertEquals(listOf("network") + offline.reversed(), reordered.visiblePins(true))
    }

    @Test fun overviewAlwaysHasAllDestinationsAndItsOwnOrder() {
        val config = BottomNavigation.restore("BOTH", null, null, null, null, "run,network,run,unknown,files")
        assertEquals(listOf("run", "network", "files"), config.overview.take(3))
        val moved = config.withOverviewOrder((config.overview - "network").reversed())
        assertEquals(BottomNavigation.pages.toSet(), moved.overview.toSet())
        assertEquals(BottomNavigation.pages.size, moved.overview.size)
        assertEquals("network", moved.overview[1])
        assertEquals(config.pins, moved.pins)
    }
}
