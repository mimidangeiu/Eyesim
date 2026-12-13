package com.eyesim.visionshift.data.repository

import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.gl.shaders.ShaderParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.round

class ModeRepositoryTest {

    @Test
    fun `all core modes have complete educational info and valid metrics`() {
        val modes = ModeRepository.getCoreModes()
        assertEquals(VisionMode.entries.size, modes.size)

        modes.forEach { mode ->
            val info = ModeRepository.getEducationalInfo(mode)
            assertEquals(mode, info.mode)
            assertTrue(info.scientificMechanism.isNotBlank())
            assertTrue(info.funFact.isNotBlank())
            assertTrue(info.comparisonWithHuman.isNotBlank())

            val metrics = info.metrics
            assertTrue(metrics.acuityScore in 0..100)
            assertTrue(metrics.colorScore in 0..100)
            assertTrue(metrics.fovScore in 0..100)
            assertTrue(metrics.nightScore in 0..100)
            assertTrue(metrics.acuityLabel.isNotBlank())
            assertTrue(metrics.colorLabel.isNotBlank())
            assertTrue(metrics.fovLabel.isNotBlank())
            assertTrue(metrics.nightLabel.isNotBlank())
        }
    }

    @Test
    fun `all mode presets fit slider range and step size`() {
        ModeRepository.getCoreModes().forEach { mode ->
            val presets = ModeRepository.getPresets(mode)
            if (mode.hasSlider) {
                assertTrue("Expected presets for slider mode $mode", presets.isNotEmpty())
                val uiMin = ShaderParams.uiSliderMin(mode)
                val uiMax = ShaderParams.uiSliderMax(mode)
                val step = ShaderParams.uiSliderStep(mode)

                presets.forEach { preset ->
                    assertTrue(preset.label.isNotBlank())
                    assertTrue(
                        "${mode.name} preset '${preset.label}' should not contain numbers",
                        preset.label.none { it.isDigit() }
                    )
                    assertTrue(
                        "${mode.name} preset '${preset.label}' out of stored range",
                        preset.value in mode.sliderMin..mode.sliderMax
                    )
                    val uiVal = ShaderParams.uiSliderValueFromStored(mode, preset.value)
                    assertTrue(
                        "${mode.name} preset '${preset.label}' UI value $uiVal out of [$uiMin, $uiMax]",
                        uiVal in uiMin..uiMax
                    )
                    val steps = (uiVal - uiMin) / step
                    assertTrue(
                        "${mode.name} preset '${preset.label}' does not align with step $step",
                        abs(steps - round(steps)) < 1e-4f
                    )
                }
            } else {
                assertTrue("Expected no presets for non-slider mode $mode", presets.isEmpty())
            }
        }
    }
}
