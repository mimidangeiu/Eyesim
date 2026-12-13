package com.eyesim.visionshift.ui.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * Custom Shutter button supporting single tap (photo) and long press >= 300ms (video with circular progress).
 */
class ShutterButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onPhotoTap()
        fun onVideoHoldStart()
        fun onVideoHoldStop()
        fun onVideoProgressTick(elapsedMs: Long)
    }

    var listener: Listener? = null
    var maxDurationMs: Long = 30_000L

    private val density = resources.displayMetrics.density
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
    }
    private val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF18181B.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFDC2626.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val ringBounds = RectF()
    private val coreRect = RectF()
    private val handler = Handler(Looper.getMainLooper())

    private var isPressedDown = false
    private var isRecording = false
    private var ignoreNextUp = false
    private var recordingStartMs = 0L
    private var progressFraction = 0f

    private val longPressRunnable = Runnable {
        if (isPressedDown && !isRecording && isEnabled) {
            startRecordingState()
        }
    }

    private val progressTickRunnable = object : Runnable {
        override fun run() {
            if (!isRecording) return
            val elapsed = SystemClock.elapsedRealtime() - recordingStartMs
            progressFraction = (elapsed.toFloat() / maxDurationMs).coerceIn(0f, 1f)
            listener?.onVideoProgressTick(elapsed)
            invalidate()
            if (elapsed >= maxDurationMs) {
                if (isPressedDown) {
                    ignoreNextUp = true
                }
                stopRecordingState()
            } else {
                handler.postDelayed(this, 32L)
            }
        }
    }

    fun resetRecordingVisuals() {
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(progressTickRunnable)
        if (isPressedDown) {
            ignoreNextUp = true
        }
        isPressedDown = false
        isRecording = false
        progressFraction = 0f
        corePaint.color = Color.WHITE
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ignoreNextUp = false
                isPressedDown = true
                invalidate()
                handler.postDelayed(longPressRunnable, LONG_PRESS_THRESHOLD_MS)
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                val wasRecording = isRecording
                val shouldIgnore = ignoreNextUp
                ignoreNextUp = false
                isPressedDown = false
                if (wasRecording) {
                    stopRecordingState()
                } else if (!shouldIgnore) {
                    invalidate()
                    listener?.onPhotoTap()
                    performClick()
                } else {
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                ignoreNextUp = false
                isPressedDown = false
                if (isRecording) {
                    stopRecordingState()
                } else {
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = (minOf(width, height) / 2f) - 4f * density
        if (radius <= 0f) return

        ringBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawCircle(cx, cy, radius, outerBorderPaint)
        canvas.drawCircle(cx, cy, radius, outerRingPaint)

        if (isRecording) {
            canvas.drawArc(ringBounds, -90f, progressFraction * 360f, false, progressPaint)
            val squareHalf = radius * 0.34f
            corePaint.color = Color.rgb(255, 59, 48)
            coreRect.set(cx - squareHalf, cy - squareHalf, cx + squareHalf, cy + squareHalf)
            canvas.drawRoundRect(coreRect, 6f * density, 6f * density, corePaint)
        } else {
            corePaint.color = Color.WHITE
            val coreScale = if (isPressedDown) 0.72f else 0.80f
            canvas.drawCircle(cx, cy, radius * coreScale, corePaint)
        }
    }

    private fun startRecordingState() {
        isRecording = true
        recordingStartMs = SystemClock.elapsedRealtime()
        progressFraction = 0f
        listener?.onVideoHoldStart()
        handler.post(progressTickRunnable)
        invalidate()
    }

    private fun stopRecordingState() {
        if (!isRecording) return
        handler.removeCallbacks(progressTickRunnable)
        isRecording = false
        progressFraction = 0f
        corePaint.color = Color.WHITE
        invalidate()
        listener?.onVideoHoldStop()
    }

    companion object {
        private const val LONG_PRESS_THRESHOLD_MS = 300L
    }
}
