package com.eyesim.visionshift.ui.chart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

data class SnellenRow(
    val acuityLabel: String,
    val letters: String,
    val textSizePx: Float
)

/**
 * Pure JVM-testable clinical Snellen optotype chart specification.
 */
object SnellenChartCore {

    val rows: List<SnellenRow> = listOf(
        SnellenRow("20/200", "E", 118f),
        SnellenRow("20/100", "F  P", 82f),
        SnellenRow("20/70", "T  O  Z", 62f),
        SnellenRow("20/50", "L  P  E  D", 48f),
        SnellenRow("20/40", "P  E  C  F  D", 38f),
        SnellenRow("20/30", "E  D  F  C  Z  P", 31f),
        SnellenRow("20/25", "F  E  L  O  P  Z  D", 25f),
        SnellenRow("20/20", "D  E  F  P  O  T  E  C", 20f)
    )

    val readingSamples: List<Pair<String, Float>> = listOf(
        "The quick brown fox jumps over the lazy dog." to 30f,
        "Street signs & small medicine labels blur with diopter shifts." to 23f,
        "20/20 benchmark: crisp central detail without edge halation or glare." to 18f
    )
}

/**
 * Renders a high-contrast virtual Snellen Eye Chart & Reading Sample bitmap
 * designed to pass through EyeSim's real-time OpenGL ES shader pipeline.
 */
object SnellenChartGenerator {

    fun createChartBitmap(width: Int = 1080, height: Int = 2160): Bitmap {
        val w = width.coerceAtLeast(360)
        val h = height.coerceAtLeast(720)
        val sx = w / 1080f
        val sy = h / 2160f

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Deep navy clinical exam-room backdrop matching the viewport edge-to-edge.
        canvas.drawColor(Color.parseColor("#FF111B2E"))

        val cardRect = RectF(56f * sx, 300f * sy, w - 56f * sx, 1380f * sy)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFCBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 3f * sx
        }
        canvas.drawRoundRect(cardRect, 28f * sx, 28f * sx, cardFill)
        canvas.drawRoundRect(cardRect, 28f * sx, 28f * sx, cardStroke)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF475569")
            textSize = 24f * sx
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SNELLEN ACUITY CHART", w / 2f, cardRect.top + 48f * sy, headerPaint)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFE2E8F0")
            strokeWidth = 2f * sx
        }
        canvas.drawLine(
            cardRect.left + 40f * sx,
            cardRect.top + 68f * sy,
            cardRect.right - 40f * sx,
            cardRect.top + 68f * sy,
            dividerPaint
        )

        val optotypePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF0F172A")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF64748B")
            textSize = 22f * sx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }

        var cursorY = cardRect.top + 96f * sy
        SnellenChartCore.rows.forEach { row ->
            val scaledSize = row.textSizePx * sx
            optotypePaint.textSize = scaledSize
            val baseline = cursorY + scaledSize * 0.82f
            canvas.drawText(row.acuityLabel, cardRect.left + 36f * sx, baseline - scaledSize * 0.14f, labelPaint)
            canvas.drawText(row.letters, w / 2f + 24f * sx, baseline, optotypePaint)
            cursorY = baseline + (18f * sy)
        }

        // Clinical Duochrome Red / Green comparison bars
        val barTop = cursorY + 14f * sy
        val barHeight = 58f * sy
        val barLeft = cardRect.left + 44f * sx
        val barRight = cardRect.right - 44f * sx
        val barMid = (barLeft + barRight) / 2f

        val redBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFE11D48") }
        val greenBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF16A34A") }
        canvas.drawRect(barLeft, barTop, barMid, barTop + barHeight, redBarPaint)
        canvas.drawRect(barMid, barTop, barRight, barTop + barHeight, greenBarPaint)

        optotypePaint.textSize = 36f * sx
        optotypePaint.color = Color.parseColor("#FF0F172A")
        val duoBaseline = barTop + barHeight * 0.72f
        canvas.drawText("E  O", (barLeft + barMid) / 2f, duoBaseline, optotypePaint)
        canvas.drawText("C  Z", (barMid + barRight) / 2f, duoBaseline, optotypePaint)

        // Reading Stress-Test Paragraph
        val readTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF475569")
            textSize = 20f * sx
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        var readY = barTop + barHeight + 40f * sy
        canvas.drawText("READING STRESS TEST", w / 2f, readY, readTitlePaint)
        readY += 16f * sy

        val readPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF0F172A")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        SnellenChartCore.readingSamples.forEach { (line, sizePx) ->
            val scaled = sizePx * sx
            readPaint.textSize = scaled
            readY += scaled + 16f * sy
            if (readY < cardRect.bottom - 20f * sy) {
                canvas.drawText(line, w / 2f, readY, readPaint)
            }
        }

        return bitmap
    }
}
