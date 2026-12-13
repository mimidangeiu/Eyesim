package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates a pit-viper's infrared pit-organ heat-map overlay using an Ironbow thermal palette.
 */
class SnakeThermalShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = SNAKE_THERMAL_FRAGMENT,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val sensitivityHandle: Int = uniformLocation("uSensitivity")

    fun drawSnakeVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        sensitivity: Float,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        val sens = ShaderParams.snakeThermalSensitivity(sensitivity)

        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (sensitivityHandle >= 0) {
                GLES20.glUniform1f(sensitivityHandle, sens)
            }
        }
    }

    companion object {
        private const val SNAKE_THERMAL_FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uSensitivity;
            varying vec2 vTexCoord;

            float heatSignal(vec3 rgb) {
                // Warm hues (red/orange/skin tones) + luminance contribute strongly to thermal proxy.
                float lum = dot(rgb, vec3(0.299, 0.587, 0.114));
                float warmth = max(rgb.r - rgb.b * 0.45, 0.0) * 0.38;
                return clamp(lum * 0.80 + warmth, 0.0, 1.0);
            }

            vec3 ironbowPalette(float t) {
                vec3 c0 = vec3(0.06, 0.02, 0.22); // Deep cold indigo
                vec3 c1 = vec3(0.45, 0.06, 0.50); // Purple
                vec3 c2 = vec3(0.88, 0.24, 0.12); // Warm crimson-orange
                vec3 c3 = vec3(0.98, 0.78, 0.15); // Hot yellow
                vec3 c4 = vec3(1.00, 0.99, 0.88); // White-hot

                if (t < 0.25) return mix(c0, c1, t / 0.25);
                if (t < 0.55) return mix(c1, c2, (t - 0.25) / 0.30);
                if (t < 0.82) return mix(c2, c3, (t - 0.55) / 0.27);
                return mix(c3, c4, (t - 0.82) / 0.18);
            }

            void main() {
                vec2 off = uTexelSize * 2.5;
                float h0 = heatSignal(texture2D(uTexture, vTexCoord).rgb);
                float h1 = heatSignal(texture2D(uTexture, clamp(vTexCoord + vec2( off.x, 0.0), 0.0, 1.0)).rgb);
                float h2 = heatSignal(texture2D(uTexture, clamp(vTexCoord + vec2(-off.x, 0.0), 0.0, 1.0)).rgb);
                float h3 = heatSignal(texture2D(uTexture, clamp(vTexCoord + vec2(0.0,  off.y), 0.0, 1.0)).rgb);
                float h4 = heatSignal(texture2D(uTexture, clamp(vTexCoord + vec2(0.0, -off.y), 0.0, 1.0)).rgb);

                float avgHeat = h0 * 0.44 + (h1 + h2 + h3 + h4) * 0.14;
                float scaled = clamp((avgHeat - 0.5) * uSensitivity + 0.5, 0.0, 1.0);

                gl_FragColor = vec4(ironbowPalette(scaled), 1.0);
            }
        """
    }
}
