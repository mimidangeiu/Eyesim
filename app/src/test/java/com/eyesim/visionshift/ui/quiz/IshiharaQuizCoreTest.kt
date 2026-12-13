package com.eyesim.visionshift.ui.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IshiharaQuizCoreTest {

    @Test
    fun `all plates define complete options, palettes, and explanations`() {
        assertEquals(6, IshiharaQuizCore.plates.size)
        IshiharaQuizCore.plates.forEach { plate ->
            assertTrue(plate.promptNumber.isNotBlank())
            assertEquals(4, plate.options.size)
            assertTrue(plate.options.contains(plate.normalAnswer))
            assertTrue(plate.fgPalette.isNotEmpty())
            assertTrue(plate.bgPalette.isNotEmpty())
            assertTrue(plate.explanation.isNotBlank())
        }
    }

    @Test
    fun `evaluateQuiz returns NORMAL when all answers match normal vision`() {
        val normalAnswers = IshiharaQuizCore.plates.map { it.normalAnswer }
        val result = IshiharaQuizCore.evaluateQuiz(normalAnswers)

        assertEquals(QuizSuspectedType.NORMAL, result.suspectedType)
        assertNull(result.recommendedColorBlindType)
        assertEquals("6/6 normal plates", result.scoreText)
    }

    @Test
    fun `evaluateQuiz detects Deutan, Protan, Tritan, and Achromat patterns`() {
        val deutan = IshiharaQuizCore.evaluateQuiz(listOf("12", "21", "Nothing", "2", "5", "4"))
        assertEquals(QuizSuspectedType.DEUTAN, deutan.suspectedType)
        assertEquals(1, deutan.recommendedColorBlindType)

        val protan = IshiharaQuizCore.evaluateQuiz(listOf("12", "21", "Nothing", "6", "5", "2"))
        assertEquals(QuizSuspectedType.PROTAN, protan.suspectedType)
        assertEquals(2, protan.recommendedColorBlindType)

        val tritan = IshiharaQuizCore.evaluateQuiz(listOf("12", "74", "6", "26", IshiharaQuizCore.OPTION_NONE, "42").let {
            // Two misses incl. tritan plate to trigger non-normal branch
            listOf("12", "71", "6", "26", IshiharaQuizCore.OPTION_NONE, "42")
        })
        assertEquals(QuizSuspectedType.TRITAN, tritan.suspectedType)
        assertEquals(3, tritan.recommendedColorBlindType)

        val achromat = IshiharaQuizCore.evaluateQuiz(List(6) { IshiharaQuizCore.OPTION_NONE })
        assertEquals(QuizSuspectedType.ACHROMAT, achromat.suspectedType)
        assertEquals(4, achromat.recommendedColorBlindType)
    }
}
