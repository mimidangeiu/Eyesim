package com.eyesim.visionshift.camera

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.eyesim.visionshift.gl.TransformMath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/**
 * Pure JVM-testable motion clustering and coordinate mapping core for Eagle Target Box.
 */
object MotionDetectorCore {

    const val GRID_COLS = 40
    const val GRID_ROWS = 30

    /**
     * Downsamples raw Y-plane bytes into a [GRID_COLS] x [GRID_ROWS] luma grid.
     */
    fun downsampleLumaGrid(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): IntArray {
        val grid = IntArray(GRID_COLS * GRID_ROWS)
        if (width <= 0 || height <= 0) return grid

        for (gy in 0 until GRID_ROWS) {
            val py = ((gy + 0.5f) * height / GRID_ROWS).toInt().coerceIn(0, height - 1)
            val rowOffset = py * rowStride
            for (gx in 0 until GRID_COLS) {
                val px = ((gx + 0.5f) * width / GRID_COLS).toInt().coerceIn(0, width - 1)
                val idx = rowOffset + px * pixelStride
                grid[gy * GRID_COLS + gx] = if (idx in yBytes.indices) {
                    yBytes[idx].toInt() and 0xFF
                } else {
                    0
                }
            }
        }
        return grid
    }

    /**
     * Detects the dominant localized motion region between [prevGrid] and [currGrid],
     * compensating for global camera shake. Returns null if no localized motion is found.
     */
    fun detectMotionBox(
        prevGrid: IntArray,
        currGrid: IntArray,
        minActiveCells: Int = 4,
        maxActiveFraction: Float = 0.45f
    ): NormalizedRect? {
        if (prevGrid.size != currGrid.size || prevGrid.isEmpty()) return null

        val diffs = IntArray(currGrid.size)
        var sumDiff = 0L
        for (i in currGrid.indices) {
            val d = abs(currGrid[i] - prevGrid[i])
            diffs[i] = d
            sumDiff += d
        }

        val meanGlobalDiff = sumDiff.toFloat() / currGrid.size
        // Ignore frames with heavy global shake (> 32 luma avg delta).
        if (meanGlobalDiff > 32f) return null

        val threshold = (meanGlobalDiff * 1.8f + 16f).toInt().coerceIn(18, 65)

        var activeCount = 0
        var minX = GRID_COLS
        var maxX = -1
        var minY = GRID_ROWS
        var maxY = -1

        for (gy in 0 until GRID_ROWS) {
            for (gx in 0 until GRID_COLS) {
                val d = diffs[gy * GRID_COLS + gx]
                if (d >= threshold) {
                    activeCount++
                    if (gx < minX) minX = gx
                    if (gx > maxX) maxX = gx
                    if (gy < minY) minY = gy
                    if (gy > maxY) maxY = gy
                }
            }
        }

        val maxCells = (currGrid.size * maxActiveFraction).toInt()
        if (activeCount < minActiveCells || activeCount > maxCells || maxX < minX || maxY < minY) {
            return null
        }

        // Pad box slightly for comfortable reticle framing.
        val padX = 1.5f / GRID_COLS
        val padY = 1.5f / GRID_ROWS
        return NormalizedRect(
            left = (minX.toFloat() / GRID_COLS - padX).coerceIn(0f, 1f),
            top = (minY.toFloat() / GRID_ROWS - padY).coerceIn(0f, 1f),
            right = ((maxX + 1).toFloat() / GRID_COLS + padX).coerceIn(0f, 1f),
            bottom = ((maxY + 1).toFloat() / GRID_ROWS + padY).coerceIn(0f, 1f)
        )
    }

