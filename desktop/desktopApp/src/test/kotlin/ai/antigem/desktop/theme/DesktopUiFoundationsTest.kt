package ai.antigem.desktop.theme

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.desktop.profile.DesktopThemeMode
import ai.antigem.domain.model.AgentKind
import ai.antigem.theme.Accent
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalIsDarkTheme
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.Palette
import ai.antigem.ui.agents.AgentStatusDot
import ai.antigem.ui.chat.ChatHeaderFrame
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatHeaderBand
import ai.antigem.ui.components.ChatHeaderButton
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.ChatSymbolButton
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.LocalChatScene
import ai.antigem.ui.components.WaveDivider
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More

class DesktopUiFoundationsTest {
    @Rule
    @JvmField
    val compose = createComposeRule()

    @Test
    fun lightDarkAndMonetPureBlackSwitchThemeTokensLiveWithFlatFallback() {
        var prefs by mutableStateOf(
            DesktopAppearancePrefs(themeMode = DesktopThemeMode.LIGHT, blurEffects = true)
        )
        var observedDark = false
        var observedSurface = Color.Unspecified
        var observedChatSurface = Color.Unspecified
        var observedLive = true
        var observedPageIsNull = false
        var observedSceneIsNull = false

        compose.setContent {
            DesktopTheme(prefs = prefs, effectsAvailableOverride = false) {
                observedDark = LocalIsDarkTheme.current
                observedSurface = MaterialTheme.colorScheme.surface
                observedChatSurface = LocalChatScheme.current.material.surface
                observedLive = LocalUiSurfaceConfig.current.live
                observedPageIsNull = LocalChatPage.current == null
                observedSceneIsNull = LocalChatScene.current == null

                Column(Modifier.fillMaxSize()) {
                    ChatHeaderBand { backdrop ->
                        ChatHeaderFrame(
                            start = { AgentLogo(AgentKind.CODEX, Modifier.size(20.dp)) },
                            end = {
                                ChatHeaderButton(onClick = {}, backdrop = backdrop) {
                                    Icon(ChatActionIcons.Copy, "Copy", Modifier.size(16.dp))
                                }
                            },
                            center = {
                                Column {
                                    Text("AntiGem Desktop", style = ChatType.title)
                                    AgentStatusDot(listOf(AppColors.success, AppColors.warning), pulsing = true)
                                }
                            },
                        )
                    }
                    WaveDivider("Today")
                }
            }
        }
        compose.waitForIdle()

        assertFalse(observedDark)
        assertEquals(Color(0xFFF7F7F7), observedSurface)
        assertFalse("Unsupported graphics device must fall back to flat material", observedLive)
        assertTrue(observedPageIsNull)
        assertTrue(observedSceneIsNull)
        compose.onNodeWithText("AntiGem Desktop").assertIsDisplayed()

        // Switch to Dark Classic
        compose.runOnIdle { prefs = prefs.copy(themeMode = DesktopThemeMode.DARK, monet = false) }
        compose.waitForIdle()
        assertTrue(observedDark)
        assertEquals(Color.Black, observedSurface)
        assertEquals(Color(0xFF141414), observedChatSurface)

        // Switch to Monet Dark + Pure Black
        compose.runOnIdle {
            prefs = prefs.copy(
                themeMode = DesktopThemeMode.DARK,
                monet = true,
                palette = Palette.VIBRANT.name.lowercase(),
                accent = Accent.TEAL.name.lowercase(),
                pureBlack = true,
            )
        }
        compose.waitForIdle()
        assertTrue(observedDark)
        assertEquals(Color.Black, observedSurface)
        assertEquals(Color.Black, observedChatSurface)
    }

    @Test
    fun appAndChatTypographyScalesAreIndependent() {
        var chromeFontScale = 0f
        var messageFontScale = 0f
        val prefs = DesktopAppearancePrefs(
            themeMode = DesktopThemeMode.LIGHT,
            appFontScale = 1.30f,
            chatFontScale = 0.85f,
        )

        compose.setContent {
            DesktopTheme(prefs = prefs, effectsAvailableOverride = false) {
                chromeFontScale = LocalDensity.current.fontScale
                ChatTextScaleScope {
                    messageFontScale = LocalDensity.current.fontScale
                }
            }
        }
        compose.waitForIdle()

        assertEquals(1.30f, chromeFontScale, 0.01f)
        assertEquals(0.85f, messageFontScale, 0.01f)
    }

    @Test
    fun rtlMirrorsHeaderFrameStartAndEndSlots() {
        var direction = LayoutDirection.Ltr
        var startX = 0f
        var endX = 0f

        compose.setContent {
            DesktopTheme(
                prefs = DesktopAppearancePrefs(themeMode = DesktopThemeMode.LIGHT),
                rtl = true,
                effectsAvailableOverride = false,
            ) {
                direction = LocalLayoutDirection.current
                ChatHeaderFrame(
                    start = {
                        Box(Modifier.size(40.dp).onGloballyPositioned { startX = it.positionInRoot().x })
                    },
                    end = {
                        Box(Modifier.size(40.dp).onGloballyPositioned { endX = it.positionInRoot().x })
                    },
                    center = { Text("العنوان") },
                )
            }
        }
        compose.waitForIdle()

        assertEquals(LayoutDirection.Rtl, direction)
        assertTrue("In RTL, start slot ($startX) must be placed to the right of end slot ($endX)", startX > endX)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun anchoredSharedDropdownMenuOpensExecutesActionAndDismissesOnEscape() {
        var menuOpen by mutableStateOf(false)
        var picked by mutableStateOf(false)
        var reducedMotionObserved = false
        var menuMotionObserved = true

        compose.setContent {
            DesktopTheme(
                prefs = DesktopAppearancePrefs(
                    themeMode = DesktopThemeMode.LIGHT,
                    menuMotion = true,
                    reducedMotion = true,
                ),
                effectsAvailableOverride = false,
            ) {
                reducedMotionObserved = LocalReducedMotion.current
                menuMotionObserved = LocalUiSurfaceConfig.current.menuMotion
                val anchor = rememberChatAnchor("test-menu")
                Box(Modifier.fillMaxSize().testTag("root")) {
                    ChatSymbolButton(
                        symbol = MiuixIcons.Symbol.More,
                        label = "More actions",
                        onClick = { menuOpen = true },
                        backdrop = null,
                        anchor = anchor,
                    )
                    ChatDropdownMenu(
                        anchor = anchor,
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        ChatMenuRow("First Action", active = picked) {
                            picked = true
                            menuOpen = false
                        }
                        ChatMenuDivider()
                        ChatMenuRow("Second Action") { menuOpen = false }
                    }
                }
            }
        }
        compose.waitForIdle()

        assertTrue(reducedMotionObserved)
        assertFalse("Reduced motion must suppress menu animations", menuMotionObserved)

        // Open menu via trigger click; background is hidden from semantics while menu is open.
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("First Action").assertIsDisplayed()

        // Dismiss via Escape key routed through the overlay host.
        compose.onRoot().performKeyInput { pressKey(Key.Escape) }
        compose.waitForIdle()
        assertFalse("Escape must dismiss the anchored menu", menuOpen)

        // Reopen and execute row action.
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("First Action").performClick()
        compose.waitForIdle()
        assertTrue(picked)
        assertFalse(menuOpen)
    }
}
