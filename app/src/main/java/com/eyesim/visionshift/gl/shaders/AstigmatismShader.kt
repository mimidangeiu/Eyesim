package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates astigmatism night-glare / directional light streaking along corneal meridians
 * combined with mild anisotropic blur.
 */
class AstigmatismShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = ASTIGMATISM_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val strengthHandle: Int = uniformLocation("uStrength")

    fun drawAstigmatism(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        diopStrength: Float,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        val strength = ShaderParams.astigmatismStrength(diopStrength)

        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (strengthHandle >= 0) {
                GLES20.glUniform1f(strengthHandle, strength)
            }
        }
    }

    companion object {
        private const val ASTIGMATISM_FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uStrength;
            varying vec2 vTexCoord;

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec3 base = texture2D(uTexture, vTexCoord).rgb;

                // Primary corneal blur axis (~65 deg) + secondary diagonal glare axis (~-25 deg).
                vec2 axisA = normalize(vec2(0.42, 0.91)) * uTexelSize * (2.5 + uStrength * 9.5);
                vec2 axisB = normalize(vec2(0.91, -0.42)) * uTexelSize * (1.8 + uStrength * 6.0);

                // Anisotropic double-vision smear along axisA.
                vec3 smear = base * 0.40;
                smear += texture2D(uTexture, clamp(vTexCoord + axisA * 0.45, 0.0, 1.0)).rgb * 0.20;
                smear += texture2D(uTexture, clamp(vTexCoord - axisA * 0.45, 0.0, 1.0)).rgb * 0.20;
                smear += texture2D(uTexture, clamp(vTexCoord + axisA * 0.95, 0.0, 1.0)).rgb * 0.10;
                smear += texture2D(uTexture, clamp(vTexCoord - axisA * 0.95, 0.0, 1.0)).rgb * 0.10;

                // Bright light-source streaks (headlights, lamps, bright highlights).
                vec3 glare = vec3(0.0);
                for (int i = 1; i <= 5; i++) {
                    float f = float(i) * 0.65;
                    float weight = (1.0 - float(i) / 6.0) * (0.28 + uStrength * 0.52);

                    vec3 s1 = texture2D(uTexture, clamp(vTexCoord + axisA * f * 2.1, 0.0, 1.0)).rgb;
                    vec3 s2 = texture2D(uTexture, clamp(vTexCoord - axisA * f * 2.1, 0.0, 1.0)).rgb;
                    vec3 s3 = texture2D(uTexture, clamp(vTexCoord + axisB * f * 1.4, 0.0, 1.0)).rgb;
                    vec3 s4 = texture2D(uTexture, clamp(vTexCoord - axisB * f * 1.4, 0.0, 1.0)).rgb;

                    glare += max(s1 - vec3(0.62), vec3(0.0)) * weight;
                    glare += max(s2 - vec3(0.62), vec3(0.0)) * weight;
                    glare += max(s3 - vec3(0.66), vec3(0.0)) * weight * 0.65;
                    glare += max(s4 - vec3(0.66), vec3(0.0)) * weight * 0.65;
                }

                // Softly attenuate glare in already saturated regions to prevent harsh clipping.
                vec3 result = clamp(smear + glare * 0.65, 0.0, 1.0);
                gl_FragColor = vec4(result, 1.0);
            }
        """
    }
}
