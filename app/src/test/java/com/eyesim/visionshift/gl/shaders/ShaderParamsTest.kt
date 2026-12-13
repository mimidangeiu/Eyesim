package com.eyesim.visionshift.gl.shaders

import com.eyesim.visionshift.data.model.VisionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderParamsTest {

    @Test
    fun `myopiaBlurStrength increases monotonically with diop magnitude`() {
        val mild = ShaderParams.myopiaBlurStrength(-0.5f)
        val medium = ShaderParams.myopiaBlurStrength(-3.0f)
        val severe = ShaderParams.myopiaBlurStrength(-8.0f)

        assertEquals(0.06f, mild, 0.001f)
        assertTrue(medium > mild)
        assertEquals(1.0f, severe, 0.001f)
    }

    @Test
    fun `hyperopiaBlurStrength increases monotonically from +0_5 to +6_0 diop`() {
        val mild = ShaderParams.hyperopiaBlurStrength(0.5f)
        val medium = ShaderParams.hyperopiaBlurStrength(3.0f)
        val severe = ShaderParams.hyperopiaBlurStrength(6.0f)

        assertEquals(0.08f, mild, 0.001f)
        assertTrue(medium > mild)
        assertEquals(1.0f, severe, 0.001f)
    }

    @Test
    fun `flyGridDensity clamps between min and max bounds`() {
        assertEquals(12f, ShaderParams.flyGridDensity(2f), 0.001f)
        assertEquals(24f, ShaderParams.flyGridDensity(24f), 0.001f)
        assertEquals(48f, ShaderParams.flyGridDensity(100f), 0.001f)
    }

    @Test
    fun `myopia UI slider round-trips stored negative diop values`() {
        val stored = -4.5f
        val uiVal = ShaderParams.uiSliderValueFromStored(VisionMode.MYOPIA, stored)
        assertEquals(4.5f, uiVal, 0.001f)
        assertEquals(stored, ShaderParams.storedValueFromUiSlider(VisionMode.MYOPIA, uiVal), 0.001f)
    }

    @Test
    fun `formatModeBadge shows value only for modes with slider`() {
        assertEquals("Dog Vision", ShaderParams.formatModeBadge(VisionMode.DOG, 0f))
        assertEquals("Myopia • -3.0 Diop", ShaderParams.formatModeBadge(VisionMode.MYOPIA, -3.0f))
        assertEquals("Fly Vision • 24 cells", ShaderParams.formatModeBadge(VisionMode.FLY, 24f))
        assertEquals("Astigmatism • 2.5 Diop", ShaderParams.formatModeBadge(VisionMode.ASTIGMATISM, 2.5f))
        assertEquals("Color Blind • Deutan", ShaderParams.formatModeBadge(VisionMode.HUMAN_COLORBLIND, 1f))
        assertEquals("Color Blind • Tritan", ShaderParams.formatModeBadge(VisionMode.HUMAN_COLORBLIND, 3f))
        assertEquals("Color Blind • Achromat", ShaderParams.formatModeBadge(VisionMode.HUMAN_COLORBLIND, 4f))
        assertEquals("Glaucoma • Level 3", ShaderParams.formatModeBadge(VisionMode.GLAUCOMA, 3f))
        assertEquals("AMD • Level 3", ShaderParams.formatModeBadge(VisionMode.AMD, 3f))
        assertEquals("Cat Vision • 2.0x", ShaderParams.formatModeBadge(VisionMode.CAT, 2.0f))
        assertEquals("Snake Vision • 2.0x", ShaderParams.formatModeBadge(VisionMode.SNAKE, 2.0f))
    }

    @Test
    fun `all slider modes satisfy Material Slider stepSize alignment invariants`() {
        VisionMode.entries.filter { it.hasSlider }.forEach { mode ->
            val min = ShaderParams.uiSliderMin(mode)
            val max = ShaderParams.uiSliderMax(mode)
            val step = ShaderParams.uiSliderStep(mode)
            val def = ShaderParams.uiSliderValueFromStored(mode, mode.sliderDefault)

            assertTrue("${mode.id} step must be > 0", step > 0f)
            assertTrue("${mode.id} max must be > min", max > min)

            val spanSteps = (max - min) / step
            val defSteps = (def - min) / step
            assertEquals("${mode.id} span not multiple of step", Math.round(spanSteps).toFloat(), spanSteps, 0.001f)
            assertEquals("${mode.id} default not multiple of step", Math.round(defSteps).toFloat(), defSteps, 0.001f)
        }
    }

    @Test
    fun `astigmatismStrength and humanColorBlindType map bounds cleanly`() {
        assertEquals(0.15f, ShaderParams.astigmatismStrength(1.0f), 0.001f)
        assertEquals(1.0f, ShaderParams.astigmatismStrength(5.0f), 0.001f)
        assertEquals(1, ShaderParams.humanColorBlindType(0.2f))
        assertEquals(2, ShaderParams.humanColorBlindType(2.1f))
        assertEquals(4, ShaderParams.humanColorBlindType(8.0f))
        assertEquals(0.0f, ShaderParams.glaucomaTunnelSeverity(1.0f), 0.001f)
        assertEquals(1.0f, ShaderParams.glaucomaTunnelSeverity(5.0f), 0.001f)
        assertEquals(0.0f, ShaderParams.amdScotomaSeverity(1.0f), 0.001f)
        assertEquals(1.0f, ShaderParams.amdScotomaSeverity(5.0f), 0.001f)
    }

    @Test
    fun `targetFovZoomRatio selects ultra-wide for animal modes and zoom for eagle`() {
        assertEquals(1.0f, ShaderParams.targetFovZoomRatio(VisionMode.NORMAL, 0f), 0.001f)
        assertEquals(0.68f, ShaderParams.targetFovZoomRatio(VisionMode.DOG, 0f), 0.001f)
        assertEquals(0.78f, ShaderParams.targetFovZoomRatio(VisionMode.CAT, 2.0f), 0.001f)
        assertEquals(0.58f, ShaderParams.targetFovZoomRatio(VisionMode.FLY, 24f), 0.001f)
        assertEquals(6.5f, ShaderParams.targetFovZoomRatio(VisionMode.EAGLE, 6.5f), 0.001f)
        assertEquals(1.0f, ShaderParams.targetFovZoomRatio(VisionMode.AMD, 3.0f), 0.001f)
    }

    @Test
    fun `formatSliderTooltip returns compact labels matching unit conventions`() {
        assertEquals("-1.5D", ShaderParams.formatSliderTooltip(VisionMode.MYOPIA, -1.5f))
        assertEquals("+2.5D", ShaderParams.formatSliderTooltip(VisionMode.HYPEROPIA, 2.5f))
        assertEquals("3.5D", ShaderParams.formatSliderTooltip(VisionMode.ASTIGMATISM, 3.5f))
        assertEquals("Deutan", ShaderParams.formatSliderTooltip(VisionMode.HUMAN_COLORBLIND, 1f))
        assertEquals("Lv 3", ShaderParams.formatSliderTooltip(VisionMode.AMD, 3f))
        assertEquals("24", ShaderParams.formatSliderTooltip(VisionMode.FLY, 24f))
        assertEquals("3.0x", ShaderParams.formatSliderTooltip(VisionMode.EAGLE, 3.0f))
    }
}
