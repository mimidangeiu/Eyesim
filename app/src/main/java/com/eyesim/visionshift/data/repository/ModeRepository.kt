package com.eyesim.visionshift.data.repository

import com.eyesim.visionshift.data.model.VisionMode

data class VisionMetrics(
    val acuityScore: Int,
    val acuityLabel: String,
    val colorScore: Int,
    val colorLabel: String,
    val fovScore: Int,
    val fovLabel: String,
    val nightScore: Int,
    val nightLabel: String
)

data class VisionPreset(
    val label: String,
    val value: Float
)

data class ModeEducationalInfo(
    val mode: VisionMode,
    val scientificMechanism: String,
    val funFact: String,
    val comparisonWithHuman: String,
    val metrics: VisionMetrics
)

/**
 * Provides structured educational details, visual metrics, and real-world presets for each mode.
 */
object ModeRepository {

    fun getCoreModes(): List<VisionMode> = VisionMode.allCoreModes()

    fun getPresets(mode: VisionMode): List<VisionPreset> = when (mode) {
        VisionMode.MYOPIA -> listOf(
            VisionPreset("Mild -1.5D", -1.5f),
            VisionPreset("Classroom -4.5D", -4.5f),
            VisionPreset("High -7.5D", -7.5f)
        )
        VisionMode.HYPEROPIA -> listOf(
            VisionPreset("Mild +1.5D", 1.5f),
            VisionPreset("Reading +3.0D", 3.0f),
            VisionPreset("High +5.5D", 5.5f)
        )
        VisionMode.ASTIGMATISM -> listOf(
            VisionPreset("Mild 1.5D", 1.5f),
            VisionPreset("Night Glare 3.5D", 3.5f),
            VisionPreset("Severe 5.0D", 5.0f)
        )
        VisionMode.HUMAN_COLORBLIND -> listOf(
            VisionPreset("Deutan", 1f),
            VisionPreset("Protan", 2f),
            VisionPreset("Tritan", 3f),
            VisionPreset("Monochrome", 4f)
        )
        VisionMode.GLAUCOMA -> listOf(
            VisionPreset("Early (Lv 2)", 2f),
            VisionPreset("Moderate (Lv 3)", 3f),
            VisionPreset("Severe (Lv 5)", 5f)
        )
        VisionMode.AMD -> listOf(
            VisionPreset("Early (Lv 1)", 1f),
            VisionPreset("Distortion (Lv 3)", 3f),
            VisionPreset("Scotoma (Lv 5)", 5f)
        )
        VisionMode.CAT -> listOf(
            VisionPreset("Dusk 1.5x", 1.5f),
            VisionPreset("Night 3.0x", 3.0f)
        )
        VisionMode.FLY -> listOf(
            VisionPreset("Coarse (16)", 16f),
            VisionPreset("Medium (26)", 26f),
            VisionPreset("Dense (42)", 42f)
        )
        VisionMode.EAGLE -> listOf(
            VisionPreset("Scout 3.0x", 3.0f),
            VisionPreset("Hunt 6.5x", 6.5f)
        )
        VisionMode.SNAKE -> listOf(
            VisionPreset("Standard 2.0x", 2.0f),
            VisionPreset("High Heat 3.0x", 3.0f)
        )
        VisionMode.NORMAL, VisionMode.DOG -> emptyList()
    }

