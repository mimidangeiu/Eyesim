package com.eyesim.visionshift.ui.hunt

import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.gl.ColorInspectResult

enum class HuntTargetColor(
    val displayName: String,
    val swatchColor: Int,
    val acceptedNames: Set<String>
) {
    GREEN("Green", 0xFF16A34A.toInt(), setOf("Green", "Forest Green")),
    RED("Red", 0xFFDC2626.toInt(), setOf("Red", "Dark Red")),
    BLUE("Blue", 0xFF2563EB.toInt(), setOf("Blue", "Navy Blue")),
    YELLOW("Yellow", 0xFFEAB308.toInt(), setOf("Yellow"))
}

data class ColorHuntRound(
    val number: Int,
    val target: HuntTargetColor,
    val lensMode: VisionMode,
    val lensSliderValue: Float,
    val lensLabel: String,
    val hint: String
)

data class HuntTapFeedback(
    val isHit: Boolean,
    val pointsEarned: Int,
    val headline: String,
    val detail: String,
    val humanRgb: Int,
    val simulatedRgb: Int
)

/**
 * Pure JVM-testable game engine for AR Color Hunt: tests whether objects tapped under a
 * color-deficiency or animal lens actually match the target color in Human Eye RGB space.
 */
object ColorHuntCore {

    const val INITIAL_SECONDS = 35
    const val HIT_TIME_BONUS_SECONDS = 3

    val rounds: List<ColorHuntRound> = listOf(
        ColorHuntRound(
            number = 1,
            target = HuntTargetColor.GREEN,
            lensMode = VisionMode.HUMAN_COLORBLIND,
            lensSliderValue = 1f,
            lensLabel = "Deutan",
            hint = "Green merges toward olive/brown under M-cone loss."
        ),
        ColorHuntRound(
            number = 2,
            target = HuntTargetColor.RED,
            lensMode = VisionMode.HUMAN_COLORBLIND,
            lensSliderValue = 2f,
            lensLabel = "Protan",
            hint = "Reds dim and resemble dark brown without L-cones."
        ),
        ColorHuntRound(
            number = 3,
            target = HuntTargetColor.GREEN,
            lensMode = VisionMode.DOG,
            lensSliderValue = 0f,
            lensLabel = "Dog Vision",
            hint = "Canine dichromatic vision maps green to yellow–brown."
        ),
        ColorHuntRound(
            number = 4,
            target = HuntTargetColor.BLUE,
            lensMode = VisionMode.HUMAN_COLORBLIND,
            lensSliderValue = 3f,
            lensLabel = "Tritan",
            hint = "S-cone loss compresses blue–green perception."
        ),
        ColorHuntRound(
            number = 5,
            target = HuntTargetColor.YELLOW,
            lensMode = VisionMode.HUMAN_COLORBLIND,
            lensSliderValue = 4f,
            lensLabel = "Mono",
            hint = "Rely on relative brightness without cone color."
        )
    )

    fun evaluateTap(
        round: ColorHuntRound,
        sample: ColorInspectResult,
        remainingSeconds: Int
    ): HuntTapFeedback {
        val isHit = sample.humanName in round.target.acceptedNames
        if (isHit) {
            val bonus = remainingSeconds.coerceAtLeast(0) * 3
            val pts = 100 + bonus
            return HuntTapFeedback(
                isHit = true,
                pointsEarned = pts,
                headline = "Found ${round.target.displayName}! +$pts pts",
                detail = "Human ${sample.humanName} (${sample.humanHex}) looked like ${sample.simulatedName} under ${round.lensLabel}.",
                humanRgb = sample.humanRgb,
                simulatedRgb = sample.simulatedRgb
            )
        }
        return HuntTapFeedback(
            isHit = false,
            pointsEarned = 0,
            headline = "Not ${round.target.displayName} — that's ${sample.humanName}",
            detail = "Under ${round.lensLabel} it looked ${sample.simulatedName} (${sample.simulatedHex}). Keep scanning!",
            humanRgb = sample.humanRgb,
            simulatedRgb = sample.simulatedRgb
        )
    }

    fun summaryHeadline(hits: Int, totalRounds: Int): String = when {
        hits >= totalRounds -> "Master Color Spotter! ($hits/$totalRounds)"
        hits >= 3 -> "Sharp Eye Under Pressure ($hits/$totalRounds)"
        hits >= 1 -> "Tricky Without All Cones ($hits/$totalRounds)"
        else -> "Time's Up! ($hits/$totalRounds)"
    }
}
