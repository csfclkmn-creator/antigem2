package ai.antigem.ui.components

import ai.antigem.domain.model.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyControlsTest {
    @Test fun reasoningIsAlreadyIncludedAndReportedTotalsWin() {
        val usage = TokenUsage(promptTokens = 50, outputTokens = 20, reasoningTokens = 12,
            cachedTokens = 150, cacheCreationTokens = 4)
        assertEquals(224L, usage.replyTotal)
        assertEquals(75, usage.cacheReadPercent)
        assertEquals(210L, usage.copy(totalTokens = 210).replyTotal)
    }

    @Test fun cachedOnlyAndLargeRepliesHaveValidCounts() {
        assertEquals(0, TokenUsage().cacheReadPercent)
        assertEquals(100, TokenUsage(cachedTokens = 70).cacheReadPercent)
        val large = TokenUsage(promptTokens = 1_500_000_000, cachedTokens = 1_500_000_000)
        assertEquals(50, large.cacheReadPercent)
        assertEquals(3_000_000_000L, large.replyTotal)
    }

    @Test fun progressUsesTheCurrentSentenceAndClampsSpeechEngineRanges() {
        assertEquals(0f, readingProgress(0, 0, 0, 0), 0f)
        assertEquals(.25f, readingProgress(1, 4, -1, 20), 0f)
        assertEquals(.375f, readingProgress(1, 4, 10, 20), 0f)
        assertEquals(.75f, readingProgress(3, 4, 14, 0), 0f)
        assertEquals(1f, readingProgress(3, 4, 40, 20), 0f)
    }
}
