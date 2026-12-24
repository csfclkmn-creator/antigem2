package ai.antigem.ui.drawer

import ai.antigem.theme.ModernUi.SessionDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionDetailsTest {
    @Test fun identityDoesNotAddMetadata() {
        for (icons in listOf(false, true)) for (names in listOf(false, true)) {
            val details = SessionDetails(icons = icons, names = names)
            assertNull(details.subtitle("Studio", "2m"))
            assertEquals("Studio", details.copy(projects = true).subtitle("Studio", "2m"))
            assertEquals("2m", details.copy(times = true).subtitle("Studio", "2m"))
            assertEquals("Studio · 2m", details.copy(projects = true, times = true).subtitle("Studio", "2m"))
        }
    }

    @Test fun missingValuesLeaveNoEmptyLineOrSeparator() {
        val details = SessionDetails(projects = true, times = true)
        assertNull(details.subtitle(null, ""))
        assertNull(details.subtitle(" ", " "))
        assertEquals("2m", details.subtitle(null, "2m"))
        assertEquals("Studio", details.subtitle("Studio", ""))
    }
}
