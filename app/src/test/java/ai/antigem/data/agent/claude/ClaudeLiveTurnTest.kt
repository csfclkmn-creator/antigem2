package ai.antigem.data.agent.claude

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeLiveTurnTest {
    private fun row(json: String) = ClaudeJson.parseToJsonElement(json).jsonObject
    private val prompt = row("""{"type":"user","uuid":"u","message":{"content":"new question"}}""")
    private val answer = row("""{"type":"assistant","uuid":"a","message":{"id":"m","content":[{"type":"text","text":"hello"}]}}""")
    private val result = row("""{"type":"result","subtype":"success","result":"hello"}""")
    private val process = BridgeSessionState(process_id = "p", live = true, busy = true)
    private val turn = ClaudeLiveTurn("running", prompt)
    private val transcript = ClaudeTranscript().apply { reset("session") }

    @Test
    fun beforeFirstTokenRestoresWorkingStateAndDeduplicatesEcho() {
        transcript.applyHistory(row("""{"type":"user","uuid":"old","message":{"content":"earlier"}}"""))
        transcript.applyHistory(row("""{"type":"assistant","uuid":"prev","message":{"id":"old","content":[{"type":"text","text":"done"}]}}"""))
        transcript.restoreTurn(process.copy(turn = turn))
        transcript.applyLive(prompt)
        assertEquals("claude_asst_u", transcript.activeTurnId)
        assertEquals(listOf("earlier", "done", "new question", ""), transcript.toChatMessages().map { it.content })
    }

    @Test
    fun liveDeltaContinuesTheSameBlockThenCanonicalTextReplacesIt() {
        transcript.applyHistory(prompt)
        transcript.restoreTurn(process.copy(turn = turn.copy(partial = ClaudePartialBlock("m", 2, "text", "hel"))))
        transcript.applyLive(row("""{"type":"stream_event","event":{"type":"content_block_delta","index":2,"delta":{"type":"text_delta","text":"lo"}}}"""))
        assertEquals("hello", transcript.toChatMessages().last().content)
        transcript.applyLive(answer)
        transcript.applyLive(result)
        assertFalse(transcript.isTurnActive)
        assertEquals(listOf("new question", "hello"), transcript.toChatMessages().map { it.content })
    }

    @Test
    fun finishedDuringReopenWithAndWithoutDiskOverlap() {
        for (onDisk in listOf(false, true)) {
            transcript.reset("session")
            if (onDisk) {
                transcript.applyHistory(prompt)
                transcript.applyHistory(answer)
            }
            transcript.restoreTurn(process.copy(live = false, busy = false,
                turn = turn.copy(state = "finished", recent = listOf(answer), result = result)))
            assertFalse(transcript.isTurnActive)
            assertEquals(listOf("new question", "hello"), transcript.toChatMessages().map { it.content })
        }
    }

    @Test
    fun waitingRestoresRequestAndToolResultRemainsAPreviewUntilOpened() {
        val tool = row("""{"type":"assistant","uuid":"a","message":{"id":"m","content":[{"type":"tool_use","name":"Bash","id":"t","input":{"command":"pwd"}}]}}""")
        val ask = row("""{"type":"control_request","request_id":"r","request":{"subtype":"can_use_tool","tool_use_id":"t","tool_name":"Bash","input":{"command":"pwd"}}}""")
        transcript.applyHistory(prompt)
        transcript.applyHistory(tool)
        transcript.restoreTurn(process.copy(turn = turn.copy(state = "waiting", recent = listOf(tool), waiting = listOf(ask))))
        assertTrue(transcript.isTurnActive)
        assertEquals("r", transcript.pendingList().single().requestId)
        transcript.applyLive(row("""{"type":"user","uuid":"o","antigem_full_size":20000,"message":{"content":[{"type":"tool_result","tool_use_id":"t","content":"preview"}]}}"""))
        assertFalse(transcript.hasPending())
        assertTrue(transcript.toChatMessages().last().toolCalls.single().detailPending)
        transcript.applyFullResult(row("""{"type":"user","uuid":"o","message":{"content":[{"type":"tool_result","tool_use_id":"t","content":"full result"}]}}"""))
        val call = transcript.toChatMessages().last().toolCalls.single()
        assertEquals("full result", call.output)
        assertFalse(call.detailPending)
        assertTrue(transcript.isTurnActive)
    }

    @Test
    fun requireFreshSnapshotForProcessChangeExitOrLostPrefix() {
        assertTrue(process.canResume("p", true, 0))
        val attached = process.copy(buffer_start_seq = 5, next_seq = 10)
        assertTrue(attached.canResume("p", true, 5))
        assertTrue(attached.canResume("p", true, 10))
        assertFalse(attached.canResume("p", true, 4))
        assertFalse(attached.canResume("p", true, 11))
        assertFalse(attached.canResume("other", true, 6))
        assertFalse(attached.copy(live = false).canResume("p", true, 6))
    }

    @Test
    fun queuedStartCanPrecedeThePreviousTranscriptFlush() {
        val previous = turn.copy(state = "finished", result = result)
        val next = row("""{"type":"user","uuid":"v","message":{"content":"next"}}""")
        transcript.restoreTurn(process.copy(turn = turn.copy(prompt = next, previous = previous)))
        assertEquals(listOf("new question", "hello", "next", ""), transcript.toChatMessages().map { it.content })
        assertEquals("claude_asst_v", transcript.activeTurnId)
    }

    @Test
    fun legacyHistoryStillFinishesBeforeReplay() {
        transcript.applyHistory(prompt)
        transcript.applyHistory(answer)
        transcript.restoreTurn(BridgeSessionState(live = true, busy = true))
        assertFalse(transcript.isTurnActive)
        assertEquals("hello", transcript.toChatMessages().last().content)
    }
}
