package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Dual Kawase Blur pyramid + optical refractive blend for Myopia (far blur) & Hyperopia (near blur).
 */
class BlurShader {

    private val downsampleProgram = ShaderProgram(
        vertexShaderSource = ShaderProgram.DEFAULT_VERTEX_SHADER,
        fragmentShaderSource = KAWASE_DOWNSAMPLE_FRAGMENT,
        textureTarget = GLES20.GL_TEXTURE_2D
    )

    private val upsampleProgram = ShaderProgram(
        vertexShaderSource = ShaderProgram.DEFAULT_VERTEX_SHADER,
        fragmentShaderSource = KAWASE_UPSAMPLE_FRAGMENT,
        textureTarget = GLES20.GL_TEXTURE_2D
    )

    private val refractiveBlendProgram = ShaderProgram(
        vertexShaderSource = ShaderProgram.DEFAULT_VERTEX_SHADER,
        fragmentShaderSource = REFRACTIVE_BLEND_FRAGMENT,
        textureTarget = GLES20.GL_TEXTURE_2D
    )

    private val downHalfPixelHandle = downsampleProgram.uniformLocation("uHalfPixel")
    private val upHalfPixelHandle = upsampleProgram.uniformLocation("uHalfPixel")
    private val sharpTexHandle = refractiveBlendProgram.uniformLocation("uSharpTexture")
    private val isHyperopiaHandle = refractiveBlendProgram.uniformLocation("uIsHyperopia")
    private val strengthHandle = refractiveBlendProgram.uniformLocation("uStrength")

    private var pyramidFbos: Array<GlUtil.FramebufferTarget?> = arrayOfNulls(LEVELS)
    private var outputFbo: GlUtil.FramebufferTarget? = null
    private var allocatedWidth: Int = 0
    private var allocatedHeight: Int = 0

