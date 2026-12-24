package ai.antigem.data.agent

import ai.antigem.data.agent.claude.ClaudeChatBackend
import ai.antigem.data.agent.claude.ClaudeControlRequest
import ai.antigem.data.agent.claude.ClaudeControlRequestBody
import ai.antigem.data.agent.claude.ClaudeJson
import ai.antigem.data.agent.codex.CodexChatBackend
import ai.antigem.data.agent.dsh.DshChatBackend
import ai.antigem.data.agent.dsh.DshTranscript
import ai.antigem.data.agent.dsh.DshTranscript.ModelSelection
import ai.antigem.data.agent.dsh.DshTranscriptPage
import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for reasoning effort & thinking controls across Codex, Claude Code, DSH and OpenCode. */
class ReasoningEffortTest {

    // ---- Codex (issue #291)

    @Test
    fun codexCollaborationModePreservesChosenEffort() {
        val obj = CodexChatBackend.buildCollaborationMode("@custom/gpt-6.2-sol", "medium", planMode = false)
        assertEquals(JsonPrimitive("default"), obj["mode"])
        val settings = obj["settings"]!!.jsonObject
        assertEquals(JsonPrimitive("@custom/gpt-6.2-sol"), settings["model"])
        assertEquals(JsonPrimitive("medium"), settings["reasoning_effort"])
        assertEquals(JsonNull, settings["developer_instructions"])
    }

    @Test
    fun codexCollaborationModeUsesJsonNullWhenEffortBlankAndRespectsPlanMode() {
        val obj = CodexChatBackend.buildCollaborationMode("gpt-5.4", "", planMode = true)
        assertEquals(JsonPrimitive("plan"), obj["mode"])
        val settings = obj["settings"]!!.jsonObject
        assertEquals(JsonNull, settings["reasoning_effort"])
    }

    @Test
    fun codexTitleEffortPicksLowestSupportedForCustomModels() {
        assertEquals("low", CodexChatBackend.pickTitleEffort("gpt-5.6-luna", emptyList()))
        assertEquals("low", CodexChatBackend.pickTitleEffort("@p/gpt-6.2-sol", listOf("low", "medium", "high", "xhigh", "max")))
        assertEquals("none", CodexChatBackend.pickTitleEffort("@p/gpt-6", listOf("none", "minimal", "low", "high")))
        assertEquals("minimal", CodexChatBackend.pickTitleEffort("@p/gpt-6", listOf("minimal", "high")))
        assertEquals("high", CodexChatBackend.pickTitleEffort("@p/gpt-6", listOf("high", "xhigh")))
        assertNull(CodexChatBackend.pickTitleEffort("@p/no-think", emptyList()))
    }

    // ---- Claude Code

