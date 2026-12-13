package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Simulates a fly's compound eye (ommatidia) using axial hexagonal tessellation in GLSL.
 */
class MosaicShader : ShaderProgram(
    vertexShaderSource = DEFAULT_VERTEX_SHADER,
    fragmentShaderSource = FLY_MOSAIC_FRAGMENT_SHADER,
    textureTarget = GLES20.GL_TEXTURE_2D
) {
    private val gridDensityHandle: Int = GLES20.glGetUniformLocation(programId, "uGridDensity")
    private val aspectRatioHandle: Int = GLES20.glGetUniformLocation(programId, "uAspectRatio")
    private val wideZoomHandle: Int = uniformLocation("uWideZoom")

    fun drawFlyVision(
        textureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        gridDensity: Float,
        wideZoomFactor: Float = 1.0f,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        val aspect = sourceWidth.coerceAtLeast(1).toFloat() / sourceHeight.coerceAtLeast(1).toFloat()
        val density = ShaderParams.flyGridDensity(gridDensity)
        draw(
            textureId = textureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            if (gridDensityHandle >= 0) {
                GLES20.glUniform1f(gridDensityHandle, density)
            }
            if (aspectRatioHandle >= 0) {
                GLES20.glUniform1f(aspectRatioHandle, aspect)
            }
            if (wideZoomHandle >= 0) {
                GLES20.glUniform1f(wideZoomHandle, wideZoomFactor.coerceIn(0.5f, 1.0f))
            }
        }
    }

    companion object {
        private val FLY_MOSAIC_FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexture;
            uniform float uGridDensity;
            uniform float uAspectRatio;
            uniform float uWideZoom;
            varying vec2 vTexCoord;

            $WIDE_FOV_GLSL_FN

            // Converts 2D point in scaled space into nearest hexagonal cell center (axial/cube rounding).
            vec2 nearestHexCenter(vec2 p) {
                const vec2 s = vec2(1.0, 1.7320508);
                vec2 h = s * 0.5;
                vec2 a = mod(p, s) - h;
                vec2 b = mod(p - h, s) - h;
                return dot(a, a) < dot(b, b) ? (p - a) : (p - b);
            }

            float hexEdgeDistance(vec2 p) {
                vec2 q = abs(p);
                return max(q.x * 0.8660254 + q.y * 0.5, q.y) * 2.0;
            }

            void main() {
                vec2 scale = vec2(uGridDensity, uGridDensity / max(uAspectRatio, 0.1));
                vec2 scaledUv = applyWideFov(vTexCoord, uWideZoom) * scale;

                vec2 centerScaled = nearestHexCenter(scaledUv);
                vec2 localOffset = scaledUv - centerScaled;
                vec2 centerUv = clamp(centerScaled / scale, 0.0, 1.0);

                // Slight convex ommatidium lens sampling inside each facet.
                vec2 lensSampleUv = clamp(centerUv + (localOffset / scale) * 0.26, 0.0, 1.0);
                vec3 color = texture2D(uTexture, lensSampleUv).rgb;

                // Subtle dark facet border between compound-eye lenses.
                float edge = hexEdgeDistance(localOffset);
                float borderMask = 1.0 - smoothstep(0.78, 1.02, edge) * 0.65;

                gl_FragColor = vec4(color * borderMask, 1.0);
            }
        """
    }
}
