package com.eyesim.visionshift.gl

import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.gl.shaders.ShaderParams
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class ColorInspectResult(
    val humanRgb: Int,
    val simulatedRgb: Int,
    val humanName: String,
    val simulatedName: String,
    val humanHex: String,
    val simulatedHex: String,
    val normX: Float,
    val normY: Float
)

/**
 * Pure JVM-testable RGB-to-English color name classifier for the Live Color Inspector.
 */
object ColorInspectorCore {

    fun toHex(r: Int, g: Int, b: Int): String {
        return String.format(Locale.US, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    fun packRgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    fun classifyColorName(r: Int, g: Int, b: Int): String {
        val rf = r.coerceIn(0, 255) / 255f
        val gf = g.coerceIn(0, 255) / 255f
        val bf = b.coerceIn(0, 255) / 255f

        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val delta = maxC - minC
        val saturation = if (maxC <= 0.001f) 0f else delta / maxC

        if (maxC < 0.14f) return "Black"
        if (saturation < 0.14f) {
            return when {
                maxC > 0.86f -> "White"
                maxC > 0.55f -> "Light Gray"
                else -> "Dark Gray"
            }
        }

        val hue = when {
            delta < 0.0001f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        return when {
            hue < 14f || hue >= 342f -> if (maxC < 0.55f) "Dark Red" else "Red"
            hue < 38f -> if (maxC < 0.55f) "Brown" else "Orange"
            hue < 68f -> if (maxC < 0.55f) "Olive" else "Yellow"
            hue < 162f -> if (maxC < 0.50f) "Forest Green" else "Green"
            hue < 195f -> "Cyan"
            hue < 252f -> if (maxC < 0.55f) "Navy Blue" else "Blue"
            hue < 292f -> "Purple"
            else -> "Pink"
        }
    }

    fun explainColorShift(
        mode: VisionMode,
        sliderValue: Float,
        humanName: String,
        simulatedName: String
    ): String {
        if (mode == VisionMode.NORMAL || humanName.equals(simulatedName, ignoreCase = true)) {
            return "$humanName stays nearly unchanged as $simulatedName in ${mode.displayName}."
        }
        return when (mode) {
            VisionMode.DOG ->
                "Dogs have dichromatic (2-cone) vision, merging $humanName into yellow–blue tones like $simulatedName."
            VisionMode.HUMAN_COLORBLIND -> when (ShaderParams.humanColorBlindType(sliderValue)) {
                1 -> "Deuteranopia (M-cone loss) shifts $humanName along a yellow–brown axis toward $simulatedName."
                2 -> "Protanopia (L-cone loss) dims reds and maps $humanName toward $simulatedName."
                3 -> "Tritanopia (S-cone loss) compresses blue–yellow cues, turning $humanName into $simulatedName."
                else -> "Achromatopsia relies on rod brightness only, rendering $humanName as $simulatedName."
            }
            VisionMode.CAT ->
                "Feline vision mutes reds and boosts low-light sensitivity, shifting $humanName toward $simulatedName."
            VisionMode.SNAKE ->
                "Pit-organ infrared mapping translates relative brightness/heat into thermal $simulatedName."
            else ->
                "${mode.displayName} spatial filtering blends local lighting, shifting $humanName toward $simulatedName."
        }
    }
}
