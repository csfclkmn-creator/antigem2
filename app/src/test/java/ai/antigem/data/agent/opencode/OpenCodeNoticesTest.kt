package ai.antigem.data.agent.opencode

import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenCode: background / subagent results, switches and retries are System cards; subagent calls link to their chat. */
class OpenCodeNoticesTest {

    private fun load(vararg items: String) = OpenCodeTranscript("ses_test").apply {
        loadHistory(items.map { Json.parseToJsonElement(it).jsonObject }, active = false)
    }.toChatMessages("ses_test")

    @Test
    fun noticesLinksAndRetries() {
        val msgs = load(
            """{"id":"msg_u1","type":"user","time":{"created":2000},"text":"go"}""",
            """{"id":"msg_a1","type":"assistant","time":{"created":2001,"completed":2700},"tokens":{"input":10,"output":4,"reasoning":7,"cache":{"read":0,"write":0}},"content":[{"type":"tool","id":"sa1","name":"subagent","state":{"status":"completed","input":{"description":"Explore"},"content":[],"metadata":{"sessionID":"ses_child","status":"running"}}}]}""",
            """{"id":"msg_syn1","type":"synthetic","time":{"created":3000},"description":"npm run dev","metadata":{"source":"shell","shellID":"sh_1","state":"completed","signal":"SIGTERM"},"text":"<background-result kind=\"shell\" id=\"sh_1\" state=\"completed\">\nready\n</background-result>"}""",
            """{"id":"msg_syn2","type":"synthetic","time":{"created":3100},"metadata":{"source":"subagent","childID":"ses_child","agent":"Explore","state":"completed"},"text":"<background-result kind=\"subagent\">\nreport\n</background-result>"}""",
            """{"id":"msg_sys","type":"system","time":{"created":3200},"metadata":{"notice":"instructions"},"text":"date","description":"Instructions updated"}""",
            """{"id":"msg_as","type":"agent-switched","time":{"created":3300},"agent":"plan","previous":"build"}""",
            """{"id":"msg_u2","type":"user","time":{"created":4000},"text":"again"}""",
            """{"id":"msg_a2","type":"assistant","time":{"created":4001,"completed":4500},"retry":{"attempt":2,"error":{"message":"Connection lost"}},"content":[{"type":"text","text":"ok"}]}"""
        )
        val calls = msgs.flatMap { it.toolCalls }
        assertEquals("ses_child", calls.single { it.name == "subagent" }.linkedConversationId)
        val notices = calls.filter { it.toolType == ToolType.SYSTEM_NOTIFICATION }
        val shell = notices.single { it.output.contains("ready") }
        assertEquals("TERMINATED", shell.status)
        assertFalse(shell.output.contains("background-result"))
        assertEquals("ses_child", notices.single { it.output.contains("report") }.linkedConversationId)
        // instruction updates stay hidden; the agent switch and the retry show
        assertFalse(notices.any { it.output == "date" })
        assertTrue(notices.any { it.command.contains("build → plan") })
        assertTrue(notices.any { it.output.contains("Connection lost") })
        // thinking tokens are counted apart in the reply's usage
        assertEquals(7, msgs.first { it.role == MessageRole.ASSISTANT }.tokenUsage!!.reasoningTokens)
        // the notices that came after the reply (until 3300) don't stretch its time: 2001 → 2700
        assertEquals(699L, msgs.first { it.role == MessageRole.ASSISTANT }.tokenUsage!!.durationMs)
    }

    @Test
    fun liveSyntheticAndSwitchEvents() {
        val t = OpenCodeTranscript("ses_test")
        t.apply("session.synthetic", Json.parseToJsonElement("""{"sessionID":"ses_test","text":"<background-result kind=\"image\">\nfailed\n</background-result>","metadata":{"source":"generate_image","state":"error"}}""").jsonObject)
        t.apply("session.model.selected", Json.parseToJsonElement("""{"model":{"id":"b","providerID":"p"},"previous":{"id":"a","providerID":"p"}}""").jsonObject)
        val calls = t.toChatMessages("ses_test").flatMap { it.toolCalls }
        assertEquals("FAILED", calls.single { it.output.contains("failed") }.status)
        assertTrue(calls.any { it.command.contains("p/a → p/b") })
    }

