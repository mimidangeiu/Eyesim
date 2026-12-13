package com.eyesim.visionshift.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnellenChartCoreTest {

    @Test
    fun `snellen rows progress monotonically from 20_200 down to 20_20`() {
        val rows = SnellenChartCore.rows
        assertEquals(8, rows.size)
        assertEquals("20/200", rows.first().acuityLabel)
        assertEquals("20/20", rows.last().acuityLabel)

        for (i in 1 until rows.size) {
            assertTrue(
                "Row ${rows[i].acuityLabel} should have smaller text than ${rows[i - 1].acuityLabel}",
                rows[i].textSizePx < rows[i - 1].textSizePx
            )
            assertTrue(rows[i].letters.isNotBlank())
        }
    }

    @Test
    fun `reading samples decrease in size for reading stress test`() {
        val samples = SnellenChartCore.readingSamples
        assertEquals(3, samples.size)
        assertTrue(samples[0].second > samples[1].second)
        assertTrue(samples[1].second > samples[2].second)
    }
}