    /**
     * Renders a Dual Kawase blurred version of [sourceTextureId] into an internal 2D FBO
     * and returns its texture ID.
     */
    fun renderBlurToTexture(
        sourceTextureId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        blurStrength: Float,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer
    ): Int {
        val strength = blurStrength.coerceIn(0f, 1f)
        if (strength <= 0.001f) {
            return sourceTextureId
        }

        ensureFbos(sourceWidth, sourceHeight)
        val levels = pyramidFbos
        val outTarget = outputFbo ?: return sourceTextureId

        val activePasses = when {
            strength < 0.25f -> 1
            strength < 0.60f -> 2
            else -> 3
        }
        val offsetScale = 0.55f + strength * 2.15f

        var currentTex = sourceTextureId
        var currentW = sourceWidth
        var currentH = sourceHeight

        for (i in 0 until activePasses) {
            val target = levels[i] ?: continue
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fboId)
            GLES20.glViewport(0, 0, target.width, target.height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            val hx = (0.5f / currentW.coerceAtLeast(1)) * offsetScale
            val hy = (0.5f / currentH.coerceAtLeast(1)) * offsetScale
            downsampleProgram.draw(
                textureId = currentTex,
                vertexBuffer = vertexBuffer,
                texCoordBuffer = texCoordBuffer
            ) {
                if (downHalfPixelHandle >= 0) {
                    GLES20.glUniform2f(downHalfPixelHandle, hx, hy)
                }
            }
            currentTex = target.textureId
            currentW = target.width
            currentH = target.height
        }

        for (i in activePasses - 1 downTo 1) {
            val target = levels[i - 1] ?: continue
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fboId)
            GLES20.glViewport(0, 0, target.width, target.height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            val hx = (0.5f / currentW.coerceAtLeast(1)) * offsetScale
            val hy = (0.5f / currentH.coerceAtLeast(1)) * offsetScale
            upsampleProgram.draw(
                textureId = currentTex,
                vertexBuffer = vertexBuffer,
                texCoordBuffer = texCoordBuffer
            ) {
                if (upHalfPixelHandle >= 0) {
                    GLES20.glUniform2f(upHalfPixelHandle, hx, hy)
                }
            }
            currentTex = target.textureId
            currentW = target.width
            currentH = target.height
        }

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outTarget.fboId)
        GLES20.glViewport(0, 0, outTarget.width, outTarget.height)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val hx = (0.5f / currentW.coerceAtLeast(1)) * offsetScale
        val hy = (0.5f / currentH.coerceAtLeast(1)) * offsetScale
        upsampleProgram.draw(
            textureId = currentTex,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer
        ) {
            if (upHalfPixelHandle >= 0) {
                GLES20.glUniform2f(upHalfPixelHandle, hx, hy)
            }
        }

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return outTarget.textureId
    }

    /**
     * Composites sharp and blurred textures to distinguish Myopia (far blur) vs Hyperopia (near blur).
     */
    fun drawRefractiveComposite(
        sharpTextureId: Int,
        blurredTextureId: Int,
        isHyperopia: Boolean,
        blurStrength: Float,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray
    ) {
        refractiveBlendProgram.draw(
            textureId = blurredTextureId,
            vertexBuffer = vertexBuffer,
            texCoordBuffer = texCoordBuffer,
            mvpMatrix = mvpMatrix
        ) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sharpTextureId)
            if (sharpTexHandle >= 0) {
                GLES20.glUniform1i(sharpTexHandle, 1)
            }
            if (isHyperopiaHandle >= 0) {
                GLES20.glUniform1f(isHyperopiaHandle, if (isHyperopia) 1.0f else 0.0f)
            }
            if (strengthHandle >= 0) {
                GLES20.glUniform1f(strengthHandle, blurStrength.coerceIn(0f, 1f))
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    fun invalidateFbos() {
        pyramidFbos.forEach { it?.release() }
        pyramidFbos = arrayOfNulls(LEVELS)
        outputFbo?.release()
        outputFbo = null
        allocatedWidth = 0
        allocatedHeight = 0
    }

    fun release() {
        invalidateFbos()
        downsampleProgram.release()
        upsampleProgram.release()
        refractiveBlendProgram.release()
    }

    private fun ensureFbos(width: Int, height: Int) {
        val w = width.coerceAtLeast(16)
        val h = height.coerceAtLeast(16)
        if (allocatedWidth == w && allocatedHeight == h && outputFbo != null) {
            return
        }
        pyramidFbos.forEach { it?.release() }
        outputFbo?.release()

        outputFbo = GlUtil.createFramebufferTarget(w, h)
        var levelW = w
        var levelH = h
        for (i in 0 until LEVELS) {
            levelW = (levelW / 2).coerceAtLeast(8)
            levelH = (levelH / 2).coerceAtLeast(8)
            pyramidFbos[i] = GlUtil.createFramebufferTarget(levelW, levelH)
        }
        allocatedWidth = w
        allocatedHeight = h
    }

    companion object {
        private const val LEVELS = 3

        private const val KAWASE_DOWNSAMPLE_FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uHalfPixel;
            varying vec2 vTexCoord;

            void main() {
                vec4 sum = texture2D(uTexture, vTexCoord) * 4.0;
                sum += texture2D(uTexture, vTexCoord - uHalfPixel);
                sum += texture2D(uTexture, vTexCoord + uHalfPixel);
                sum += texture2D(uTexture, vTexCoord + vec2(uHalfPixel.x, -uHalfPixel.y));
                sum += texture2D(uTexture, vTexCoord - vec2(uHalfPixel.x, -uHalfPixel.y));
                gl_FragColor = sum / 8.0;
            }
        """

        private const val KAWASE_UPSAMPLE_FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uHalfPixel;
            varying vec2 vTexCoord;

            void main() {
                vec4 sum = texture2D(uTexture, vTexCoord + vec2(-uHalfPixel.x * 2.0, 0.0));
                sum += texture2D(uTexture, vTexCoord + vec2(-uHalfPixel.x, uHalfPixel.y)) * 2.0;
                sum += texture2D(uTexture, vTexCoord + vec2(0.0, uHalfPixel.y * 2.0));
                sum += texture2D(uTexture, vTexCoord + vec2(uHalfPixel.x, uHalfPixel.y)) * 2.0;
                sum += texture2D(uTexture, vTexCoord + vec2(uHalfPixel.x * 2.0, 0.0));
                sum += texture2D(uTexture, vTexCoord + vec2(uHalfPixel.x, -uHalfPixel.y)) * 2.0;
                sum += texture2D(uTexture, vTexCoord + vec2(0.0, -uHalfPixel.y * 2.0));
                sum += texture2D(uTexture, vTexCoord + vec2(-uHalfPixel.x, -uHalfPixel.y)) * 2.0;
                gl_FragColor = sum / 12.0;
            }
        """

        // Optical focus zone blending:
        // - Myopia: lower foreground stays partially sharper at mild diop; distant upper plane blurs strongly.
        // - Hyperopia: central/lower near reading zone blurs strongly; distant upper background stays clearer.
        private const val REFRACTIVE_BLEND_FRAGMENT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform sampler2D uSharpTexture;
            uniform float uIsHyperopia;
            uniform float uStrength;
            varying vec2 vTexCoord;

            void main() {
                vec4 blurred = texture2D(uTexture, vTexCoord);
                vec4 sharp = texture2D(uSharpTexture, vTexCoord);

                float mask;
                if (uIsHyperopia > 0.5) {
                    // Near reading center/bottom zone blurs strongly; upper distance stays clearer.
                    float centerDist = distance(vTexCoord, vec2(0.5, 0.42));
                    float nearZone = 1.0 - smoothstep(0.18, 0.72, centerDist);
                    float lowerBias = 1.0 - smoothstep(0.25, 0.85, vTexCoord.y);
                    float hyperMask = clamp(max(nearZone, lowerBias * 0.85), 0.28, 1.0);
                    mask = mix(hyperMask * 0.7, 1.0, uStrength * 0.45);
                } else {
                    // Myopia: distant upper background blurs faster; near lower foreground keeps slight clarity at low diop.
                    float farMask = smoothstep(0.05, 0.65, vTexCoord.y);
                    float baseBlur = mix(0.45, 1.0, uStrength);
                    mask = clamp(mix(baseBlur * 0.55, 1.0, farMask), 0.0, 1.0);
                }

                gl_FragColor = mix(sharp, blurred, mask);
            }
        """
    }
}