    @Test
    fun compactionStatesAndReloadSync() {
        val t = OpenCodeTranscript("ses_test")
        val user = Json.parseToJsonElement("""{"id":"msg_u1","type":"user","time":{"created":1000},"text":"hi"}""").jsonObject
        val running = Json.parseToJsonElement("""{"id":"msg_c1","type":"compaction","status":"running","reason":"auto","summary":"","time":{"created":2000}}""").jsonObject
        val failed = Json.parseToJsonElement("""{"id":"msg_c2","type":"compaction","status":"failed","reason":"auto","error":{"type":"compaction.failed","message":"Provider timed out"},"time":{"created":3000}}""").jsonObject
        val cancelled = Json.parseToJsonElement("""{"id":"msg_c3","type":"compaction","status":"failed","reason":"manual","error":{"type":"aborted","message":"Compaction cancelled"},"time":{"created":4000}}""").jsonObject
        val completed = Json.parseToJsonElement("""{"id":"msg_c4","type":"compaction","status":"completed","reason":"manual","summary":"## Objective\nDone","time":{"created":5000}}""").jsonObject
        val nativeCompleted = Json.parseToJsonElement("""{"id":"msg_c5","type":"compaction","status":"completed","reason":"auto","summary":"","time":{"created":6000}}""").jsonObject

        // Running compaction sets `compacting` only while active and never emits a fake summary card.
        t.loadHistory(listOf(user, running), active = true)
        assertTrue(t.compacting)
        assertTrue(t.toChatMessages("ses_test").none { it.role == MessageRole.SUMMARY })

        // Reloading an idle session clears stale `compacting` even if a running item remained.
        t.loadHistory(listOf(user, running), active = false)
        assertFalse(t.compacting)
        assertTrue(t.toChatMessages("ses_test").none { it.role == MessageRole.SUMMARY })

        // Failed and cancelled compactions become FAILED / TERMINATED notices, never SUMMARY cards.
        t.loadHistory(listOf(user, failed, cancelled), active = false)
        val failedMsgs = t.toChatMessages("ses_test")
        assertTrue(failedMsgs.none { it.role == MessageRole.SUMMARY })
        val notices = failedMsgs.flatMap { it.toolCalls }.filter { it.toolType == ToolType.SYSTEM_NOTIFICATION }
        assertEquals("FAILED", notices.single { it.output.contains("Provider timed out") }.status)
        assertEquals("TERMINATED", notices.single { it.output.contains("Compaction cancelled") }.status)

        // Completed compactions (including native ones with empty summary) become SUMMARY cards.
        t.loadHistory(listOf(user, completed, nativeCompleted), active = false)
        val summaries = t.toChatMessages("ses_test").filter { it.role == MessageRole.SUMMARY }
        assertEquals(2, summaries.size)
        assertEquals("## Objective\nDone", summaries[0].contextSummary)
        assertTrue(summaries[1].contextSummary!!.isNotBlank())

        // Live compaction is cleared on step.started, on idle reload, and on compaction.failed (which adds a notice).
        t.apply("session.compaction.started", Json.parseToJsonElement("""{"sessionID":"ses_test","reason":"auto"}""").jsonObject)
        assertTrue(t.compacting)
        t.apply("session.step.started", Json.parseToJsonElement("""{"sessionID":"ses_test","assistantMessageID":"msg_a1"}""").jsonObject)
        assertFalse(t.compacting)

        t.apply("session.compaction.started", Json.parseToJsonElement("""{"sessionID":"ses_test","reason":"manual","inputID":"msg_c6"}""").jsonObject)
        assertTrue(t.compacting)
        t.apply("session.compaction.failed", Json.parseToJsonElement("""{"sessionID":"ses_test","reason":"manual","inputID":"msg_c6","error":{"type":"compaction.unavailable","message":"Nothing to compact yet"}}""").jsonObject)
        assertFalse(t.compacting)
        val liveFail = t.toChatMessages("ses_test").flatMap { it.toolCalls }.single { it.output.contains("Nothing to compact yet") }
        assertEquals("FAILED", liveFail.status)
    }
}
