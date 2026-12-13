package com.eyesim.visionshift.ui.quiz

enum class QuizSuspectedType {
    NORMAL,
    DEUTAN,
    PROTAN,
    TRITAN,
    ACHROMAT
}

data class IshiharaPlateSpec(
    val id: Int,
    val seed: Long,
    val promptNumber: String,
    val options: List<String>,
    val normalAnswer: String,
    val deutanHintAnswer: String? = null,
    val protanHintAnswer: String? = null,
    val tritanHintAnswer: String? = null,
    val fgPalette: IntArray,
    val fgRightHalfPalette: IntArray? = null,
    val bgPalette: IntArray,
    val explanation: String,
    val isControlPlate: Boolean = false
)

data class QuizDiagnosis(
    val title: String,
    val summary: String,
    val scoreText: String,
    val suspectedType: QuizSuspectedType,
    val recommendedColorBlindType: Int?
)

/**
 * Pure JVM-testable pseudoisochromatic color vision mini-quiz engine.
 * Intended purely for educational self-exploration (not a medical diagnosis).
 */
object IshiharaQuizCore {

    const val OPTION_NONE = "Nothing"

    val plates: List<IshiharaPlateSpec> = listOf(
        IshiharaPlateSpec(
            id = 1,
            seed = 101L,
            promptNumber = "12",
            options = listOf("12", "17", "21", OPTION_NONE),
            normalAnswer = "12",
            fgPalette = intArrayOf(0xFFEA6A34.toInt(), 0xFFF28955.toInt(), 0xFFD95125.toInt()),
            bgPalette = intArrayOf(0xFF5D859B.toInt(), 0xFF749EB3.toInt(), 0xFF476C80.toInt()),
            explanation = "Control plate: both normal trichromats and nearly all color-deficient viewers can see the number 12.",
            isControlPlate = true
        ),
        IshiharaPlateSpec(
            id = 2,
            seed = 202L,
            promptNumber = "74",
            options = listOf("74", "21", "71", OPTION_NONE),
            normalAnswer = "74",
            deutanHintAnswer = "21",
            protanHintAnswer = "21",
            fgPalette = intArrayOf(0xFF6B9B58.toInt(), 0xFF83B16E.toInt(), 0xFF568245.toInt()),
            bgPalette = intArrayOf(0xFFD9725A.toInt(), 0xFFE68C75.toInt(), 0xFFC25A42.toInt()),
            explanation = "Red–green screening: normal vision reads 74, while red–green deficiency often misreads it as 21 or sees no clear digit."
        ),
        IshiharaPlateSpec(
            id = 3,
            seed = 303L,
            promptNumber = "6",
            options = listOf("6", "8", "5", OPTION_NONE),
            normalAnswer = "6",
            deutanHintAnswer = OPTION_NONE,
            protanHintAnswer = OPTION_NONE,
            fgPalette = intArrayOf(0xFF8FA34B.toInt(), 0xFFA5B863.toInt(), 0xFF76893A.toInt()),
            bgPalette = intArrayOf(0xFFC97956.toInt(), 0xFFD89070.toInt(), 0xFFB26242.toInt()),
            explanation = "Olive-green digits and warm rust dots blend into a single uniform tan tone for red–green colorblind eyes."
        ),
        IshiharaPlateSpec(
            id = 4,
            seed = 404L,
            promptNumber = "26",
            options = listOf("26", "2", "6", OPTION_NONE),
            normalAnswer = "26",
            deutanHintAnswer = "2",
            protanHintAnswer = "6",
            fgPalette = intArrayOf(0xFFD15E74.toInt(), 0xFFE0798C.toInt(), 0xFFB8495E.toInt()),
            fgRightHalfPalette = intArrayOf(0xFFD76C3D.toInt(), 0xFFE5865B.toInt(), 0xFFBE562C.toInt()),
            bgPalette = intArrayOf(0xFF7D9082.toInt(), 0xFF93A598.toInt(), 0xFF687A6D.toInt()),
            explanation = "Digit 2 leans rose-magenta (fades for Protan) while digit 6 leans warm orange-red on a muted sage background."
        ),
        IshiharaPlateSpec(
            id = 5,
            seed = 505L,
            promptNumber = "5",
            options = listOf("5", "2", "3", OPTION_NONE),
            normalAnswer = "5",
            tritanHintAnswer = OPTION_NONE,
            fgPalette = intArrayOf(0xFF4B8AC4.toInt(), 0xFF67A1D6.toInt(), 0xFF3973AA.toInt()),
            bgPalette = intArrayOf(0xFF968C58.toInt(), 0xFFA89F6D.toInt(), 0xFF7E7546.toInt()),
            explanation = "Blue–yellow (Tritan) screening: lacking S-cones makes the blue 5 blend into the ochre-olive dot background."
        ),
        IshiharaPlateSpec(
            id = 6,
            seed = 606L,
            promptNumber = "42",
            options = listOf("42", "4", "2", OPTION_NONE),
            normalAnswer = "42",
            deutanHintAnswer = "4",
            protanHintAnswer = "2",
            fgPalette = intArrayOf(0xFFDF6F48.toInt(), 0xFFEB8965.toInt(), 0xFFC55935.toInt()),
            fgRightHalfPalette = intArrayOf(0xFFCD5B79.toInt(), 0xFFDD7792.toInt(), 0xFFB34662.toInt()),
            bgPalette = intArrayOf(0xFF799283.toInt(), 0xFF8FA799.toInt(), 0xFF647D6E.toInt()),
            explanation = "Two-digit differentiator: Deutan observers typically spot 4 more clearly, while Protan observers tend to spot 2."
        )
    )

