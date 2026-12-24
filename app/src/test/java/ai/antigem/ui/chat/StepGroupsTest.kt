package ai.antigem.ui.chat

import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import ai.antigem.ui.components.MarkdownBlock
import ai.antigem.ui.components.ToolOutcome
import ai.antigem.ui.components.outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StepGroupsTest {
    private val screenshot = ChatAttachment(name = "screen.png", path = "/screen.png", isImage = true)
    private val execute = ToolCall(
        name = "execute", toolType = ToolType.MCP, command = "capture()", status = "SUCCESS",
        images = listOf(screenshot)
    )

    private fun rows(vararg blocks: MarkdownBlock) = blocks.mapIndexed { index, block ->
        ChatFeedItem.AssistantBlock("reply", index, block, isFirst = index == 0, isLast = index == blocks.lastIndex)
    }

    private val command = ToolCall(id = "cmd", command = "python script.py", status = "FAILED",
        exitCode = 1, output = "SyntaxError")

    private fun group(message: ChatMessage): ChatFeedItem.StepGroup {
        val messages = listOf(message)
        val feed = ChatFeedCache.buildFeedItems(messages, "")
        return StepGroups.apply(feed, true, 1, emptySet(), messages).first() as ChatFeedItem.StepGroup
    }

    @Test fun commandExitStaysMutedWhileStreamingOrFollowedByAReplyButNotAtAnUnresolvedEnd() {
        val message = ChatMessage(conversationId = "exits", role = MessageRole.ASSISTANT,
            content = "<!-- tool_call:cmd -->", toolCalls = listOf(command))
        val live = group(message.copy(isStreaming = true))
        assertEquals(1, summarizeSteps(live.steps).nonZero)
        assertEquals(1, summarizeSteps(group(message).steps).failed)
        val error = group(message.copy(content = message.content + "\n\n<!-- error -->API error<!-- /error -->"))
        assertEquals(1, summarizeSteps(error.steps).failed)

        val finished = group(message.copy(content = message.content + "\n\nHere is the corrected script."))
        val summary = summarizeSteps(finished.steps)
        assertEquals(0, summary.failed)
        assertEquals(1, summary.nonZero)
        assertEquals("Ran: python script.py", summary.latest)
        val card = finished.steps.single().block as MarkdownBlock.AgentTool
        assertEquals(command, card.toolCall)
        assertEquals(ToolOutcome.NON_ZERO, card.toolCall.outcome(card.hasContinuation))
    }

    @Test fun laterSuccessSoftensOnlyProcessExitsInAMixedGroup() {
        val message = ChatMessage(conversationId = "mixed", role = MessageRole.ASSISTANT,
            content = "<!-- tool_call:cmd -->\n<!-- tool_call:mcp -->\n<!-- tool_call:ok -->",
            toolCalls = listOf(command, execute.copy(id = "mcp", status = "FAILED", exitCode = 1),
                command.copy(id = "ok", status = "SUCCESS", exitCode = 0, output = "done")))
        val summary = summarizeSteps(group(message).steps)
        assertEquals(3, summary.tools)
        assertEquals(1, summary.nonZero)
        assertEquals(1, summary.failed)
    }

    @Test fun checkExitsAndExecutionFailuresStayDistinct() {
        val search = command.copy(name = "shell", interactionType = "codex", toolType = ToolType.GREP_SEARCH,
            command = "git grep missing", output = "")
        assertEquals(ToolOutcome.NON_ZERO, search.outcome(false))
        assertEquals(ToolOutcome.FAILED, search.copy(exitCode = 2).outcome(false))
        assertEquals(ToolOutcome.FAILED, command.copy(command = "grep x file && make").outcome(false))
        assertEquals(ToolOutcome.NON_ZERO, command.copy(status = "SUCCESS", exitCode = 128).outcome(true))
        assertEquals(ToolOutcome.FAILED, command.copy(exitCode = null).outcome(true))
        assertEquals(ToolOutcome.FAILED, command.copy(exitCode = -1).outcome(true))
        assertEquals(ToolOutcome.STOPPED, command.copy(status = "TERMINATED").outcome(true))
        assertEquals(ToolOutcome.OTHER, command.copy(status = "REJECTED").outcome(true))
        assertEquals(ToolOutcome.SUCCESS, command.copy(status = "SUCCESS", exitCode = 0).outcome(false))
    }

    @Test fun tableAndTrailingParagraphSurviveTheHandoffFromLiveStepsToWorked() {
        val tool = execute.copy(id = "check", images = emptyList())
        val work = ChatMessage(
            id = "table-reply", conversationId = "table-chat", role = MessageRole.ASSISTANT,
            content = "<!-- thought -->\nChecking\n<!-- /thought -->\n<!-- tool_call:check -->",
            toolCalls = listOf(tool), isStreaming = true
        )
        val reply = work.copy(content = work.content + "\n\nResult\n\n| Site | HTTP |\n| --- | --- |\n| A | 200 |\n\nDone")
        fun grouped(message: ChatMessage): List<ChatFeedItem> {
            val messages = listOf(message)
            return StepGroups.apply(ChatFeedCache.buildFeedItems(messages, ""), true, 2, emptySet(), messages)
        }
        val pill = grouped(work).single() as ChatFeedItem.StepGroup
        for (message in listOf(reply, reply.copy(isStreaming = false))) {
            val rows = grouped(message)
            assertEquals(pill.key, (rows.first() as ChatFeedItem.StepGroup).key)
            val blocks = rows.filterIsInstance<ChatFeedItem.AssistantBlock>().map { it.block }
            assertEquals(1, blocks.filterIsInstance<MarkdownBlock.Table>().size)
            assertEquals("Done", (blocks.last() as MarkdownBlock.Paragraph).text)
            assertEquals(!message.isStreaming, rows.last() is ChatFeedItem.AssistantFooter)
        }
    }

    @Test fun screenshotAndSurroundingThoughtsFoldTogetherAndReopenInOrder() {
        val steps = rows(
            MarkdownBlock.AgentThought("Check the screen"),
            MarkdownBlock.AgentTool(execute),
            MarkdownBlock.AgentThought("Review the result")
        )
        val folded = StepGroups.apply(steps, enabled = true, minSteps = 2, expandedKeys = emptySet(), messages = emptyList())
        val group = folded.single() as ChatFeedItem.StepGroup
        assertEquals(steps, group.steps)

        val opened = StepGroups.apply(steps, enabled = true, minSteps = 2, expandedKeys = setOf(group.key), messages = emptyList())
        assertEquals(steps, opened.drop(1))
    }

    @Test fun consecutiveImageToolsMeetTheFoldThresholdWithoutThoughts() {
        val read = ToolCall(name = "read_image", toolType = ToolType.VIEW_FILE, command = screenshot.path,
            status = "SUCCESS", images = listOf(screenshot))
        val steps = rows(MarkdownBlock.AgentTool(execute), MarkdownBlock.AgentTool(read))
        val folded = StepGroups.apply(steps, enabled = true, minSteps = 2, expandedKeys = emptySet(), messages = emptyList())
        assertEquals(steps, (folded.single() as ChatFeedItem.StepGroup).steps)
    }

    @Test fun standaloneImagesDecisionsAndNoticesStayOutsideGroups() {
        val tool = execute.copy(images = emptyList())
        for (call in listOf(
            tool.copy(toolType = ToolType.GENERATE_IMAGE),
            tool.copy(output = "data:image/png;base64,AA=="),
            tool.copy(output = "file:///result.png"),
            tool.copy(status = "PENDING_APPROVAL"),
            tool.copy(status = "AWAITING_CHOICE"),
            tool.copy(toolType = ToolType.ASK_CHOICE),
            tool.copy(toolType = ToolType.SYSTEM_NOTIFICATION),
            tool.copy(name = "system_notice")
        )) {
            assertFalse(call.toString(), StepGroups.isStep(rows(MarkdownBlock.AgentTool(call)).single()))
        }
    }
}