    /**
     * Maps a normalized [NormalizedRect] from raw ImageAnalysis buffer coordinates
     * into upright, center-cropped, front-mirrored UI viewport coordinates [0..1].
     */
    fun mapToViewport(
        box: NormalizedRect,
        rawWidth: Int,
        rawHeight: Int,
        rotationDegrees: Int,
        isFrontCamera: Boolean,
        viewportWidth: Int,
        viewportHeight: Int,
        digitalZoom: Float = 1.0f
    ): NormalizedRect? {
        val corners = listOf(
            rotateNormalizedPoint(box.left, box.top, rotationDegrees),
            rotateNormalizedPoint(box.right, box.bottom, rotationDegrees),
            rotateNormalizedPoint(box.left, box.bottom, rotationDegrees),
            rotateNormalizedPoint(box.right, box.top, rotationDegrees)
        )

        var uLeft = corners.minOf { it.first }
        var uRight = corners.maxOf { it.first }
        val uTop = corners.minOf { it.second }
        val uBottom = corners.maxOf { it.second }

        if (isFrontCamera) {
            val mirroredLeft = 1f - uRight
            val mirroredRight = 1f - uLeft
            uLeft = mirroredLeft
            uRight = mirroredRight
        }

        val oriented = TransformMath.orientedDimensions(rawWidth, rawHeight, rotationDegrees)
        val cropScale = TransformMath.computeCenterCropScale(
            contentWidth = oriented.width,
            contentHeight = oriented.height,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
        val zoom = digitalZoom.coerceAtLeast(1f)

        val vLeft = ((uLeft - 0.5f) * cropScale.scaleX * zoom + 0.5f).coerceIn(0f, 1f)
        val vRight = ((uRight - 0.5f) * cropScale.scaleX * zoom + 0.5f).coerceIn(0f, 1f)
        val vTop = ((uTop - 0.5f) * cropScale.scaleY * zoom + 0.5f).coerceIn(0f, 1f)
        val vBottom = ((uBottom - 0.5f) * cropScale.scaleY * zoom + 0.5f).coerceIn(0f, 1f)

        if (vRight <= vLeft || vBottom <= vTop) return null
        return NormalizedRect(
            left = min(vLeft, vRight),
            top = min(vTop, vBottom),
            right = max(vLeft, vRight),
            bottom = max(vTop, vBottom)
        )
    }

    private fun rotateNormalizedPoint(nx: Float, ny: Float, rotationDegrees: Int): Pair<Float, Float> {
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> Pair(1f - ny, nx)
            180 -> Pair(1f - nx, 1f - ny)
            270 -> Pair(ny, 1f - nx)
            else -> Pair(nx, ny)
        }
    }
}

/**
 * CameraX ImageAnalysis analyzer running at ~12–15 fps on 320x240 grayscale frames
 * for Eagle mode small-object motion tracking.
 */
class MotionAnalyzer(
    private val onMotionBoxUpdated: (NormalizedRect?) -> Unit
) : ImageAnalysis.Analyzer {

    @Volatile
    var isEnabled: Boolean = false
        set(value) {
            field = value
            if (!value) {
                previousGrid = null
                onMotionBoxUpdated(null)
            }
        }

    @Volatile
    var isLowLightMeterEnabled: Boolean = false

    @Volatile
    var isLowLight: Boolean = false
        private set

    @Volatile
    var isFrontCamera: Boolean = false

    @Volatile
    var viewportWidth: Int = 1080

    @Volatile
    var viewportHeight: Int = 1920

    @Volatile
    var digitalZoom: Float = 1.0f

    private var previousGrid: IntArray? = null
    private var lastAnalyzedMs: Long = 0L
    private var lastLumaCheckMs: Long = 0L
    private var rowBytesScratch: ByteArray = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        try {
            if (!isEnabled && !isLowLightMeterEnabled) return

            val now = SystemClock.elapsedRealtime()
            val shouldCheckMotion = isEnabled && (now - lastAnalyzedMs >= MIN_INTERVAL_MS)
            val shouldCheckLuma = isLowLightMeterEnabled && (now - lastLumaCheckMs >= LUMA_INTERVAL_MS)
            if (!shouldCheckMotion && !shouldCheckLuma) return

            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val remaining = buffer.remaining()
            if (rowBytesScratch.size < remaining) {
                rowBytesScratch = ByteArray(remaining)
            }
            buffer.rewind()
            buffer.get(rowBytesScratch, 0, remaining)

            val currGrid = MotionDetectorCore.downsampleLumaGrid(
                yBytes = rowBytesScratch,
                width = image.width,
                height = image.height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride
            )

            if (shouldCheckLuma) {
                lastLumaCheckMs = now
                var sum = 0L
                for (v in currGrid) sum += v
                val avgLuma = if (currGrid.isNotEmpty()) sum.toFloat() / currGrid.size else 128f
                isLowLight = avgLuma < LOW_LIGHT_LUMA_THRESHOLD
            }

            if (!shouldCheckMotion) return
            lastAnalyzedMs = now

            val prev = previousGrid
            previousGrid = currGrid
            if (prev == null) return

            val rawBox = MotionDetectorCore.detectMotionBox(prev, currGrid)
            val mappedBox = rawBox?.let {
                MotionDetectorCore.mapToViewport(
                    box = it,
                    rawWidth = image.width,
                    rawHeight = image.height,
                    rotationDegrees = image.imageInfo.rotationDegrees,
                    isFrontCamera = isFrontCamera,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    digitalZoom = digitalZoom
                )
            }
            onMotionBoxUpdated(mappedBox)
        } finally {
            image.close()
        }
    }

    companion object {
        private const val MIN_INTERVAL_MS = 70L
        private const val LUMA_INTERVAL_MS = 400L
        private const val LOW_LIGHT_LUMA_THRESHOLD = 68f
    }
}
