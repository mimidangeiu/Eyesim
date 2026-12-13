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
     * Maps normalized screen touch coordinates [normX, normY] (top-left origin)
     * back to normalized FBO UV coordinates [0..1] (bottom-left GL origin),
     * accounting for crop/fit scale and horizontal mirroring.
     */
    fun screenNormToFboCoords(
        normX: Float,
        normY: Float,
        contentWidth: Int,
        contentHeight: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        mirrorHorizontal: Boolean,
        fitCenter: Boolean = false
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
        return Pair(u, v)
    }
}
