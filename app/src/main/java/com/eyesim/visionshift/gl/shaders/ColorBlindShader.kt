package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

enum class ColorBlindVariant(val modeIndex: Int) {
    DOG(0),
    DEUTERANOPIA(1),
    PROTANOPIA(2),
    TRITANOPIA(3),
    ACHROMATOPSIA(4)
}

/**
 * Unified LMS dichromatic & monochromatic vision shader simulating:
 * 0 = Canine dichromacy (plus ~20/75 spatial softening)
 * 1 = Human Deuteranopia (green-blind)
 * 2 = Human Protanopia (red-blind)
 * 3 = Human Tritanopia (blue-yellow blind)
 * 4 = Human Achromatopsia (total color blindness / grayscale)
 */
class ColorBlindShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = DICHROMATIC_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val modeTypeHandle: Int = uniformLocation("uModeType")
    private val wideZoomHandle: Int = uniformLocation("uWideZoom")

    fun drawDichromaticVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        variant: ColorBlindVariant,
        wideZoomFactor: Float = 1.0f,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (modeTypeHandle >= 0) {
                GLES20.glUniform1i(modeTypeHandle, variant.modeIndex)
            }
            if (wideZoomHandle >= 0) {
                GLES20.glUniform1f(wideZoomHandle, wideZoomFactor.coerceIn(0.5f, 1.0f))
            }
        }
    }

    companion object {
        private val DICHROMATIC_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform int uModeType;
            uniform float uWideZoom;
            varying vec2 vTexCoord;

            $WIDE_FOV_GLSL_FN

            vec3 srgbToLinear(vec3 c) {
                return pow(max(c, vec3(0.0)), vec3(2.2));
            }

            vec3 linearToSrgb(vec3 c) {
                return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
            }

            void main() {
                vec2 sampleUv = applyWideFov(vTexCoord, uWideZoom);
                vec3 rgb;
                if (uModeType == 0) {
                    // Subtle 5-tap acuity softening for canine ~20/75 spatial resolution.
                    vec2 offset = uTexelSize * 1.35;
                    vec3 c0 = texture2D(uTexture, sampleUv).rgb;
                    vec3 c1 = texture2D(uTexture, clamp(sampleUv + vec2(-offset.x, -offset.y), 0.0, 1.0)).rgb;
                    vec3 c2 = texture2D(uTexture, clamp(sampleUv + vec2( offset.x, -offset.y), 0.0, 1.0)).rgb;
                    vec3 c3 = texture2D(uTexture, clamp(sampleUv + vec2(-offset.x,  offset.y), 0.0, 1.0)).rgb;
                    vec3 c4 = texture2D(uTexture, clamp(sampleUv + vec2( offset.x,  offset.y), 0.0, 1.0)).rgb;
                    rgb = (c0 * 2.0 + c1 + c2 + c3 + c4) / 6.0;
                } else {
                    rgb = texture2D(uTexture, sampleUv).rgb;
                }

                vec3 lin = srgbToLinear(rgb);

                if (uModeType == 4) {
                    // Achromatopsia: rod-only monochrome luminance perception.
                    float mono = dot(lin, vec3(0.2126, 0.7152, 0.0722));
                    gl_FragColor = vec4(linearToSrgb(vec3(mono)), 1.0);
                    return;
                }

                mat3 rgbToLms = mat3(
                    0.31399022, 0.15537241, 0.01775239,
                    0.63951294, 0.75789446, 0.10944209,
                    0.04649755, 0.08670142, 0.87256922
                );
                mat3 lmsToRgb = mat3(
                     5.47221206, -1.12524190,  0.02980165,
                    -4.64196010,  2.29317094, -0.19318073,
                     0.16963708, -0.16789520,  1.16364789
                );

                vec3 lms = rgbToLms * lin;
                vec3 simLms;

                if (uModeType == 0) {
                    float ml = mix(lms.y, lms.x, 0.45);
                    simLms = vec3(ml, ml, lms.z);
                } else if (uModeType == 1) {
                    float mSim = 0.951309 * lms.x + 0.048691 * lms.z;
                    simLms = vec3(lms.x, mSim, lms.z);
                } else if (uModeType == 2) {
                    float lSim = 1.051183 * lms.y - 0.051183 * lms.z;
                    simLms = vec3(lSim, lms.y, lms.z);
                } else {
                    float sSim = -0.395913 * lms.x + 1.395913 * lms.y;
                    simLms = vec3(lms.x, lms.y, max(sSim, 0.0));
                }

                vec3 simLinear = clamp(lmsToRgb * simLms, 0.0, 1.0);
                gl_FragColor = vec4(linearToSrgb(simLinear), 1.0);
            }
        """
    }
}
