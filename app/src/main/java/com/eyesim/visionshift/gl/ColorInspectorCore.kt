package com.eyesim.visionshift.gl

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
}
