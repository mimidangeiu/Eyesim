package com.eyesim.visionshift.ui.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.eyesim.visionshift.R
import com.eyesim.visionshift.camera.NormalizedRect
import kotlin.math.abs
import kotlin.math.sin

/**
 * Transparent overlay drawing:
 * 1) 3x3 Rule-of-Thirds grid lines
 * 2) Eagle mode's pulsing red reticle
 * 3) Interactive draggable Split-View divider & comparison labels.
 */
class TargetOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onSplitFractionChanged: ((Float) -> Unit)? = null
    var onColorSampleTap: ((normX: Float, normY: Float) -> Unit)? = null

    private val density = resources.displayMetrics.density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 255, 255, 255)
        strokeWidth = 1.2f * density
        style = Paint.Style.STROKE
    }

    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 59, 48)
        strokeWidth = 2.6f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(28, 255, 59, 48)
        style = Paint.Style.FILL
    }

    private val splitShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 0, 0, 0)
        strokeWidth = 4f * density
        style = Paint.Style.STROKE
    }

    private val splitLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
    }

    private val splitHandleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val splitLabelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val splitLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textSize = 11.5f * density
        isFakeBoldText = true
    }

    private val pillRect = RectF()

    private var showGrid: Boolean = false
    private var showTarget: Boolean = false
    private var splitEnabled: Boolean = false
    private var splitFraction: Float = 0.5f
    private var splitRightLabel: String = ""
    private var isDraggingSplit: Boolean = false
    private var colorInspectEnabled: Boolean = false
    private var inspectPoint: Pair<Float, Float>? = null
    private var downX: Float = 0f
    private var downY: Float = 0f

    private val targetLock = Any()
    @Volatile
    private var smoothedTarget: NormalizedRect? = null
    private var lastUpdateMs: Long = 0L

    fun setGridEnabled(enabled: Boolean) {
        if (showGrid != enabled) {
            showGrid = enabled
            invalidate()
        }
    }

    fun setTargetTrackingEnabled(enabled: Boolean) {
        if (showTarget != enabled) {
            showTarget = enabled
            if (!enabled) {
                synchronized(targetLock) {
                    smoothedTarget = null
                }
            }
            invalidate()
        }
    }

    fun setSplitViewState(enabled: Boolean, fraction: Float, rightModeLabel: String) {
        val clamped = fraction.coerceIn(0.15f, 0.85f)
        if (splitEnabled != enabled || abs(splitFraction - clamped) > 0.001f || splitRightLabel != rightModeLabel) {
            splitEnabled = enabled
            splitFraction = clamped
            splitRightLabel = rightModeLabel
            invalidate()
        }
    }

    fun setColorInspectState(enabled: Boolean, samplePoint: Pair<Float, Float>?) {
        if (colorInspectEnabled != enabled || inspectPoint != samplePoint) {
            colorInspectEnabled = enabled
            inspectPoint = if (enabled) samplePoint else null
            invalidate()
        }
    }

    fun updateTargetBox(box: NormalizedRect?) {
        synchronized(targetLock) {
            if (box == null) {
                if (SystemClock.elapsedRealtime() - lastUpdateMs > 350L) {
                    smoothedTarget = null
                }
            } else {
                lastUpdateMs = SystemClock.elapsedRealtime()
                val prev = smoothedTarget
                smoothedTarget = if (prev == null) {
                    box
                } else {
                    val alpha = 0.35f
                    NormalizedRect(
                        left = lerp(prev.left, box.left, alpha),
                        top = lerp(prev.top, box.top, alpha),
                        right = lerp(prev.right, box.right, alpha),
                        bottom = lerp(prev.bottom, box.bottom, alpha)
                    )
                }
            }
        }
        postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width <= 0 || height <= 0) return false
        val touchSlopPx = 34f * density
        val dividerX = splitFraction * width

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                if (splitEnabled && abs(event.x - dividerX) <= touchSlopPx && event.y < height * 0.68f) {
                    isDraggingSplit = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                if (colorInspectEnabled && event.y < height * 0.68f) {
                    return true
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDraggingSplit) return colorInspectEnabled
                val nextFraction = (event.x / width).coerceIn(0.15f, 0.85f)
                splitFraction = nextFraction
                onSplitFractionChanged?.invoke(nextFraction)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isDraggingSplit) {
                    isDraggingSplit = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (colorInspectEnabled && abs(event.x - downX) < 20f * density && abs(event.y - downY) < 20f * density) {
                    val nx = (event.x / width).coerceIn(0f, 1f)
                    val ny = (event.y / height).coerceIn(0f, 1f)
                    inspectPoint = Pair(nx, ny)
                    onColorSampleTap?.invoke(nx, ny)
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isDraggingSplit) {
                    isDraggingSplit = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (showGrid) {
            val x1 = w / 3f
            val x2 = w * 2f / 3f
            val y1 = h / 3f
            val y2 = h * 2f / 3f
            canvas.drawLine(x1, 0f, x1, h, gridPaint)
            canvas.drawLine(x2, 0f, x2, h, gridPaint)
            canvas.drawLine(0f, y1, w, y1, gridPaint)
            canvas.drawLine(0f, y2, w, y2, gridPaint)
        }

        if (splitEnabled) {
            val dividerX = splitFraction * w
            val handleY = h * 0.44f
            val handleR = 17f * density

            canvas.drawLine(dividerX, 0f, dividerX, h, splitShadowPaint)
            canvas.drawLine(dividerX, 0f, dividerX, h, splitLinePaint)

            canvas.drawCircle(dividerX, handleY, handleR, splitHandleFillPaint)
            canvas.drawCircle(dividerX, handleY, handleR, splitShadowPaint)

            // Draw left/right arrows inside handle
            val arrowOff = 5f * density
            val arrowSize = 4f * density
            canvas.drawLine(dividerX - arrowOff - arrowSize, handleY, dividerX - arrowOff + 1f, handleY - arrowSize, splitLabelPaint)
            canvas.drawLine(dividerX - arrowOff - arrowSize, handleY, dividerX - arrowOff + 1f, handleY + arrowSize, splitLabelPaint)
            canvas.drawLine(dividerX + arrowOff + arrowSize, handleY, dividerX + arrowOff - 1f, handleY - arrowSize, splitLabelPaint)
            canvas.drawLine(dividerX + arrowOff + arrowSize, handleY, dividerX + arrowOff - 1f, handleY + arrowSize, splitLabelPaint)

            // Comparison side badges
            val labelY = h * 0.14f
            drawSideLabel(
                canvas,
                context.getString(R.string.split_left_human),
                dividerX - 12f * density,
                labelY,
                alignRight = true
            )
            if (splitRightLabel.isNotEmpty()) {
                drawSideLabel(canvas, splitRightLabel, dividerX + 12f * density, labelY, alignRight = false)
            }
        }

        if (colorInspectEnabled) {
            val pt = inspectPoint
            if (pt != null) {
                val ix = pt.first * w
                val iy = pt.second * h
                val r = 12f * density
                canvas.drawCircle(ix, iy, r, splitShadowPaint)
                canvas.drawCircle(ix, iy, r, splitLinePaint)
                canvas.drawCircle(ix, iy, 3f * density, targetPaint)
            }
        }

        if (showTarget) {
            val box = smoothedTarget ?: return
            val left = box.left * w
            val top = box.top * h
            val right = box.right * w
            val bottom = box.bottom * h
            if (right - left < 12f || bottom - top < 12f) return

            val pulse = 0.65f + 0.35f * sin(SystemClock.elapsedRealtime() / 160.0).toFloat()
            targetPaint.alpha = (pulse * 255).toInt().coerceIn(110, 255)
            targetFillPaint.alpha = (pulse * 38).toInt().coerceIn(12, 42)

            canvas.drawRect(left, top, right, bottom, targetFillPaint)

            val cornerLen = ((right - left).coerceAtMost(bottom - top) * 0.28f)
                .coerceIn(16f, 44f)

            canvas.drawLine(left, top, left + cornerLen, top, targetPaint)
            canvas.drawLine(left, top, left, top + cornerLen, targetPaint)
            canvas.drawLine(right - cornerLen, top, right, top, targetPaint)
            canvas.drawLine(right, top, right, top + cornerLen, targetPaint)
            canvas.drawLine(left, bottom - cornerLen, left, bottom, targetPaint)
            canvas.drawLine(left, bottom, left + cornerLen, bottom, targetPaint)
            canvas.drawLine(right - cornerLen, bottom, right, bottom, targetPaint)
            canvas.drawLine(right, bottom - cornerLen, right, bottom, targetPaint)

            postInvalidateOnAnimation()
        }
    }

    private fun drawSideLabel(
        canvas: Canvas,
        text: String,
        anchorX: Float,
        centerY: Float,
        alignRight: Boolean
    ) {
        val textW = splitLabelPaint.measureText(text)
        val fm = splitLabelPaint.fontMetrics
        val padH = 9f * density
        val padV = 4f * density
        val totalW = textW + padH * 2
        val left = if (alignRight) (anchorX - totalW).coerceAtLeast(8f * density) else anchorX.coerceAtMost(width - totalW - 8f * density)
        val top = centerY - (fm.descent - fm.ascent) / 2f - padV
        val bottom = centerY + (fm.descent - fm.ascent) / 2f + padV
        pillRect.set(left, top, left + totalW, bottom)
        canvas.drawRoundRect(pillRect, 12f * density, 12f * density, splitLabelBgPaint)
        canvas.drawText(text, left + padH, bottom - padV - fm.descent, splitLabelPaint)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
