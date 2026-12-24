package ai.antigem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterials

class ChatRenderingTest {
    @Test fun blurPercentRestoresLegacyPresetsAndBoundsNewValues() {
        assertEquals(45, readBlurPercent("LIGHT"))
        assertEquals(100, readBlurPercent("STANDARD"))
        assertEquals(160, readBlurPercent("STRONG"))
        assertEquals(100, readBlurPercent(null))
        assertEquals(100, readBlurPercent("unknown"))
        assertEquals(0, readBlurPercent("-1"))
        assertEquals(73, readBlurPercent("73"))
        assertEquals(160, readBlurPercent("181"))
    }

    @Test fun blurPercentScalesEachMaterialFromItsOwnRadius() {
        for (base in listOf(GlassMaterials.puredThinGlass(false), GlassMaterials.popupViewGlass(true))) {
            assertEquals(0f, base.adjustBlur(0).blurRadius.value, .001f)
            assertEquals(base.blurRadius.value * .73f, base.adjustBlur(73).blurRadius.value, .001f)
            assertEquals(base, base.adjustBlur(100))
            assertEquals(base.blurRadius.value * 1.6f, base.adjustBlur(160).blurRadius.value, .001f)
        }
    }

    @Test fun enablingOrdinaryBlurDoesNotOptIntoLiquidGlass() {
        assertNull(UiSurfaceConfig(effects = true, effectsAvailable = true).liquid)
    }

    @Test fun liquidAdjustmentsUsePercentagesAndDensityIndependentRimDepth() {
        for (dark in listOf(false, true)) {
            val base = GlassDefaults.style(dark)
            val surface = if (dark) Color.Black else Color.White
            val style = LiquidGlass(88, 19, 12).style(base, surface)
            assertEquals(.88f, style.blend.saturation, .0001f)
            assertEquals(.12f, style.background.unShade, .0001f)
            assertEquals(surface, style.inner.tint)
            assertEquals(19f, style.edge.thickness / GlassDefaults.SourceDensity, .0001f)
            val flat = LiquidGlass(refractionDp = 0).style(base, surface)
            assertEquals(1f, flat.refract.ior, 0f)
            assertEquals(0f, flat.edge.thickness, 0f)
        }
    }

    @Test fun shaderProbeRequiresAndroid13AndAnAcceleratedNonPreviewWindow() {
        val flags = listOf(false, true)
        for (sdk in listOf(24, 31, 32, 33, 36)) {
            for (accelerated in flags) for (preview in flags) for (supported in flags) {
                val case = "API $sdk accelerated=$accelerated preview=$preview supported=$supported"
                var probes = 0
                val available = chatEffectsAvailable(sdk, accelerated, preview) {
                    probes++
                    supported
                }
                val eligible = sdk >= 33 && accelerated && !preview
                assertEquals(case, if (eligible) 1 else 0, probes)
                assertEquals(case, eligible && supported, available)
            }
        }
    }

    @Test fun messagesUseSystemAndChatScaleRegardlessOfTheAppliedAppSize() {
        for (system in listOf(.9f, 1f, 1.5f)) {
            for (app in listOf(FontScaleDefaults.APP_MIN, 1f, FontScaleDefaults.APP_MAX)) {
                for (chat in listOf(.8f, 1f, FontScaleDefaults.CHAT_MAX)) {
                    assertEquals(system * chat, FontScaleDefaults.forMessages(system * app, app, chat), .0001f)
                }
            }
        }
    }
}
