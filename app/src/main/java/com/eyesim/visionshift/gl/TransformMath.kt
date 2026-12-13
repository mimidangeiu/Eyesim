package com.eyesim.visionshift.gl

import kotlin.math.max

/**
 * Pure JVM-testable math helpers for camera orientation, center-crop/fit scaling, and mirroring.
 */
object TransformMath {

    data class Scale2D(val scaleX: Float, val scaleY: Float)

    data class Size2D(val width: Int, val height: Int)

    fun orientedDimensions(width: Int, height: Int, rotationDegrees: Int): Size2D {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        return if (normalized == 90 || normalized == 270) {
            Size2D(height, width)
        } else {
            Size2D(width, height)
        }
    }

    fun computeCenterCropScale(
        contentWidth: Int,
        contentHeight: Int,
        viewportWidth: Int,
        viewportHeight: Int
    ): Scale2D {
        if (contentWidth <= 0 || contentHeight <= 0 || viewportWidth <= 0 || viewportHeight <= 0) {
            return Scale2D(1f, 1f)
        }
        val contentAspect = contentWidth.toFloat() / contentHeight.toFloat()
        val viewportAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        return if (contentAspect > viewportAspect) {
            Scale2D(scaleX = contentAspect / viewportAspect, scaleY = 1f)
        } else {
            Scale2D(scaleX = 1f, scaleY = viewportAspect / contentAspect)
        }
    }

    fun computeFitCenterScale(
        contentWidth: Int,
        contentHeight: Int,
        viewportWidth: Int,
        viewportHeight: Int
    ): Scale2D {
        if (contentWidth <= 0 || contentHeight <= 0 || viewportWidth <= 0 || viewportHeight <= 0) {
            return Scale2D(1f, 1f)
        }
        val contentAspect = contentWidth.toFloat() / contentHeight.toFloat()
        val viewportAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        return if (contentAspect > viewportAspect) {
            Scale2D(scaleX = 1f, scaleY = viewportAspect / contentAspect)
        } else {
            Scale2D(scaleX = contentAspect / viewportAspect, scaleY = 1f)
        }
    }

    fun buildMvpMatrix(
        contentWidth: Int,
        contentHeight: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        mirrorHorizontal: Boolean,
        fitCenter: Boolean = false
    ): FloatArray {
        val scale = if (fitCenter) {
            computeFitCenterScale(contentWidth, contentHeight, viewportWidth, viewportHeight)
        } else {
            computeCenterCropScale(contentWidth, contentHeight, viewportWidth, viewportHeight)
        }
        val sx = if (mirrorHorizontal) -scale.scaleX else scale.scaleX
        val sy = scale.scaleY
        return floatArrayOf(
            sx, 0f, 0f, 0f,
            0f, sy, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
    }

    /**
     * Mirrors ShaderProgram.WIDE_FOV_GLSL_FN so CPU coordinate mapping stays aligned
     * with wide-angle shaders (Dog, Cat, Fly).
     */
    fun applyWideFov(u: Float, v: Float, wideZoom: Float): Pair<Float, Float> {
        if (wideZoom >= 0.995f) return Pair(u.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        val k = (1.0f - wideZoom).coerceIn(0.0f, 0.45f) * 0.48f
        val px = u - 0.5f
        val py = v - 0.5f
        val r2 = (px * px + py * py) * 2.0f
        val factor = 1.0f - k * (1.0f - r2)
        return Pair(
            (0.5f + px * factor).coerceIn(0f, 1f),
            (0.5f + py * factor).coerceIn(0f, 1f)
        )
    }

    /**
     * Maps normalized screen touch coordinates [normX, normY] (top-left origin)
     * back to normalized FBO UV coordinates [0..1] (bottom-left GL origin),
     * accounting for crop/fit scale, horizontal mirroring, and optional wide-FOV warp.
     */
    fun screenNormToFboCoords(
        normX: Float,
        normY: Float,
        contentWidth: Int,
        contentHeight: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        mirrorHorizontal: Boolean,
        fitCenter: Boolean = false,
        wideZoomFactor: Float = 1.0f
    ): Pair<Float, Float> {
        val scale = if (fitCenter) {
            computeFitCenterScale(contentWidth, contentHeight, viewportWidth, viewportHeight)
        } else {
            computeCenterCropScale(contentWidth, contentHeight, viewportWidth, viewportHeight)
        }
        val ndcX = normX.coerceIn(0f, 1f) * 2f - 1f
        val ndcY = 1f - normY.coerceIn(0f, 1f) * 2f
        val sx = if (mirrorHorizontal) -scale.scaleX else scale.scaleX
        val sy = max(scale.scaleY, 0.001f)

        val quadX = ndcX / sx
        val quadY = ndcY / sy
        val u = ((quadX + 1f) * 0.5f).coerceIn(0f, 1f)
        val v = ((quadY + 1f) * 0.5f).coerceIn(0f, 1f)
        return applyWideFov(u, v, wideZoomFactor)
    }
}
