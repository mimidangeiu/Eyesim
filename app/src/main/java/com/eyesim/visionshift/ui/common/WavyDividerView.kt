package com.eyesim.visionshift.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * Subtle organic wavy hairline divider inspired by hand-drawn storybook UI cards.
 */
class WavyDividerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55000000
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val wavePath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val midY = h * 0.5f
        val amplitude = (h * 0.28f).coerceAtMost(4f * density)
        val wavelength = 36f * density
        val step = 4f * density

        wavePath.reset()
        wavePath.moveTo(0f, midY)
        var x = 0f
        while (x <= w) {
            val y = midY + (sin((x / wavelength) * 2.0 * PI) * amplitude).toFloat()
            wavePath.lineTo(x, y)
            x += step
        }
        wavePath.lineTo(w, midY)
        canvas.drawPath(wavePath, wavePaint)
    }
}
