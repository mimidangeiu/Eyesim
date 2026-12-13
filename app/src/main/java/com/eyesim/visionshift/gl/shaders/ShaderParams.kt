package com.eyesim.visionshift.gl.shaders

import com.eyesim.visionshift.data.model.VisionMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure JVM-testable helper functions for shader parameter mapping and UI formatting.
 */
object ShaderParams {

    fun myopiaBlurStrength(diop: Float): Float {
        val clamped = diop.coerceIn(VisionMode.MYOPIA.sliderMin, VisionMode.MYOPIA.sliderMax)
        val magnitude = abs(clamped)
        return (0.06f + ((magnitude - 0.5f) / 7.5f) * 0.94f).coerceIn(0f, 1f)
    }

    fun hyperopiaBlurStrength(diop: Float): Float {
        val clamped = diop.coerceIn(VisionMode.HYPEROPIA.sliderMin, VisionMode.HYPEROPIA.sliderMax)
        return (0.08f + ((clamped - 0.5f) / 5.5f) * 0.92f).coerceIn(0f, 1f)
    }

    fun astigmatismStrength(diop: Float): Float {
        val clamped = diop.coerceIn(VisionMode.ASTIGMATISM.sliderMin, VisionMode.ASTIGMATISM.sliderMax)
        return (0.15f + ((clamped - 1.0f) / 4.0f) * 0.85f).coerceIn(0f, 1f)
    }

    fun humanColorBlindType(sliderValue: Float): Int {
        return sliderValue.roundToInt().coerceIn(1, 4)
    }

    fun colorBlindSubLabel(type: Int): String = when (type) {
        1 -> "Deutan"
        2 -> "Protan"
        3 -> "Tritan"
        else -> "Achromat"
    }

    fun glaucomaTunnelSeverity(sliderValue: Float): Float {
        val clamped = sliderValue.coerceIn(VisionMode.GLAUCOMA.sliderMin, VisionMode.GLAUCOMA.sliderMax)
        return ((clamped - 1.0f) / 4.0f).coerceIn(0f, 1f)
    }

    fun amdScotomaSeverity(sliderValue: Float): Float {
        val clamped = sliderValue.coerceIn(VisionMode.AMD.sliderMin, VisionMode.AMD.sliderMax)
        return ((clamped - 1.0f) / 4.0f).coerceIn(0f, 1f)
    }

    fun targetFovZoomRatio(mode: VisionMode, sliderValue: Float): Float = when (mode) {
        VisionMode.EAGLE -> sliderValue.coerceIn(VisionMode.EAGLE.sliderMin, VisionMode.EAGLE.sliderMax)
        VisionMode.FLY -> 0.58f
        VisionMode.DOG -> 0.68f
        VisionMode.CAT -> 0.78f
        else -> 1.0f
    }

    fun catNightBoost(sliderValue: Float): Float {
        return sliderValue.coerceIn(VisionMode.CAT.sliderMin, VisionMode.CAT.sliderMax)
    }

    fun snakeThermalSensitivity(sliderValue: Float): Float {
        return sliderValue.coerceIn(VisionMode.SNAKE.sliderMin, VisionMode.SNAKE.sliderMax)
    }

    fun flyGridDensity(sliderValue: Float): Float {
        return sliderValue.coerceIn(VisionMode.FLY.sliderMin, VisionMode.FLY.sliderMax)
    }

    fun uiSliderValueFromStored(mode: VisionMode, storedValue: Float): Float {
        return when (mode) {
            VisionMode.MYOPIA -> abs(storedValue).coerceIn(0.5f, 8.0f)
            VisionMode.HUMAN_COLORBLIND -> humanColorBlindType(storedValue).toFloat()
            else -> storedValue.coerceIn(mode.sliderMin, mode.sliderMax)
        }
    }

    fun storedValueFromUiSlider(mode: VisionMode, uiValue: Float): Float {
        return when (mode) {
            VisionMode.MYOPIA -> (-uiValue).coerceIn(mode.sliderMin, mode.sliderMax)
            VisionMode.HUMAN_COLORBLIND -> humanColorBlindType(uiValue).toFloat()
            else -> uiValue.coerceIn(mode.sliderMin, mode.sliderMax)
        }
    }

    fun uiSliderMin(mode: VisionMode): Float = when (mode) {
        VisionMode.MYOPIA -> 0.5f
        else -> mode.sliderMin
    }

    fun uiSliderMax(mode: VisionMode): Float = when (mode) {
        VisionMode.MYOPIA -> 8.0f
        else -> mode.sliderMax
    }

    fun uiSliderStep(mode: VisionMode): Float = when (mode) {
        VisionMode.MYOPIA, VisionMode.HYPEROPIA, VisionMode.ASTIGMATISM -> 0.5f
        VisionMode.FLY -> 2.0f
        VisionMode.EAGLE, VisionMode.CAT, VisionMode.SNAKE -> 0.5f
        VisionMode.HUMAN_COLORBLIND, VisionMode.GLAUCOMA, VisionMode.AMD -> 1.0f
        else -> 0f
    }

    fun formatSliderLabel(mode: VisionMode, storedValue: Float): String {
        return when (mode) {
            VisionMode.MYOPIA -> String.format(Locale.US, "%.1f %s", storedValue, mode.sliderUnit)
            VisionMode.HYPEROPIA -> String.format(Locale.US, "+%.1f %s", storedValue, mode.sliderUnit)
            VisionMode.ASTIGMATISM -> String.format(Locale.US, "%.1f %s", storedValue, mode.sliderUnit)
            VisionMode.HUMAN_COLORBLIND -> colorBlindSubLabel(humanColorBlindType(storedValue))
            VisionMode.GLAUCOMA, VisionMode.AMD -> String.format(Locale.US, "%s %.0f", mode.sliderUnit, storedValue)
            VisionMode.CAT -> String.format(Locale.US, "%.1f%s", storedValue, mode.sliderUnit)
            VisionMode.SNAKE -> String.format(Locale.US, "%.1f%s", storedValue, mode.sliderUnit)
            VisionMode.FLY -> String.format(Locale.US, "%.0f %s", storedValue, mode.sliderUnit)
            VisionMode.EAGLE -> String.format(Locale.US, "%.1f%s", storedValue, mode.sliderUnit)
            else -> ""
        }
    }

    fun formatSliderTooltip(mode: VisionMode, storedValue: Float): String = when (mode) {
        VisionMode.MYOPIA -> String.format(Locale.US, "%.1fD", storedValue)
        VisionMode.HYPEROPIA -> String.format(Locale.US, "+%.1fD", storedValue)
        VisionMode.ASTIGMATISM -> String.format(Locale.US, "%.1fD", storedValue)
        VisionMode.HUMAN_COLORBLIND -> colorBlindSubLabel(humanColorBlindType(storedValue))
        VisionMode.GLAUCOMA, VisionMode.AMD -> String.format(Locale.US, "Lv %.0f", storedValue)
        VisionMode.CAT, VisionMode.SNAKE, VisionMode.EAGLE -> String.format(Locale.US, "%.1fx", storedValue)
        VisionMode.FLY -> String.format(Locale.US, "%.0f", storedValue)
        else -> ""
    }

    fun formatModeBadge(mode: VisionMode, storedValue: Float): String {
        return if (mode.hasSlider) {
            "${mode.displayName} • ${formatSliderLabel(mode, storedValue)}"
        } else {
            mode.displayName
        }
    }
}
