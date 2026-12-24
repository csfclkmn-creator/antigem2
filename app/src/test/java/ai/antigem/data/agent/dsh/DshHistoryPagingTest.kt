package ai.antigem.data.agent.dsh

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DshHistoryPagingTest {
    private fun page(seq: Long, more: Boolean) = DshTranscriptPage(
        session = "chat",
        first_seq = seq,
        has_more = more,
        events = listOf(buildJsonObject {
            put("seq", seq)
            put("type", "turn/end")
        })
    )

    private fun opened() = DshTranscript("chat").apply {
        loadHistory(page(80, more = true), active = false)
    }

    @Test
    fun emptyForegroundRefreshStillAllowsScrollingBack() {
        val chat = opened()
        chat.catchUp(DshTranscriptPage(session = "chat"), active = false)
        assertTrue(chat.hasOlder)
        assertEquals(80L, chat.firstSeq)
        assertTrue(chat.prepend(page(40, more = true)))
        assertEquals(40L, chat.firstSeq)
    }

    @Test
    fun reconnectMergesNewEventsWithoutMovingTheOldestPage() {
        val chat = opened()
        assertTrue(chat.prepend(page(40, more = true)))
        chat.catchUp(page(90, more = false), active = false)
        assertEquals(90L, chat.lastSeq)
        assertEquals(40L, chat.firstSeq)
        assertTrue(chat.prepend(page(0, more = false)))
        assertFalse(chat.hasOlder)
        chat.loadHistory(page(80, more = true), active = false)
        assertEquals(0L, chat.firstSeq)
        assertFalse(chat.hasOlder)
    }

    @Test
    fun staleOrRepeatedPagesLeaveTheSameBoundaryAvailableForRetry() {
        val chat = opened()
        assertFalse(chat.prepend(page(80, more = true)))
        assertFalse(chat.prepend(page(100, more = false)))
        assertFalse(chat.prepend(page(40, more = true).copy(session = "other")))
        assertFalse(chat.prepend(DshTranscriptPage(session = "chat", has_more = true)))
        assertEquals(80L, chat.firstSeq)
        assertTrue(chat.prepend(page(40, more = true)))
        assertTrue(chat.prepend(DshTranscriptPage(session = "chat")))
        assertFalse(chat.hasOlder)
    }
}