    @Test
    fun claudeThinkingControlSerializesExplicitNullToResetCustomProvider() {
        val offJson = ClaudeJson.encodeToString(ClaudeControlRequest("r1", ClaudeChatBackend.thinkingControlBody(enabled = false, budget = 0)))
        assertTrue(offJson, offJson.contains(""""max_thinking_tokens":0"""))
        assertFalse(offJson, offJson.contains("thinking_display"))

        val onBudgetJson = ClaudeJson.encodeToString(ClaudeControlRequest("r2", ClaudeChatBackend.thinkingControlBody(enabled = true, budget = 31999)))
        assertTrue(onBudgetJson, onBudgetJson.contains(""""max_thinking_tokens":31999"""))
        assertTrue(onBudgetJson, onBudgetJson.contains(""""thinking_display":"summarized""""))

        // budget == 0 (custom provider default): MUST emit explicit null so Claude CLI clears a prior 0 override
        val onDefaultJson = ClaudeJson.encodeToString(ClaudeControlRequest("r3", ClaudeChatBackend.thinkingControlBody(enabled = true, budget = 0)))
        assertTrue(onDefaultJson, onDefaultJson.contains(""""max_thinking_tokens":null"""))
        assertFalse(onDefaultJson, onDefaultJson.contains("thinking_display"))

        // unrelated control requests still omit max_thinking_tokens (explicitNulls = false)
        val setModelJson = ClaudeJson.encodeToString(ClaudeControlRequest("r4", ClaudeControlRequestBody(subtype = "set_model", model = "sonnet")))
        assertFalse(setModelJson, setModelJson.contains("max_thinking_tokens"))
    }

    // ---- DeepSeek Harness (DSH)

    @Test
    fun dshAppliesWhenResettingEffortBackToDefault() {
        val default = ModelSelection("p/m")
        val high = default.copy(effort = "high")
        assertTrue(DshChatBackend.shouldApplyChatModel(high, default))
        assertFalse(DshChatBackend.shouldApplyChatModel(default, default))
        assertFalse(DshChatBackend.shouldApplyChatModel(high, high))
        assertTrue(DshChatBackend.shouldApplyChatModel(default.copy(effort = "low"), high))
        assertTrue(DshChatBackend.shouldApplyChatModel(null, default))
    }

    @Test
    fun dshRestoresPersistedModelAndEffortWithoutModelEventsInTail() {
        val transcript = DshTranscript("session-a")
        val prompt = Json.parseToJsonElement("""{"seq":41,"type":"user/message","data":{}}""").jsonObject
        transcript.loadHistory(DshTranscriptPage(events = listOf(prompt), has_more = true), active = true)

        val persisted = ModelSelection("provider/model", "high")
        assertNull(transcript.modelSelection(null))
        assertEquals(persisted, transcript.modelSelection(persisted))

        val reset = Json.parseToJsonElement("""{"seq":42,"type":"model/selection","data":{"provider":"new","model":"model"}}""").jsonObject
        transcript.apply(reset)
        assertEquals(ModelSelection("new/model"), transcript.modelSelection(persisted))
    }

    // ---- OpenCode

    @Test
    fun openCodeNormalizesDefaultVariantToNull() {
        assertNull(OpenCodeChatBackend.normalizeVariant(null))
        assertNull(OpenCodeChatBackend.normalizeVariant(""))
        assertNull(OpenCodeChatBackend.normalizeVariant("default"))
        assertNull(OpenCodeChatBackend.normalizeVariant("Default"))
        assertEquals("low", OpenCodeChatBackend.normalizeVariant("low"))
        assertEquals("none", OpenCodeChatBackend.normalizeVariant("none"))
        assertEquals("xhigh", OpenCodeChatBackend.normalizeVariant("xhigh"))
    }

    @Test
    fun openCodeWatchdogDoesNotClobberRetryNotice() {
        val waiting = "Waiting for the model to answer… 25 s"
        val retry = "The provider is busy (retry 1/3): 429"
        // Watchdog owns its own notice and may update/clear it
        assertTrue(OpenCodeChatBackend.canShowWatchdogNotice(currentNotice = null, shownNotice = null))
        assertTrue(OpenCodeChatBackend.canShowWatchdogNotice(currentNotice = waiting, shownNotice = waiting))
        assertTrue(OpenCodeChatBackend.canClearWatchdogNotice(currentNotice = waiting, shownNotice = waiting))
        // Once a real retry notice replaces it, watchdog must neither clear nor overwrite it
        assertFalse(OpenCodeChatBackend.canClearWatchdogNotice(currentNotice = retry, shownNotice = waiting))
        assertFalse(OpenCodeChatBackend.canShowWatchdogNotice(currentNotice = retry, shownNotice = waiting))
        assertFalse(OpenCodeChatBackend.canShowWatchdogNotice(currentNotice = retry, shownNotice = null))
    }

    @Test
    fun openCodeRestoresTheReplyModelWithoutRestartingItsSilenceClock() {
        val live = OpenCodeChatBackend.ActiveTurn(10L, "running/model")
        live.stepModelId = "running/model"
        live.lastActivityAt = 15L
        live.restoreModel("older/step", "next/model")
        assertEquals("running/model", live.modelId)
        assertEquals(15L, live.lastActivityAt)

        val reopened = OpenCodeChatBackend.ActiveTurn(20L, null)
        reopened.restoreModel("running/model", "next/model")
        assertEquals("running/model", reopened.modelId)

        val awaitingFirstStep = OpenCodeChatBackend.ActiveTurn(30L, "running/model")
        awaitingFirstStep.restoreModel(null, "next/model")
        assertEquals("running/model", awaitingFirstStep.modelId)
    }
}
