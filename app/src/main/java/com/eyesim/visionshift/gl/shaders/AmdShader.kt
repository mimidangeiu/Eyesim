package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates Age-Related Macular Degeneration (AMD):
 * central wavy distortion (metamorphopsia) + central scotoma blur/blind spot while periphery stays clear.
 */
class AmdShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = AMD_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val severityHandle: Int = uniformLocation("uSeverity")
    private val aspectRatioHandle: Int = uniformLocation("uAspectRatio")

    fun drawAmdVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        level: Float,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val texelW = 1.0f / sourceWidth.coerceAtLeast(1)
        val texelH = 1.0f / sourceHeight.coerceAtLeast(1)
        val aspect = sourceWidth.coerceAtLeast(1).toFloat() / sourceHeight.coerceAtLeast(1).toFloat()
        val severity = ShaderParams.amdScotomaSeverity(level)

        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (texelSizeHandle >= 0) {
                GLES20.glUniform2f(texelSizeHandle, texelW, texelH)
            }
            if (severityHandle >= 0) {
                GLES20.glUniform1f(severityHandle, severity)
            }
            if (aspectRatioHandle >= 0) {
                GLES20.glUniform1f(aspectRatioHandle, aspect)
            }
        }
    }

    companion object {
        private const val AMD_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uSeverity;
            uniform float uAspectRatio;
            varying vec2 vTexCoord;

            void main() {
                float safeAspect = clamp(uAspectRatio, 0.45, 2.2);
                vec2 delta = vTexCoord - vec2(0.5);
                vec2 metricDelta = vec2(delta.x * safeAspect, delta.y);
                float edgeRef = 0.5 * min(safeAspect, 1.0);
                float dist = length(metricDelta) / edgeRef;

                // Subtle macular metamorphopsia (wavy straight lines around center).
                float warpRadius = mix(0.28, 0.62, uSeverity);
                float warpMask = 1.0 - smoothstep(0.05, warpRadius, dist);
                vec2 wave = vec2(
                    sin(vTexCoord.y * 42.0),
                    cos(vTexCoord.x * 42.0)
                ) * (0.004 + uSeverity * 0.014) * warpMask;
                vec2 warpedUv = clamp(vTexCoord + wave, 0.0, 1.0);

                // Central blur and macular scotoma darkening at the fovea.
                float blurRadius = mix(0.22, 0.58, uSeverity);
                float macularMask = 1.0 - smoothstep(0.08, blurRadius, dist);
                vec2 blurOff = uTexelSize * (1.5 + macularMask * (4.0 + uSeverity * 6.0));
                vec3 sharp = texture2D(uTexture, warpedUv).rgb;
                vec3 c1 = texture2D(uTexture, clamp(warpedUv + vec2( blurOff.x,  blurOff.y), 0.0, 1.0)).rgb;
                vec3 c2 = texture2D(uTexture, clamp(warpedUv + vec2(-blurOff.x,  blurOff.y), 0.0, 1.0)).rgb;
                vec3 c3 = texture2D(uTexture, clamp(warpedUv + vec2( blurOff.x, -blurOff.y), 0.0, 1.0)).rgb;
                vec3 c4 = texture2D(uTexture, clamp(warpedUv + vec2(-blurOff.x, -blurOff.y), 0.0, 1.0)).rgb;
                vec3 blurred = (sharp + c1 + c2 + c3 + c4) * 0.2;

                vec3 combined = mix(sharp, blurred, macularMask);
                float luma = dot(combined, vec3(0.299, 0.587, 0.114));
                combined = mix(combined, vec3(luma * 0.72), macularMask * 0.6);

                float scotomaCoreRadius = mix(0.08, 0.34, uSeverity);
                float scotomaMask = 1.0 - smoothstep(scotomaCoreRadius * 0.35, scotomaCoreRadius, dist);
                vec3 scotomaPatch = vec3(0.14, 0.15, 0.17);
                vec3 finalColor = mix(combined, scotomaPatch, scotomaMask * (0.45 + 0.50 * uSeverity));

                gl_FragColor = vec4(clamp(finalColor, 0.0, 1.0), 1.0);
            }
        """
    }
}
