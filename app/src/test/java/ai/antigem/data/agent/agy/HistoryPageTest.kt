package ai.antigem.data.agent.agy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPageTest {
    @Test fun longUploadKeepsTheReadRetryableUntilTheCopyEnds() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L), (0..3).map { historyRetryDelay(it, false) })
        assertEquals(null, historyRetryDelay(4, false))
        assertEquals(15_000L, historyRetryDelay(20, true))
        assertEquals(null, historyRetryDelay(21, false))
    }

    @Test fun missingAndLegacyRestoreCountsStayBounded() {
        for (count in listOf(0, 1, 45, 120, 160)) {
            val page = historyPage(count, 120)
            assertEquals(0, page.start_index)
            assertTrue(page.end_index_exclusive in 120..160)
        }
    }

    @Test fun correctedCountAndOlderRequestsStayAtTheTail() {
        val count = 50_000
        for (wanted in listOf(120, 270, 420)) {
            val page = historyPage(count, wanted)
            assertEquals(count - wanted, page.start_index)
            assertTrue(page.end_index_exclusive in count..(count + 40))
        }
        assertEquals(Int.MAX_VALUE, historyPage(Int.MAX_VALUE, 120).end_index_exclusive)
    }
}
