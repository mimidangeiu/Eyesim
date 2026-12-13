package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates Glaucoma peripheral vision loss (Tunnel Vision) with progressive radial blur and darkening.
 */
class GlaucomaShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = GLAUCOMA_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val texelSizeHandle: Int = uniformLocation("uTexelSize")
    private val severityHandle: Int = uniformLocation("uSeverity")
    private val aspectRatioHandle: Int = uniformLocation("uAspectRatio")

    fun drawGlaucomaVision(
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
        val severity = ShaderParams.glaucomaTunnelSeverity(level)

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
        private const val GLAUCOMA_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uTexelSize;
            uniform float uSeverity;
            uniform float uAspectRatio;
            varying vec2 vTexCoord;

            void main() {
                float safeAspect = clamp(uAspectRatio, 0.45, 2.2);
                vec2 delta = vTexCoord - vec2(0.5);
                delta.x *= safeAspect;
                float edgeRef = 0.5 * min(safeAspect, 1.0);
                float dist = length(delta) / edgeRef;

                float innerRadius = mix(0.68, 0.24, uSeverity);
                float outerRadius = mix(1.18, 0.56, uSeverity);
                float loss = smoothstep(innerRadius, outerRadius, dist);

                vec3 sharp = texture2D(uTexture, vTexCoord).rgb;

                // Mild blur near the transition rim of the scotoma.
                vec2 blurOff = uTexelSize * (2.0 + loss * 6.0);
                vec3 rimBlur = sharp * 0.2;
                rimBlur += texture2D(uTexture, clamp(vTexCoord + vec2( blurOff.x,  blurOff.y), 0.0, 1.0)).rgb * 0.2;
                rimBlur += texture2D(uTexture, clamp(vTexCoord + vec2(-blurOff.x,  blurOff.y), 0.0, 1.0)).rgb * 0.2;
                rimBlur += texture2D(uTexture, clamp(vTexCoord + vec2( blurOff.x, -blurOff.y), 0.0, 1.0)).rgb * 0.2;
                rimBlur += texture2D(uTexture, clamp(vTexCoord + vec2(-blurOff.x, -blurOff.y), 0.0, 1.0)).rgb * 0.2;

                vec3 mixed = mix(sharp, rimBlur, smoothstep(0.0, 0.6, loss));
                float visibility = 1.0 - smoothstep(0.25, 1.0, loss) * 0.96;

                gl_FragColor = vec4(mixed * visibility, 1.0);
            }
        """
    }
}