    fun evaluateQuiz(answers: List<String?>): QuizDiagnosis {
        val total = plates.size
        var normalMatches = 0
        var deutanSignals = 0
        var protanSignals = 0
        var tritanSignals = 0
        var noneCount = 0

        plates.forEachIndexed { index, plate ->
            val ans = answers.getOrNull(index)
            if (ans == plate.normalAnswer) {
                normalMatches++
            } else {
                if (ans == OPTION_NONE) {
                    noneCount++
                }
                if (plate.deutanHintAnswer != null && ans == plate.deutanHintAnswer) {
                    deutanSignals++
                }
                if (plate.protanHintAnswer != null && ans == plate.protanHintAnswer) {
                    protanSignals++
                }
                if (plate.tritanHintAnswer != null && ans == plate.tritanHintAnswer) {
                    tritanSignals++
                }
            }
        }

        val scoreText = "$normalMatches/$total normal plates"
        val disclaimer = "Note: This is an educational screen-based simulation, not a clinical eye exam."

        if (answers.getOrNull(0) == OPTION_NONE && noneCount >= 4) {
            return QuizDiagnosis(
                title = "Difficulty Separating Most Color Ranges",
                summary = "You could not see digits across most plates including the control plate. Check screen brightness or try total monochrome (Achromatopsia) simulation. $disclaimer",
                scoreText = scoreText,
                suspectedType = QuizSuspectedType.ACHROMAT,
                recommendedColorBlindType = 4
            )
        }

        if (normalMatches >= 5) {
            return QuizDiagnosis(
                title = "Normal Color Vision (Trichromacy)",
                summary = "You accurately identified nearly all standard plates. Try EyeSim's color-deficiency modes below to experience how these scenes look with impaired cones. $disclaimer",
                scoreText = scoreText,
                suspectedType = QuizSuspectedType.NORMAL,
                recommendedColorBlindType = null
            )
        }

        if (tritanSignals > 0 && tritanSignals >= deutanSignals && tritanSignals >= protanSignals) {
            return QuizDiagnosis(
                title = "Blue–Yellow Sensitivity Signs (Tritan)",
                summary = "Your responses show difficulty on blue-vs-olive discrimination. Try the Tritan simulation mode below to explore how S-cone loss alters color contrast. $disclaimer",
                scoreText = scoreText,
                suspectedType = QuizSuspectedType.TRITAN,
                recommendedColorBlindType = 3
            )
        }

        if (protanSignals > deutanSignals) {
            return QuizDiagnosis(
                title = "Red–Green Signs (Leaning Protan)",
                summary = "Your selections suggest reduced sensitivity along the red spectrum. Tap below to preview the camera world through Protan simulation. $disclaimer",
                scoreText = scoreText,
                suspectedType = QuizSuspectedType.PROTAN,
                recommendedColorBlindType = 2
            )
        }

        return QuizDiagnosis(
            title = "Red–Green Signs (Leaning Deutan)",
            summary = "Your responses suggest difficulty distinguishing green and warm brown hues—the most common form of color vision deficiency. Try the Deutan simulation below. $disclaimer",
            scoreText = scoreText,
            suspectedType = QuizSuspectedType.DEUTAN,
            recommendedColorBlindType = 1
        )
    }
}
