package com.eyesim.visionshift.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Slim horizontal white progress bar with a luminous leading white dot for the launch splash screen.
 */
class SplashProgressBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x4DFFFFFF
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.5f * density
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3.5f * density
    }

    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x26FFFFFF
        style = Paint.Style.FILL
    }

    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55FFFFFF
        style = Paint.Style.FILL
    }

    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val outerGlowRadiusPx = 12.5f * density
    private val innerGlowRadiusPx = 9f * density
    private val knobRadiusPx = 6f * density

    var progress: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cy = height / 2f
        val startX = paddingLeft + outerGlowRadiusPx
        val endX = (width - paddingRight - outerGlowRadiusPx).coerceAtLeast(startX)
        if (endX <= startX) return

        canvas.drawLine(startX, cy, endX, cy, trackPaint)

        val headX = startX + (endX - startX) * progress
        if (headX > startX) {
            canvas.drawLine(startX, cy, headX, cy, activePaint)
        }
        canvas.drawCircle(headX, cy, outerGlowRadiusPx, outerGlowPaint)
        canvas.drawCircle(headX, cy, innerGlowRadiusPx, innerGlowPaint)
        canvas.drawCircle(headX, cy, knobRadiusPx, knobPaint)
    }
}