    fun getEducationalInfo(mode: VisionMode): ModeEducationalInfo = when (mode) {
        VisionMode.NORMAL -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "The human macula packs 6–7 million cone cells tightly in the fovea, giving crisp detail resolution right at the center of gaze.",
            comparisonWithHuman = "Baseline: 20/20 acuity • 3 color channels (RGB) • ~180° horizontal FOV.",
            metrics = VisionMetrics(70, "20/20", 100, "3 channels (RGB)", 55, "~180°", 35, "Moderate")
        )
        VisionMode.MYOPIA -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "With high myopia above -6.0 Diopters, objects farther than ~16 cm from the eye begin losing sharp focus.",
            comparisonWithHuman = "Close-up vision stays crisp while distant objects blur progressively with negative Diopters.",
            metrics = VisionMetrics(35, "Far blur", 100, "3 channels (RGB)", 55, "~180°", 30, "Slightly reduced")
        )
        VisionMode.HYPEROPIA -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Young farsighted eyes often strain their ciliary muscles continuously to focus nearby, leading to headaches during prolonged reading.",
            comparisonWithHuman = "Distant scenes feel comfortable while close reading and phone screens turn blurry.",
            metrics = VisionMetrics(45, "Near blur", 100, "3 channels (RGB)", 55, "~180°", 35, "Moderate")
        )
        VisionMode.ASTIGMATISM -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Over 30% of eyeglass prescriptions include astigmatism correction, most noticeable when oncoming headlights streak at night.",
            comparisonWithHuman = "Light fails to converge at a single focal point, stretching bright lights into linear flares.",
            metrics = VisionMetrics(45, "Light streaks", 100, "3 channels (RGB)", 55, "~180°", 20, "Night glare")
        )
        VisionMode.HUMAN_COLORBLIND -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Roughly 8% of men and 0.5% of women experience red-green color deficiency, whereas total Achromatopsia affects only ~1 in 30,000 people.",
            comparisonWithHuman = "4 modes: 1 = Deutan (green) • 2 = Protan (red) • 3 = Tritan (blue) • 4 = Achromat (B&W).",
            metrics = VisionMetrics(68, "20/20", 35, "1–2 channels", 55, "~180°", 35, "Moderate")
        )
        VisionMode.GLAUCOMA -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Glaucoma is often called the \"silent thief of sight\" because central vision stays clear early on while peripheral vision quietly shrinks.",
            comparisonWithHuman = "Side vision fades progressively, leaving a narrow central tunnel view.",
            metrics = VisionMetrics(55, "Central only", 100, "3 channels (RGB)", 18, "Tunnel FOV", 20, "Reduced")
        )
        VisionMode.AMD -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Eye doctors use an Amsler grid to screen for AMD: if straight grid lines near the center dot appear wavy, it may signal macular changes.",
            comparisonWithHuman = "Opposite of Glaucoma: peripheral vision stays clear while the center distorts and darkens.",
            metrics = VisionMetrics(25, "Central blind spot", 45, "Faded center", 88, "Clear periphery", 30, "Reduced center")
        )
        VisionMode.DOG -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Dogs possess a reflective Tapetum lucidum membrane behind the retina, boosting low-light sensitivity ~4–5x beyond humans.",
            comparisonWithHuman = "~20/75 acuity • 2 color channels (Yellow & Blue) • Superior motion sensitivity.",
            metrics = VisionMetrics(35, "~20/75", 50, "2 channels (Y/B)", 75, "~240°", 80, "High (5x)")
        )
        VisionMode.CAT -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "That eerie glow in a cat's eyes in the dark comes from light bouncing back through the Tapetum lucidum for a second chance at photon capture.",
            comparisonWithHuman = "~6x brighter night vision • ~20/100 daytime acuity • Weak red discrimination.",
            metrics = VisionMetrics(28, "~20/100", 45, "2 channels (Low red)", 65, "~200°", 95, "Ultra bright (6x)")
        )
        VisionMode.FLY -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Flies process visual updates ~4x faster than humans (~250 Hz), making a swatting hand look almost like slow motion to them.",
            comparisonWithHuman = "Nearly 360° field of view • Coarse hexagonal mosaic resolution • Ultra-fast flicker fusion.",
            metrics = VisionMetrics(12, "Coarse mosaic", 75, "UV+ multi-band", 100, "~360°", 30, "Moderate")
        )
        VisionMode.EAGLE -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "An eagle's retina packs ~1 million photoreceptors per mm² (~5x human density) and features two foveae for simultaneous forward and side scanning.",
            comparisonWithHuman = "~20/4 to 20/5 hyper-acuity • Spots tiny prey from 2–3 km away.",
            metrics = VisionMetrics(100, "20/4 (Ultra-sharp)", 100, "4 channels (UV+)", 85, "~300°", 30, "Daylight")
        )
        VisionMode.SNAKE -> ModeEducationalInfo(
            mode = mode,
            scientificMechanism = mode.infoDescription,
            funFact = "Pit vipers and pythons can sense temperature shifts as tiny as 0.003°C in under a millisecond using their facial infrared pit organs.",
            comparisonWithHuman = "Overlays thermal infrared heat signatures onto dim visible light.",
            metrics = VisionMetrics(30, "Low spatial", 60, "Thermal IR", 50, "~150°", 92, "Heat-guided")
        )
    }
}
