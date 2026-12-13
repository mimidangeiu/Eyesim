package com.eyesim.visionshift.gl.shaders

import android.opengl.GLES11Ext
import android.opengl.GLES20
import java.nio.FloatBuffer

/**
 * Base OpenGL ES 2.0 shader wrapper for rendering full-screen textured quads.
 */
open class ShaderProgram(
    vertexShaderSource: String,
    fragmentShaderSource: String,
    private val textureTarget: Int = GLES20.GL_TEXTURE_2D
) {
    protected val programId: Int = GlUtil.createProgram(vertexShaderSource, fragmentShaderSource)
    private val positionHandle: Int = GLES20.glGetAttribLocation(programId, "aPosition")
    private val texCoordHandle: Int = GLES20.glGetAttribLocation(programId, "aTexCoord")
    private val mvpMatrixHandle: Int = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
    private val texMatrixHandle: Int = GLES20.glGetUniformLocation(programId, "uTexMatrix")
    private val textureHandle: Int = GLES20.glGetUniformLocation(programId, "uTexture")

    fun uniformLocation(name: String): Int = GLES20.glGetUniformLocation(programId, name)

    fun draw(
        textureId: Int,
        vertexBuffer: FloatBuffer,
        texCoordBuffer: FloatBuffer,
        mvpMatrix: FloatArray = GlUtil.IDENTITY_MATRIX,
        texMatrix: FloatArray = GlUtil.IDENTITY_MATRIX,
        onBindUniforms: () -> Unit = {}
    ) {
        GLES20.glUseProgram(programId)

        if (mvpMatrixHandle >= 0) {
            GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)
        }
        if (texMatrixHandle >= 0) {
            GLES20.glUniformMatrix4fv(texMatrixHandle, 1, false, texMatrix, 0)
        }

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(textureTarget, textureId)
        if (textureHandle >= 0) {
            GLES20.glUniform1i(textureHandle, 0)
        }

        onBindUniforms()

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        texCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(texCoordHandle)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(positionHandle)
        GLES20.glDisableVertexAttribArray(texCoordHandle)
        GLES20.glBindTexture(textureTarget, 0)
        GLES20.glUseProgram(0)
    }

    open fun release() {
        GLES20.glDeleteProgram(programId)
    }

    companion object {
        const val WIDE_FOV_GLSL_FN = """
            vec2 applyWideFov(vec2 uv, float wideZoom) {
                if (wideZoom >= 0.995) return uv;
                float k = clamp(1.0 - wideZoom, 0.0, 0.45) * 0.48;
                vec2 p = uv - vec2(0.5);
                float r2 = dot(p, p) * 2.0;
                return clamp(vec2(0.5) + p * (1.0 - k * (1.0 - r2)), 0.0, 1.0);
            }
        """

        const val DEFAULT_VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """

        const val OES_FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            varying vec2 vTexCoord;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """

        const val PASS_THROUGH_2D_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            varying vec2 vTexCoord;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """

        fun createOesTo2DProgram(): ShaderProgram {
            return ShaderProgram(
                vertexShaderSource = DEFAULT_VERTEX_SHADER,
                fragmentShaderSource = OES_FRAGMENT_SHADER,
                textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
            )
        }

        fun createPassThrough2DProgram(): ShaderProgram {
            return ShaderProgram(
                vertexShaderSource = DEFAULT_VERTEX_SHADER,
                fragmentShaderSource = PASS_THROUGH_2D_FRAGMENT_SHADER,
                textureTarget = GLES20.GL_TEXTURE_2D
            )
        }
    }
}
