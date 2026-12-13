package com.eyesim.visionshift.gl

import org.junit.Assert.assertEquals
import org.junit.Test

class TransformMathTest {

    @Test
    fun `orientedDimensions swaps width and height for 90 and 270 degrees`() {
        assertEquals(TransformMath.Size2D(720, 1280), TransformMath.orientedDimensions(1280, 720, 90))
        assertEquals(TransformMath.Size2D(720, 1280), TransformMath.orientedDimensions(1280, 720, 270))
        assertEquals(TransformMath.Size2D(1280, 720), TransformMath.orientedDimensions(1280, 720, 0))
        assertEquals(TransformMath.Size2D(1280, 720), TransformMath.orientedDimensions(1280, 720, 180))
    }

    @Test
    fun `computeCenterCropScale expands wider axis for landscape content in portrait viewport`() {
        val scale = TransformMath.computeCenterCropScale(
            contentWidth = 1080,
            contentHeight = 1080,
            viewportWidth = 1080,
            viewportHeight = 2160
        )
        assertEquals(2.0f, scale.scaleX, 0.001f)
        assertEquals(1.0f, scale.scaleY, 0.001f)
    }

    @Test
    fun `computeCenterCropScale expands taller axis for tall content in wide viewport`() {
        val scale = TransformMath.computeCenterCropScale(
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 1080,
            viewportHeight = 1080
        )
        assertEquals(1.0f, scale.scaleX, 0.001f)
        assertEquals(1280f / 720f, scale.scaleY, 0.001f)
    }

    @Test
    fun `buildMvpMatrix negates X scale when mirrorHorizontal is true`() {
        val mirrored = TransformMath.buildMvpMatrix(
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 720,
            viewportHeight = 1280,
            mirrorHorizontal = true
        )
        assertEquals(-1.0f, mirrored[0], 0.001f)
        assertEquals(1.0f, mirrored[5], 0.001f)
    }

    @Test
    fun `screenNormToFboCoords maps center and mirrored edges accurately`() {
        val center = TransformMath.screenNormToFboCoords(
            normX = 0.5f,
            normY = 0.5f,
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 720,
            viewportHeight = 1280,
            mirrorHorizontal = false
        )
        assertEquals(0.5f, center.first, 0.001f)
        assertEquals(0.5f, center.second, 0.001f)

        val topLeftMirrored = TransformMath.screenNormToFboCoords(
            normX = 0.0f,
            normY = 0.0f,
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 720,
            viewportHeight = 1280,
            mirrorHorizontal = true
        )
        assertEquals(1.0f, topLeftMirrored.first, 0.001f)
        assertEquals(1.0f, topLeftMirrored.second, 0.001f)
    }

    @Test
    fun `screenNormToFboCoords applies wide-FOV radial pull toward center when zoomed out`() {
        val normal = TransformMath.screenNormToFboCoords(
            normX = 0.85f,
            normY = 0.25f,
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 720,
            viewportHeight = 1280,
            mirrorHorizontal = false,
            wideZoomFactor = 1.0f
        )
        val wideDog = TransformMath.screenNormToFboCoords(
            normX = 0.85f,
            normY = 0.25f,
            contentWidth = 720,
            contentHeight = 1280,
            viewportWidth = 720,
            viewportHeight = 1280,
            mirrorHorizontal = false,
            wideZoomFactor = 0.65f
        )
        // Wide-FOV edge pulls sample coordinate slightly inward toward 0.5 center
        org.junit.Assert.assertTrue(wideDog.first < normal.first)
        org.junit.Assert.assertTrue(wideDog.second < normal.second)
    }
}
