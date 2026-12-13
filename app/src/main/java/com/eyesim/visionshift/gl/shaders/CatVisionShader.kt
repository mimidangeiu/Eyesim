package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates feline vision: Tapetum lucidum low-light boost, reduced red sensitivity,
 * ~20/100 daytime acuity softening, and wide-FOV edge falloff.
 */
class CatVisionShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = CAT_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val nightBoostHandle: Int = uniformLocation("uNightBoost")
    private val wideZoomHandle: Int = uniformLocation("uWideZoom")

    fun drawCatVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        nightBoost: Float,
        wideZoomFactor: Float = 1.0f,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        val boost = ShaderParams.catNightBoost(nightBoost)

        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (nightBoostHandle >= 0) {
                GLES20.glUniform1f(nightBoostHandle, boost)
            }
            if (wideZoomHandle >= 0) {
                GLES20.glUniform1f(wideZoomHandle, wideZoomFactor.coerceIn(0.5f, 1.0f))
            }
        }
    }

    companion object {
        private val CAT_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uNightBoost;
            uniform float uWideZoom;
            varying vec2 vTexCoord;

            $WIDE_FOV_GLSL_FN

            void main() {
                vec2 sampleUv = applyWideFov(vTexCoord, uWideZoom);
                // Soft ~20/100 spatial acuity sampling.
                vec2 off = uTexelSize * 1.75;
                vec3 c0 = texture2D(uTexture, sampleUv).rgb;
                vec3 c1 = texture2D(uTexture, clamp(sampleUv + vec2(-off.x, -off.y), 0.0, 1.0)).rgb;
                vec3 c2 = texture2D(uTexture, clamp(sampleUv + vec2( off.x, -off.y), 0.0, 1.0)).rgb;
                vec3 c3 = texture2D(uTexture, clamp(sampleUv + vec2(-off.x,  off.y), 0.0, 1.0)).rgb;
                vec3 c4 = texture2D(uTexture, clamp(sampleUv + vec2( off.x,  off.y), 0.0, 1.0)).rgb;
                vec3 rgb = (c0 * 2.0 + c1 + c2 + c3 + c4) / 6.0;

                // Tapetum lucidum low-light shadow lift with highlight compression.
                vec3 boosted = (rgb * uNightBoost) / (vec3(1.0) + rgb * (uNightBoost - 1.0) * 0.85);
                boosted = clamp(boosted, 0.0, 1.0);

                // Feline color perception: muted reds, clear blues and pale green-yellows.
                float rMuted = boosted.r * 0.30 + boosted.g * 0.55 + boosted.b * 0.15;
                float gCat = boosted.r * 0.22 + boosted.g * 0.68 + boosted.b * 0.10;
                float bCat = boosted.r * 0.04 + boosted.g * 0.14 + boosted.b * 0.82;
                vec3 catColor = vec3(rMuted, gCat, bCat);

                // Subtle cool-silver night-vision sheen + gentle peripheral vignette.
                float dist = distance(vTexCoord, vec2(0.5));
                float vignette = 1.0 - smoothstep(0.45, 0.85, dist) * 0.22;
                gl_FragColor = vec4(clamp(catColor * vignette, 0.0, 1.0), 1.0);
            }
        """
    }
}
