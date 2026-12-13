package com.eyesim.visionshift.ui.hunt

import com.eyesim.visionshift.gl.ColorInspectResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorHuntCoreTest {

    @Test
    fun `evaluateTap scores hit when human color matches target even if simulated looks brown`() {
        val round1 = ColorHuntCore.rounds.first() // GREEN under Deutan
        val sample = ColorInspectResult(
            humanRgb = 0xFF16A34A.toInt(),
            simulatedRgb = 0xFF8C7A2B.toInt(),
            humanName = "Green",
            simulatedName = "Olive",
            humanHex = "#16A34A",
            simulatedHex = "#8C7A2B",
            normX = 0.5f,
            normY = 0.5f
        )

        val feedback = ColorHuntCore.evaluateTap(round1, sample, remainingSeconds = 20)
        assertTrue(feedback.isHit)
        assertEquals(160, feedback.pointsEarned)
        assertTrue(feedback.headline.contains("Green"))
    }

    @Test
    fun `evaluateTap scores zero on miss and reveals actual human color`() {
        val round2 = ColorHuntCore.rounds[1] // RED under Protan
        val sample = ColorInspectResult(
            humanRgb = 0xFF78553A.toInt(),
            simulatedRgb = 0xFF6B5836.toInt(),
            humanName = "Brown",
            simulatedName = "Brown",
            humanHex = "#78553A",
            simulatedHex = "#6B5836",
            normX = 0.4f,
            normY = 0.4f
        )

        val feedback = ColorHuntCore.evaluateTap(round2, sample, remainingSeconds = 15)
        assertFalse(feedback.isHit)
        assertEquals(0, feedback.pointsEarned)
        assertTrue(feedback.headline.contains("Brown"))
    }

    @Test
    fun `summaryHeadline scales cleanly across hit counts`() {
        assertTrue(ColorHuntCore.summaryHeadline(5, 5).contains("Master"))
        assertTrue(ColorHuntCore.summaryHeadline(3, 5).contains("Sharp"))
        assertTrue(ColorHuntCore.summaryHeadline(0, 5).contains("0/5"))
    }
}
