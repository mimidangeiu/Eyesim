package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates eagle hyper-acuity vision: digital zoom crop fallback + Unsharp Mask edge sharpening + clarity contrast.
 */
class SharpenShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = EAGLE_SHARPEN_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val digitalZoomHandle: Int = uniformLocation("uDigitalZoom")
    private val sharpenStrengthHandle: Int = uniformLocation("uSharpenStrength")

    fun drawEagleVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        digitalZoom: Float,
        sharpenStrength: Float = 1.35f,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        val zoom = digitalZoom.coerceIn(1.0f, 8.0f)

        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (digitalZoomHandle >= 0) {
                GLES20.glUniform1f(digitalZoomHandle, zoom)
            }
            if (sharpenStrengthHandle >= 0) {
                GLES20.glUniform1f(sharpenStrengthHandle, sharpenStrength)
            }
        }
    }

    companion object {
        private const val EAGLE_SHARPEN_FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uDigitalZoom;
            uniform float uSharpenStrength;
            varying vec2 vTexCoord;

            void main() {
                vec2 uv = (vTexCoord - vec2(0.5)) / max(uDigitalZoom, 1.0) + vec2(0.5);
                uv = clamp(uv, 0.0, 1.0);

                vec2 step = uTexelSize / max(uDigitalZoom * 0.5, 1.0);
                vec3 center = texture2D(uTexture, uv).rgb;
                vec3 n = texture2D(uTexture, clamp(uv + vec2(0.0, step.y), 0.0, 1.0)).rgb;
                vec3 s = texture2D(uTexture, clamp(uv - vec2(0.0, step.y), 0.0, 1.0)).rgb;
                vec3 e = texture2D(uTexture, clamp(uv + vec2(step.x, 0.0), 0.0, 1.0)).rgb;
                vec3 w = texture2D(uTexture, clamp(uv - vec2(step.x, 0.0), 0.0, 1.0)).rgb;

                // Unsharp Mask: enhance fine edge detail for eagle foveal acuity.
                vec3 blurAvg = (n + s + e + w) * 0.25;
                vec3 detail = center - blurAvg;
                vec3 sharpened = clamp(center + detail * uSharpenStrength, 0.0, 1.0);

                // Subtle micro-contrast & daylight clarity boost.
                sharpened = clamp((sharpened - 0.5) * 1.12 + 0.5, 0.0, 1.0);
                sharpened *= vec3(1.03, 1.02, 0.97);

                gl_FragColor = vec4(clamp(sharpened, 0.0, 1.0), 1.0);
            }
        """
    }
}
