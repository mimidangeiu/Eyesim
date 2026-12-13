package com.eyesim.visionshift.gl

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorInspectorCoreTest {

    @Test
    fun `classifyColorName identifies primary and neutral colors accurately`() {
        assertEquals("Red", ColorInspectorCore.classifyColorName(230, 35, 35))
        assertEquals("Green", ColorInspectorCore.classifyColorName(40, 200, 55))
        assertEquals("Blue", ColorInspectorCore.classifyColorName(30, 100, 235))
        assertEquals("Yellow", ColorInspectorCore.classifyColorName(240, 220, 40))
        assertEquals("White", ColorInspectorCore.classifyColorName(245, 245, 245))
        assertEquals("Black", ColorInspectorCore.classifyColorName(15, 15, 15))
    }

    @Test
    fun `toHex formats RGB values cleanly`() {
        assertEquals("#FF0284", ColorInspectorCore.toHex(255, 2, 132))
        assertEquals("#000000", ColorInspectorCore.toHex(-5, 0, 0))
    }
}
