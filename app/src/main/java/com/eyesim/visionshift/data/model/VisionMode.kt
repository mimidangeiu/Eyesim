package com.eyesim.visionshift.data.model

/**
 * Defines all simulated vision modes supported by EyeSim.
 */
enum class VisionMode(
    val id: String,
    val displayName: String,
    val shortFact: String,
    val infoDescription: String,
    val hasSlider: Boolean,
    val sliderMin: Float = 0f,
    val sliderMax: Float = 1f,
    val sliderDefault: Float = 0.5f,
    val sliderUnit: String = ""
) {
    NORMAL(
        id = "normal",
        displayName = "Human Eye",
        shortFact = "Standard 20/20 vision with 3 color cone cell types.",
        infoDescription = "A healthy human eye has 3 types of cone photoreceptors (red, green, and blue), distinguishing millions of hues with 20/20 visual acuity.",
        hasSlider = false
    ),
    MYOPIA(
        id = "myopia",
        displayName = "Myopia",
        shortFact = "Near objects stay sharp while distant details blur by Diopter.",
        infoDescription = "In myopia (nearsightedness), light focuses in front of the retina rather than directly on it, causing distant scenes to blur while nearby text stays clear.",
        hasSlider = true,
        sliderMin = -8.0f,
        sliderMax = -0.5f,
        sliderDefault = -3.0f,
        sliderUnit = "Diop"
    ),
    HYPEROPIA(
        id = "hyperopia",
        displayName = "Hyperopia",
        shortFact = "Distant scenes look clear while near objects turn blurry.",
        infoDescription = "In hyperopia (farsightedness), light focuses behind the retina. Near objects like books or phone screens look blurry and cause eye strain.",
        hasSlider = true,
        sliderMin = 0.5f,
        sliderMax = 6.0f,
        sliderDefault = 2.5f,
        sliderUnit = "Diop"
    ),
    DOG(
        id = "dog",
        displayName = "Dog Vision",
        shortFact = "Dogs mainly distinguish yellow and blue wavelengths.",
        infoDescription = "Dogs are dichromats with only 2 types of cone cells (blue and yellow), so red and green appear as muted yellowish or brownish-gray tones.",
        hasSlider = false
    ),
    FLY(
        id = "fly",
        displayName = "Fly Vision",
        shortFact = "Compound eye made of hexagonal ommatidia tiles.",
        infoDescription = "A fly's compound eye combines thousands of individual ommatidia lenses—giving low spatial resolution but an ultra-wide field of view and rapid motion detection.",
        hasSlider = true,
        sliderMin = 12f,
        sliderMax = 48f,
        sliderDefault = 24f,
        sliderUnit = "cells"
    ),
    EAGLE(
        id = "eagle",
        displayName = "Eagle Vision",
        shortFact = "Extreme telephoto clarity that locks onto small moving targets.",
        infoDescription = "Eagles pack several times more photoreceptors per millimeter than humans, letting them spot tiny prey from kilometers away.",
        hasSlider = true,
        sliderMin = 2.0f,
        sliderMax = 8.0f,
        sliderDefault = 3.0f,
        sliderUnit = "x"
    ),
    ASTIGMATISM(
        id = "astigmatism",
        displayName = "Astigmatism",
        shortFact = "Bright lights streak into glare flares due to uneven corneal curvature.",
        infoDescription = "With astigmatism, an irregularly curved cornea or lens prevents light from focusing cleanly at a single point, creating directional streaks and ghosting around lights.",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 5.0f,
        sliderDefault = 2.5f,
        sliderUnit = "Diop"
    ),
    HUMAN_COLORBLIND(
        id = "colorblind",
        displayName = "Color Blind",
        shortFact = "Missing or altered cone cells shift or eliminate color pairs.",
        infoDescription = "Color vision deficiency occurs when cone cells are absent or impaired: Deutan (green-blind), Protan (red-blind), Tritan (blue-yellow blind), and Achromatopsia (monochrome).",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 4.0f,
        sliderDefault = 1.0f,
        sliderUnit = ""
    ),
    GLAUCOMA(
        id = "glaucoma",
        displayName = "Glaucoma",
        shortFact = "Peripheral vision gradually narrows into tunnel vision.",
        infoDescription = "Glaucoma damages the optic nerve, causing progressive loss of peripheral side vision while central tunnel vision often remains intact until later stages.",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 5.0f,
        sliderDefault = 3.0f,
        sliderUnit = "Level"
    ),
    AMD(
        id = "amd",
        displayName = "AMD",
        shortFact = "Central vision warps or darkens while peripheral vision stays intact.",
        infoDescription = "Age-Related Macular Degeneration (AMD) damages the central macula, causing straight lines near the center to look wavy and forming a central blind spot (scotoma).",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 5.0f,
        sliderDefault = 3.0f,
        sliderUnit = "Level"
    ),
    CAT(
        id = "cat",
        displayName = "Cat Vision",
        shortFact = "Bright night amplification powered by the tapetum lucidum.",
        infoDescription = "Cats amplify dim light using their reflective tapetum lucidum layer behind the retina, trading fine daytime acuity (~20/100) and red tones for superior night vision.",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 3.5f,
        sliderDefault = 2.0f,
        sliderUnit = "x"
    ),
    SNAKE(
        id = "snake",
        displayName = "Snake Vision",
        shortFact = "Infrared heat sensing blended with low-light visual perception.",
        infoDescription = "Pit vipers and pythons detect infrared thermal radiation via facial pit organs, overlaying a heat map onto their vision to locate warm-blooded prey in darkness.",
        hasSlider = true,
        sliderMin = 1.0f,
        sliderMax = 3.0f,
        sliderDefault = 2.0f,
        sliderUnit = "x"
    );

    companion object {
        fun mvpModes(): List<VisionMode> = listOf(NORMAL, MYOPIA, DOG, FLY)

        fun allCoreModes(): List<VisionMode> = listOf(
            NORMAL,
            MYOPIA,
            HYPEROPIA,
            ASTIGMATISM,
            HUMAN_COLORBLIND,
            GLAUCOMA,
            AMD,
            DOG,
            CAT,
            FLY,
            EAGLE,
            SNAKE
        )
    }
}

enum class FlashState {
    OFF,
    ON,
    AUTO;

    fun next(): FlashState = when (this) {
        OFF -> ON
        ON -> AUTO
        AUTO -> OFF
    }
}
