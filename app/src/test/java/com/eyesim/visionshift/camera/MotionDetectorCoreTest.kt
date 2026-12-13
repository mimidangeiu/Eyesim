package com.eyesim.visionshift.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionDetectorCoreTest {

    @Test
    fun `detectMotionBox returns localized bounding box for small moving object`() {
        val total = MotionDetectorCore.GRID_COLS * MotionDetectorCore.GRID_ROWS
        val prev = IntArray(total) { 100 }
        val curr = IntArray(total) { 100 }

        // Place a small 4x4 moving object near grid center (cols 18..21, rows 13..16).
        for (r in 13..16) {
            for (c in 18..21) {
                curr[r * MotionDetectorCore.GRID_COLS + c] = 200
            }
        }

        val box = MotionDetectorCore.detectMotionBox(prev, curr)
        assertNotNull(box)
        box!!
        assertTrue(box.left in 0.35f..0.50f)
        assertTrue(box.right in 0.50f..0.65f)
        assertTrue(box.top in 0.35f..0.50f)
        assertTrue(box.bottom in 0.50f..0.65f)
    }

    @Test
    fun `detectMotionBox returns null when entire frame shifts due to heavy shake`() {
        val total = MotionDetectorCore.GRID_COLS * MotionDetectorCore.GRID_ROWS
        val prev = IntArray(total) { 50 }
        val curr = IntArray(total) { 120 }

        assertNull(MotionDetectorCore.detectMotionBox(prev, curr))
    }

    @Test
    fun `mapToViewport rotates 90 degrees and mirrors for front camera`() {
        val rawBox = NormalizedRect(left = 0.1f, top = 0.2f, right = 0.3f, bottom = 0.4f)
        val backMapped = MotionDetectorCore.mapToViewport(
            box = rawBox,
            rawWidth = 320,
            rawHeight = 240,
            rotationDegrees = 90,
            isFrontCamera = false,
            viewportWidth = 240,
            viewportHeight = 320,
            digitalZoom = 1.0f
        )
        assertNotNull(backMapped)
        // After 90 deg rotation: uLeft = 1 - 0.4 = 0.6, uRight = 1 - 0.2 = 0.8
        assertEquals(0.6f, backMapped!!.left, 0.001f)
        assertEquals(0.8f, backMapped.right, 0.001f)
        assertEquals(0.1f, backMapped.top, 0.001f)
        assertEquals(0.3f, backMapped.bottom, 0.001f)

        val frontMapped = MotionDetectorCore.mapToViewport(
            box = rawBox,
            rawWidth = 320,
            rawHeight = 240,
            rotationDegrees = 90,
            isFrontCamera = true,
            viewportWidth = 240,
            viewportHeight = 320,
            digitalZoom = 1.0f
        )
        assertNotNull(frontMapped)
        assertEquals(0.2f, frontMapped!!.left, 0.001f)
        assertEquals(0.4f, frontMapped.right, 0.001f)
    }
}
