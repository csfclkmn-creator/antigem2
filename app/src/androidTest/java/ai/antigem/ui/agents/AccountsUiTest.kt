package ai.antigem.ui.agents

import ai.antigem.data.agent.codex.CodexAccount
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.components.label
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class AccountsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun opensCurrentProviderAndKeepsSignOutBehindConfirmation() {
        var signedOut = false
        fun ready(agent: AgentKind) = AgentStatusEntry(agent, L.common.ready, Color.Green, isReady = true)
        compose.setContent {
            MaterialTheme {
                var open by remember { mutableStateOf(false) }
                AccountsButton { open = true }
                if (open) AccountsDialog(
                    currentAgent = AgentKind.CODEX,
                    agy = null,
                    agyAuth = AgyHubClient.AgyAuthInfo(),
                    claude = null,
                    claudeStatus = null,
                    onAgySignOut = {},
                    onAgyCancelSignIn = {},
                    onClaudeSignOut = {},
                    onClaudeSettings = {},
                    openCode = ready(AgentKind.OPENCODE),
                    openCodeFacts = listOf("OpenCode details"),
                    codex = ready(AgentKind.CODEX),
                    codexAccount = CodexAccount("chatgpt", "test@example.org", null),
                    codexFacts = listOf("Codex details"),
                    onCodexSignOut = { signedOut = true },
                    onDismiss = { open = false }
                )
            }
        }
        compose.onNodeWithContentDescription(L.agents.accountsUi.accounts).performTouchInput { click() }
        compose.onNodeWithText("Codex details").assertIsDisplayed()
        compose.onNodeWithText("OpenCode details").assertDoesNotExist()
        compose.onNodeWithText(L.common.signOut).performScrollTo().performTouchInput { click() }
        compose.onNodeWithText(L.common.cancel).assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText(AgentKind.OPENCODE.label()).performScrollTo().performTouchInput { click() }
        compose.onNodeWithText("OpenCode details").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Codex details").assertDoesNotExist()
        compose.runOnIdle { assertFalse(signedOut) }
    }
}
