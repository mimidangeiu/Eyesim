package com.eyesim.visionshift.ui.quiz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

/**
 * Procedurally packed Ishihara pseudoisochromatic circular dot plate rendered on Canvas,
 * with optional ColorMatrix simulation preview (Normal / Deutan / Protan / Tritan / Achromat).
 */
class IshiharaPlateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Dot(
        val cxNorm: Float,
        val cyNorm: Float,
        val rNorm: Float,
        val argb: Int
    )

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0xFFE2E8F0.toInt()
    }

    private var cachedPlateKey: Pair<Int, Long>? = null
    private var dots: List<Dot> = emptyList()
    private var previewFilterType: Int = 0

    fun setPlate(spec: IshiharaPlateSpec) {
        val key = Pair(spec.id, spec.seed)
        if (cachedPlateKey != key) {
            cachedPlateKey = key
            dots = generateDots(spec)
            invalidate()
        }
    }

    fun setPreviewFilterType(type: Int) {
        val clamped = type.coerceIn(0, 4)
        if (previewFilterType == clamped) return
        previewFilterType = clamped
        dotPaint.colorFilter = when (clamped) {
            1 -> ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        0.625f, 0.375f, 0f, 0f, 0f,
                        0.70f, 0.30f, 0f, 0f, 0f,
                        0f, 0.30f, 0.70f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            2 -> ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        0.567f, 0.433f, 0f, 0f, 0f,
                        0.558f, 0.442f, 0f, 0f, 0f,
                        0f, 0.242f, 0.758f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            3 -> ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        0.95f, 0.05f, 0f, 0f, 0f,
                        0f, 0.433f, 0.567f, 0f, 0f,
                        0f, 0.475f, 0.525f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            4 -> ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            else -> null
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val left = (width - size) * 0.5f
        val top = (height - size) * 0.5f

        val cx = width * 0.5f
        val cy = height * 0.5f
        val radius = size * 0.49f

        dots.forEach { dot ->
            dotPaint.color = dot.argb
            canvas.drawCircle(
                left + dot.cxNorm * size,
                top + dot.cyNorm * size,
                dot.rNorm * size,
                dotPaint
            )
        }
        canvas.drawCircle(cx, cy, radius, rimPaint)
    }

    private fun generateDots(spec: IshiharaPlateSpec): List<Dot> {
        val maskSize = 128
        val maskBmp = createBitmap(maskSize, maskSize)
        val maskCanvas = Canvas(maskBmp)
        maskCanvas.drawColor(Color.TRANSPARENT)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = if (spec.promptNumber.length >= 2) 58f else 70f
        }
        val fm = textPaint.fontMetrics
        val baseline = maskSize * 0.5f - (fm.ascent + fm.descent) * 0.5f
        maskCanvas.drawText(spec.promptNumber, maskSize * 0.5f, baseline, textPaint)

        val random = Random(spec.seed)
        val packed = ArrayList<Dot>(520)
        val radii = floatArrayOf(0.036f, 0.026f, 0.018f, 0.012f)
        val gap = 0.0045f

        for (r in radii) {
            val attempts = if (r > 0.02f) 1100 else 1700
            for (a in 0 until attempts) {
                val angle = random.nextFloat() * (Math.PI.toFloat() * 2f)
                val distMax = 0.475f - r
                val rad = kotlin.math.sqrt(random.nextFloat()) * distMax
                val nx = 0.5f + kotlin.math.cos(angle) * rad
                val ny = 0.5f + kotlin.math.sin(angle) * rad

                var overlaps = false
                for (existing in packed) {
                    val minD = r + existing.rNorm + gap
                    if (hypot((nx - existing.cxNorm).toDouble(), (ny - existing.cyNorm).toDouble()) < minD) {
                        overlaps = true
                        break
                    }
                }
                if (overlaps) continue

                val px = (nx * (maskSize - 1)).toInt().coerceIn(0, maskSize - 1)
                val py = (ny * (maskSize - 1)).toInt().coerceIn(0, maskSize - 1)
                val insideDigit = Color.alpha(maskBmp[px, py]) > 110

                val palette = when {
                    insideDigit && spec.fgRightHalfPalette != null && nx >= 0.5f -> spec.fgRightHalfPalette
                    insideDigit -> spec.fgPalette
                    else -> spec.bgPalette
                }
                val color = palette[random.nextInt(palette.size)]
                packed.add(Dot(nx, ny, r, color))
            }
        }

        maskBmp.recycle()
        return packed
    }
}
