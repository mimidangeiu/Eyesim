package com.eyesim.visionshift.gl

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.view.Surface
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.gl.shaders.AmdShader
import com.eyesim.visionshift.gl.shaders.AstigmatismShader
import com.eyesim.visionshift.gl.shaders.BlurShader
import com.eyesim.visionshift.gl.shaders.CatVisionShader
import com.eyesim.visionshift.gl.shaders.ColorBlindShader
import com.eyesim.visionshift.gl.shaders.ColorBlindVariant
import com.eyesim.visionshift.gl.shaders.GlUtil
import com.eyesim.visionshift.gl.shaders.GlaucomaShader
import com.eyesim.visionshift.gl.shaders.MosaicShader
import com.eyesim.visionshift.gl.shaders.ShaderParams
import com.eyesim.visionshift.gl.shaders.ShaderProgram
import com.eyesim.visionshift.gl.shaders.SharpenShader
import com.eyesim.visionshift.gl.shaders.SnakeThermalShader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Two-pass OpenGL ES 2.0 renderer supporting:
 * - CameraX live stream OR imported static photo input
 * - 11 VisionModes (Normal, Refractive, Medical, Animal)
 * - Split-View comparison via GL_SCISSOR_TEST
 * - WYSIWYG FBO photo snapshot, EGL14 video recording, and Live Color Inspector 1x1 sampling.
 */
class VisionRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onRequestRender: () -> Unit
) : GLSurfaceView.Renderer {

    private var oesTextureId: Int = 0
    private var staticTextureId: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var oesProgram: ShaderProgram? = null
    private var passThrough2DProgram: ShaderProgram? = null
    private var colorBlindShader: ColorBlindShader? = null
    private var blurShader: BlurShader? = null
    private var mosaicShader: MosaicShader? = null
    private var eagleSharpenShader: SharpenShader? = null
    private var astigmatismShader: AstigmatismShader? = null
    private var catVisionShader: CatVisionShader? = null
    private var glaucomaShader: GlaucomaShader? = null
    private var amdShader: AmdShader? = null
    private var snakeThermalShader: SnakeThermalShader? = null

    private var intermediateFbo: GlUtil.FramebufferTarget? = null
    private var captureFbo: GlUtil.FramebufferTarget? = null

    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texCoordBuffer: FloatBuffer

    private val stMatrix = FloatArray(16)
    private val frameAvailable = AtomicBoolean(false)

    // EGL14 recording surface state (accessed strictly on GL thread).
    private var recorderEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var recorderWidth: Int = 720
    private var recorderHeight: Int = 1280
    private var recordingStartTimeNs: Long = 0L

    @Volatile
    private var recordingActive: Boolean = false

    @Volatile
    private var viewportWidth: Int = 1

    @Volatile
    private var viewportHeight: Int = 1

    @Volatile
    private var cameraWidth: Int = 1280

    @Volatile
    private var cameraHeight: Int = 720

    @Volatile
    private var cameraRotationDegrees: Int = 90

    @Volatile
    private var isFrontCamera: Boolean = false

    @Volatile
    private var useStaticImage: Boolean = false

    @Volatile
    private var staticImageWidth: Int = 1

    @Volatile
    private var staticImageHeight: Int = 1

    @Volatile
    private var pendingStaticBitmap: Bitmap? = null

    @Volatile
    private var retainedStaticBitmap: Bitmap? = null

    @Volatile
    private var currentMode: VisionMode = VisionMode.NORMAL

    @Volatile
    private var currentSliderValue: Float = 0f

    @Volatile
    private var eagleDigitalZoom: Float = 1.0f

    @Volatile
    private var splitViewEnabled: Boolean = false

    @Volatile
    private var splitFraction: Float = 0.5f

    data class CapturedPhotoBundle(
        val filteredBitmap: Bitmap,
        val humanBitmap: Bitmap?
    )

    @Volatile
    private var pendingCaptureCallback: ((Result<CapturedPhotoBundle>) -> Unit)? = null

    private data class ColorSampleRequest(
        val normX: Float,
        val normY: Float,
        val onSampled: (ColorInspectResult?) -> Unit
    )

    @Volatile
    private var pendingColorSample: ColorSampleRequest? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        resetHandlesAfterContextLoss()
        if (useStaticImage) {
            val retained = retainedStaticBitmap
            if (retained != null && !retained.isRecycled) {
                pendingStaticBitmap = retained
            }
        }

        GLES20.glClearColor(1f, 1f, 1f, 1f)
        vertexBuffer = GlUtil.createQuadVertexBuffer()
        texCoordBuffer = GlUtil.createQuadTexCoordBuffer()

        oesProgram = ShaderProgram.createOesTo2DProgram()
        passThrough2DProgram = ShaderProgram.createPassThrough2DProgram()
        colorBlindShader = ColorBlindShader()
        blurShader = BlurShader()
        mosaicShader = MosaicShader()
        eagleSharpenShader = SharpenShader()
        astigmatismShader = AstigmatismShader()
        catVisionShader = CatVisionShader()
        glaucomaShader = GlaucomaShader()
        amdShader = AmdShader()
        snakeThermalShader = SnakeThermalShader()

        oesTextureId = GlUtil.createOesTexture()
        val st = SurfaceTexture(oesTextureId).apply {
            setOnFrameAvailableListener {
                frameAvailable.set(true)
                if (!useStaticImage) {
                    onRequestRender()
                }
            }
        }
        surfaceTexture = st
        onSurfaceTextureReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        rebuildFboTargetsIfNeeded()
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        if (frameAvailable.compareAndSet(true, false)) {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
        }

        uploadPendingStaticBitmapIfNeeded()
        rebuildFboTargetsIfNeeded()

        val fbo = intermediateFbo ?: return
        val oesProg = oesProgram ?: return
        val pass2D = passThrough2DProgram ?: return

        // Pass 1: Render either static photo or CameraX OES texture into upright 2D FBO.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo.fboId)
        GLES20.glViewport(0, 0, fbo.width, fbo.height)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (useStaticImage && staticTextureId != 0) {
            pass2D.draw(
                textureId = staticTextureId,
                vertexBuffer = vertexBuffer,
                texCoordBuffer = texCoordBuffer,
                mvpMatrix = GlUtil.IDENTITY_MATRIX,
                texMatrix = FLIP_Y_MATRIX
            )
        } else {
            oesProg.draw(
                textureId = oesTextureId,
                vertexBuffer = vertexBuffer,
                texCoordBuffer = texCoordBuffer,
                mvpMatrix = GlUtil.IDENTITY_MATRIX,
                texMatrix = stMatrix
            )
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        val mode = currentMode
        val slider = currentSliderValue
        val splitActive = splitViewEnabled && mode != VisionMode.NORMAL
        val splitRatio = splitFraction
        val mirrorScreen = !useStaticImage && isFrontCamera
        val fitCenter = useStaticImage

        val blurStrength = when (mode) {
            VisionMode.MYOPIA -> ShaderParams.myopiaBlurStrength(slider)
            VisionMode.HYPEROPIA -> ShaderParams.hyperopiaBlurStrength(slider)
            else -> 0f
        }

        val blurredTextureId = if (mode == VisionMode.MYOPIA || mode == VisionMode.HYPEROPIA) {
            blurShader?.renderBlurToTexture(
                sourceTextureId = fbo.textureId,
                sourceWidth = fbo.width,
                sourceHeight = fbo.height,
                blurStrength = blurStrength,
                vertexBuffer = vertexBuffer,
                texCoordBuffer = texCoordBuffer
            ) ?: fbo.textureId
        } else {
            fbo.textureId
        }

        // Pass 2: Render filtered 2D FBO onto screen (with optional Split-View scissor).
        val screenMvp = TransformMath.buildMvpMatrix(
            contentWidth = fbo.width,
            contentHeight = fbo.height,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            mirrorHorizontal = mirrorScreen,
            fitCenter = fitCenter
        )
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        if (useStaticImage) {
            GLES20.glClearColor(17f / 255f, 27f / 255f, 46f / 255f, 1f)
        } else {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        drawWithOptionalSplit(
            targetWidth = viewportWidth,
            targetHeight = viewportHeight,
            splitActive = splitActive,
            splitRatio = splitRatio,
            mode = mode,
            sliderValue = slider,
            blurStrength = blurStrength,
            sharpTexId = fbo.textureId,
            blurredTexId = blurredTextureId,
            sourceWidth = fbo.width,
            sourceHeight = fbo.height,
            mvpMatrix = screenMvp
        )

        // Optional Live Color Inspector 1x1 sampling.
        val sampleReq = pendingColorSample
        if (sampleReq != null) {
            pendingColorSample = null
            val inspectResult = sampleHumanAndSimulatedColor(
                req = sampleReq,
                fbo = fbo,
                mode = mode,
                sliderValue = slider,
                blurStrength = blurStrength,
                blurredTexId = blurredTextureId,
                screenMvp = screenMvp,
                mirrorScreen = mirrorScreen,
                fitCenter = fitCenter,
                splitActive = splitActive
            )
            sampleReq.onSampled(inspectResult)
        }

        // Optional WYSIWYG video recording frame blit onto MediaRecorder EGLSurface.
        if (recordingActive && recorderEglSurface != EGL14.EGL_NO_SURFACE) {
            renderToRecorderSurface(
                splitActive = splitActive,
                splitRatio = splitRatio,
                mode = mode,
                sliderValue = slider,
                blurStrength = blurStrength,
                sharpTexId = fbo.textureId,
                blurredTexId = blurredTextureId,
                sourceWidth = fbo.width,
                sourceHeight = fbo.height,
                mirrorHorizontal = mirrorScreen,
                fitCenter = fitCenter
            )
        }

        // Optional WYSIWYG FBO snapshot capture.
        val captureCallback = pendingCaptureCallback
        if (captureCallback != null) {
            pendingCaptureCallback = null
            val result = captureFilteredBitmapFromFbo(
                splitActive = splitActive,
                splitRatio = splitRatio,
                mode = mode,
                sliderValue = slider,
                blurStrength = blurStrength,
                sharpTexId = fbo.textureId,
                blurredTexId = blurredTextureId,
                sourceWidth = fbo.width,
                sourceHeight = fbo.height,
                mirrorHorizontal = mirrorScreen,
                fitCenter = fitCenter
            )
            captureCallback(result)
        }
    }

    fun setStaticImage(bitmap: Bitmap) {
        val prev = retainedStaticBitmap
        retainedStaticBitmap = bitmap
        if (prev != null && prev !== bitmap && !prev.isRecycled) {
            prev.recycle()
        }
        pendingStaticBitmap = bitmap
        staticImageWidth = bitmap.width.coerceAtLeast(1)
        staticImageHeight = bitmap.height.coerceAtLeast(1)
        useStaticImage = true
    }

    fun clearStaticImage() {
        useStaticImage = false
        pendingStaticBitmap = null
        retainedStaticBitmap?.let { if (!it.isRecycled) it.recycle() }
        retainedStaticBitmap = null
        if (staticTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(staticTextureId), 0)
            staticTextureId = 0
        }
    }

    fun requestColorSample(normX: Float, normY: Float, onSampled: (ColorInspectResult?) -> Unit) {
        pendingColorSample = ColorSampleRequest(normX, normY, onSampled)
        onRequestRender()
    }

    fun startRecordingSurface(inputSurface: Surface, width: Int, height: Int) {
        stopRecordingSurface()
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        if (display == EGL14.EGL_NO_DISPLAY || context == EGL14.EGL_NO_CONTEXT) return

        val config = chooseEglConfig(display, context) ?: return
        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        val eglSurface = EGL14.eglCreateWindowSurface(display, config, inputSurface, surfaceAttribs, 0)
        if (eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) {
            recorderEglSurface = eglSurface
            recorderWidth = width.coerceAtLeast(16)
            recorderHeight = height.coerceAtLeast(16)
            recordingStartTimeNs = System.nanoTime()
            recordingActive = true
        }
    }

    fun markRecordingStopping() {
        recordingActive = false
    }

    fun stopRecordingSurface() {
        recordingActive = false
        if (recorderEglSurface != EGL14.EGL_NO_SURFACE) {
            val display = EGL14.eglGetCurrentDisplay()
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglDestroySurface(display, recorderEglSurface)
            }
            recorderEglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    fun updateCameraFormat(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        frontCamera: Boolean
    ) {
        cameraWidth = width.coerceAtLeast(1)
        cameraHeight = height.coerceAtLeast(1)
        cameraRotationDegrees = rotationDegrees
        isFrontCamera = frontCamera
        surfaceTexture?.setDefaultBufferSize(cameraWidth, cameraHeight)
    }

    fun updateVisionState(
        mode: VisionMode,
        sliderValue: Float,
        digitalZoom: Float,
        splitEnabled: Boolean,
        splitRatio: Float
    ) {
        currentMode = mode
        currentSliderValue = sliderValue
        eagleDigitalZoom = digitalZoom.coerceIn(0.5f, 8.0f)
        splitViewEnabled = splitEnabled
        splitFraction = splitRatio.coerceIn(0.15f, 0.85f)
    }

    fun requestCapture(onCaptured: (Result<CapturedPhotoBundle>) -> Unit) {
        pendingCaptureCallback = onCaptured
        onRequestRender()
    }

    fun release() {
        stopRecordingSurface()
        intermediateFbo?.release()
        captureFbo?.release()
        if (oesTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
        }
        if (staticTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(staticTextureId), 0)
        }
        resetHandlesAfterContextLoss()
        blurShader?.release()
        blurShader = null
        oesProgram?.release()
        oesProgram = null
        passThrough2DProgram?.release()
        passThrough2DProgram = null
        colorBlindShader?.release()
        colorBlindShader = null
        mosaicShader?.release()
        mosaicShader = null
        eagleSharpenShader?.release()
        eagleSharpenShader = null
        astigmatismShader?.release()
        astigmatismShader = null
        catVisionShader?.release()
        catVisionShader = null
        glaucomaShader?.release()
        glaucomaShader = null
        amdShader?.release()
        amdShader = null
        snakeThermalShader?.release()
        snakeThermalShader = null
        retainedStaticBitmap?.let { if (!it.isRecycled) it.recycle() }
        retainedStaticBitmap = null
    }

    private fun resetHandlesAfterContextLoss() {
        stopRecordingSurface()
        intermediateFbo = null
        captureFbo = null
        blurShader?.invalidateFbos()
        surfaceTexture?.setOnFrameAvailableListener(null)
        surfaceTexture?.release()
        surfaceTexture = null
        oesTextureId = 0
        staticTextureId = 0
    }

    private fun uploadPendingStaticBitmapIfNeeded() {
        val bmp = pendingStaticBitmap ?: return
        pendingStaticBitmap = null
        if (bmp.isRecycled) return

        if (staticTextureId == 0) {
            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            staticTextureId = tex[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, staticTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private fun sampleHumanAndSimulatedColor(
        req: ColorSampleRequest,
        fbo: GlUtil.FramebufferTarget,
        mode: VisionMode,
        sliderValue: Float,
        blurStrength: Float,
        blurredTexId: Int,
        screenMvp: FloatArray,
        mirrorScreen: Boolean,
        fitCenter: Boolean,
        splitActive: Boolean
    ): ColorInspectResult? {
        return runCatching {
            val wideZoom = when (mode) {
                VisionMode.DOG, VisionMode.CAT, VisionMode.FLY -> eagleDigitalZoom
                else -> 1.0f
            }
            val (fboU, fboV) = TransformMath.screenNormToFboCoords(
                normX = req.normX,
                normY = req.normY,
                contentWidth = fbo.width,
                contentHeight = fbo.height,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                mirrorHorizontal = mirrorScreen,
                fitCenter = fitCenter,
                wideZoomFactor = wideZoom
            )
            val fboPxX = (fboU * fbo.width).toInt().coerceIn(0, fbo.width - 1)
            val fboPxY = (fboV * fbo.height).toInt().coerceIn(0, fbo.height - 1)

            val pixelBuf = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo.fboId)
            GLES20.glReadPixels(fboPxX, fboPxY, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
            val hR = pixelBuf.get(0).toInt() and 0xFF
            val hG = pixelBuf.get(1).toInt() and 0xFF
            val hB = pixelBuf.get(2).toInt() and 0xFF

            val screenPxX = (req.normX * viewportWidth).toInt().coerceIn(0, viewportWidth - 1)
            val screenGlY = ((1f - req.normY) * viewportHeight).toInt().coerceIn(0, viewportHeight - 1)

            if (splitActive) {
                val target = captureFbo ?: GlUtil.createFramebufferTarget(viewportWidth, viewportHeight).also {
                    captureFbo = it
                }
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fboId)
                GLES20.glViewport(0, 0, target.width, target.height)
                GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                GLES20.glScissor(screenPxX, screenGlY, 1, 1)
                drawActiveModePass(
                    mode = mode,
                    sliderValue = sliderValue,
                    blurStrength = blurStrength,
                    sharpTexId = fbo.textureId,
                    blurredTexId = blurredTexId,
                    sourceWidth = fbo.width,
                    sourceHeight = fbo.height,
                    mvpMatrix = screenMvp
                )
                GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                pixelBuf.rewind()
                GLES20.glReadPixels(screenPxX, screenGlY, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            } else {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                pixelBuf.rewind()
                GLES20.glReadPixels(screenPxX, screenGlY, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
            }

            val sR = pixelBuf.get(0).toInt() and 0xFF
            val sG = pixelBuf.get(1).toInt() and 0xFF
            val sB = pixelBuf.get(2).toInt() and 0xFF

            ColorInspectResult(
                humanRgb = ColorInspectorCore.packRgb(hR, hG, hB),
                simulatedRgb = ColorInspectorCore.packRgb(sR, sG, sB),
                humanName = ColorInspectorCore.classifyColorName(hR, hG, hB),
                simulatedName = ColorInspectorCore.classifyColorName(sR, sG, sB),
                humanHex = ColorInspectorCore.toHex(hR, hG, hB),
                simulatedHex = ColorInspectorCore.toHex(sR, sG, sB),
                normX = req.normX,
                normY = req.normY
            )
        }.getOrNull()
    }

    private fun drawWithOptionalSplit(
        targetWidth: Int,
        targetHeight: Int,
        splitActive: Boolean,
        splitRatio: Float,
        mode: VisionMode,
        sliderValue: Float,
        blurStrength: Float,
        sharpTexId: Int,
        blurredTexId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        mvpMatrix: FloatArray
    ) {
        if (!splitActive) {
            drawActiveModePass(
                mode = mode,
                sliderValue = sliderValue,
                blurStrength = blurStrength,
                sharpTexId = sharpTexId,
                blurredTexId = blurredTexId,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                mvpMatrix = mvpMatrix
            )
            return
        }

        drawActiveModePass(
            mode = VisionMode.NORMAL,
            sliderValue = 0f,
            blurStrength = 0f,
            sharpTexId = sharpTexId,
            blurredTexId = sharpTexId,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            mvpMatrix = mvpMatrix
        )

        val splitPx = (targetWidth * splitRatio).toInt().coerceIn(0, targetWidth)
        val rightWidth = (targetWidth - splitPx).coerceAtLeast(0)
        if (rightWidth > 0) {
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            GLES20.glScissor(splitPx, 0, rightWidth, targetHeight)
            drawActiveModePass(
                mode = mode,
                sliderValue = sliderValue,
                blurStrength = blurStrength,
                sharpTexId = sharpTexId,
                blurredTexId = blurredTexId,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                mvpMatrix = mvpMatrix
            )
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        }
    }

    private fun drawActiveModePass(
        mode: VisionMode,
        sliderValue: Float,
        blurStrength: Float,
        sharpTexId: Int,
        blurredTexId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        mvpMatrix: FloatArray
    ) {
        when (mode) {
            VisionMode.DOG -> {
                colorBlindShader?.drawDichromaticVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    variant = ColorBlindVariant.DOG,
                    wideZoomFactor = eagleDigitalZoom,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.HUMAN_COLORBLIND -> {
                val variant = when (ShaderParams.humanColorBlindType(sliderValue)) {
                    1 -> ColorBlindVariant.DEUTERANOPIA
                    2 -> ColorBlindVariant.PROTANOPIA
                    3 -> ColorBlindVariant.TRITANOPIA
                    else -> ColorBlindVariant.ACHROMATOPSIA
                }
                colorBlindShader?.drawDichromaticVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    variant = variant,
                    wideZoomFactor = 1.0f,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.GLAUCOMA -> {
                glaucomaShader?.drawGlaucomaVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    level = sliderValue,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.AMD -> {
                amdShader?.drawAmdVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    level = sliderValue,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.CAT -> {
                catVisionShader?.drawCatVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    nightBoost = sliderValue,
                    wideZoomFactor = eagleDigitalZoom,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.SNAKE -> {
                snakeThermalShader?.drawSnakeVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    sensitivity = sliderValue,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.FLY -> {
                mosaicShader?.drawFlyVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    gridDensity = sliderValue,
                    wideZoomFactor = eagleDigitalZoom,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.MYOPIA -> {
                blurShader?.drawRefractiveComposite(
                    sharpTextureId = sharpTexId,
                    blurredTextureId = blurredTexId,
                    isHyperopia = false,
                    blurStrength = blurStrength,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.HYPEROPIA -> {
                blurShader?.drawRefractiveComposite(
                    sharpTextureId = sharpTexId,
                    blurredTextureId = blurredTexId,
                    isHyperopia = true,
                    blurStrength = blurStrength,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.ASTIGMATISM -> {
                astigmatismShader?.drawAstigmatism(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    diopStrength = sliderValue,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.EAGLE -> {
                eagleSharpenShader?.drawEagleVision(
                    textureId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    digitalZoom = eagleDigitalZoom,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
            VisionMode.NORMAL -> {
                passThrough2DProgram?.draw(
                    textureId = sharpTexId,
                    vertexBuffer = vertexBuffer,
                    texCoordBuffer = texCoordBuffer,
                    mvpMatrix = mvpMatrix
                )
            }
        }
    }

    private fun renderToRecorderSurface(
        splitActive: Boolean,
        splitRatio: Float,
        mode: VisionMode,
        sliderValue: Float,
        blurStrength: Float,
        sharpTexId: Int,
        blurredTexId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        mirrorHorizontal: Boolean,
        fitCenter: Boolean
    ) {
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        val prevDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val prevRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)

        if (!EGL14.eglMakeCurrent(display, recorderEglSurface, recorderEglSurface, context)) {
            return
        }

        val recorderMvp = TransformMath.buildMvpMatrix(
            contentWidth = sourceWidth,
            contentHeight = sourceHeight,
            viewportWidth = recorderWidth,
            viewportHeight = recorderHeight,
            mirrorHorizontal = mirrorHorizontal,
            fitCenter = fitCenter
        )
        GLES20.glViewport(0, 0, recorderWidth, recorderHeight)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        drawWithOptionalSplit(
            targetWidth = recorderWidth,
            targetHeight = recorderHeight,
            splitActive = splitActive,
            splitRatio = splitRatio,
            mode = mode,
            sliderValue = sliderValue,
            blurStrength = blurStrength,
            sharpTexId = sharpTexId,
            blurredTexId = blurredTexId,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            mvpMatrix = recorderMvp
        )
        EGLExt.eglPresentationTimeANDROID(
            display,
            recorderEglSurface,
            (System.nanoTime() - recordingStartTimeNs).coerceAtLeast(0L)
        )
        EGL14.eglSwapBuffers(display, recorderEglSurface)

        EGL14.eglMakeCurrent(display, prevDraw, prevRead, context)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    private fun chooseEglConfig(
        display: android.opengl.EGLDisplay,
        context: android.opengl.EGLContext
    ): android.opengl.EGLConfig? {
        val configIdArr = IntArray(1)
        if (EGL14.eglQueryContext(display, context, EGL14.EGL_CONFIG_ID, configIdArr, 0)) {
            val exactAttrib = intArrayOf(
                EGL14.EGL_CONFIG_ID, configIdArr[0],
                EGL14.EGL_NONE
            )
            val exactConfigs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val numExact = IntArray(1)
            if (EGL14.eglChooseConfig(display, exactAttrib, 0, exactConfigs, 0, 1, numExact, 0) &&
                numExact[0] > 0 && exactConfigs[0] != null
            ) {
                return exactConfigs[0]
            }
        }

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribList, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
            return null
        }
        return configs[0]
    }

    private fun rebuildFboTargetsIfNeeded() {
        val targetSize = if (useStaticImage) {
            TransformMath.Size2D(staticImageWidth, staticImageHeight)
        } else {
            TransformMath.orientedDimensions(cameraWidth, cameraHeight, cameraRotationDegrees)
        }
        val current = intermediateFbo
        if (current == null || current.width != targetSize.width || current.height != targetSize.height) {
            current?.release()
            intermediateFbo = GlUtil.createFramebufferTarget(targetSize.width, targetSize.height)
        }

        val capWidth = viewportWidth.coerceAtLeast(1)
        val capHeight = viewportHeight.coerceAtLeast(1)
        val currentCap = captureFbo
        if (currentCap == null || currentCap.width != capWidth || currentCap.height != capHeight) {
            currentCap?.release()
            captureFbo = GlUtil.createFramebufferTarget(capWidth, capHeight)
        }
    }

    private fun captureFilteredBitmapFromFbo(
        splitActive: Boolean,
        splitRatio: Float,
        mode: VisionMode,
        sliderValue: Float,
        blurStrength: Float,
        sharpTexId: Int,
        blurredTexId: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        mirrorHorizontal: Boolean,
        fitCenter: Boolean
    ): Result<CapturedPhotoBundle> {
        return runCatching {
            val target = captureFbo ?: GlUtil.createFramebufferTarget(viewportWidth, viewportHeight).also {
                captureFbo = it
            }
            val captureMvp = TransformMath.buildMvpMatrix(
                contentWidth = sourceWidth,
                contentHeight = sourceHeight,
                viewportWidth = target.width,
                viewportHeight = target.height,
                mirrorHorizontal = mirrorHorizontal,
                fitCenter = fitCenter
            )

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fboId)
            GLES20.glViewport(0, 0, target.width, target.height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawWithOptionalSplit(
                targetWidth = target.width,
                targetHeight = target.height,
                splitActive = splitActive,
                splitRatio = splitRatio,
                mode = mode,
                sliderValue = sliderValue,
                blurStrength = blurStrength,
                sharpTexId = sharpTexId,
                blurredTexId = blurredTexId,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                mvpMatrix = captureMvp
            )

            val buffer = ByteBuffer.allocateDirect(target.width * target.height * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
            GLES20.glReadPixels(
                0,
                0,
                target.width,
                target.height,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                buffer
            )
            val filteredBitmap = flipAndCreateBitmap(buffer, target.width, target.height)

            val humanBitmap = if (mode != VisionMode.NORMAL) {
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                drawActiveModePass(
                    mode = VisionMode.NORMAL,
                    sliderValue = 0f,
                    blurStrength = 0f,
                    sharpTexId = sharpTexId,
                    blurredTexId = sharpTexId,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    mvpMatrix = captureMvp
                )
                buffer.rewind()
                GLES20.glReadPixels(
                    0,
                    0,
                    target.width,
                    target.height,
                    GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE,
                    buffer
                )
                flipAndCreateBitmap(buffer, target.width, target.height)
            } else {
                null
            }

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewportWidth, viewportHeight)

            CapturedPhotoBundle(filteredBitmap = filteredBitmap, humanBitmap = humanBitmap)
        }
    }

    private fun flipAndCreateBitmap(rgbaBuffer: ByteBuffer, width: Int, height: Int): Bitmap {
        val rowBytes = width * 4
        val raw = ByteArray(rowBytes * height)
        rgbaBuffer.rewind()
        rgbaBuffer.get(raw)

        val flipped = ByteArray(raw.size)
        for (y in 0 until height) {
            val srcOffset = y * rowBytes
            val dstOffset = (height - 1 - y) * rowBytes
            System.arraycopy(raw, srcOffset, flipped, dstOffset, rowBytes)
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(flipped))
        return bitmap
    }

    companion object {
        private val FLIP_Y_MATRIX = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, -1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 1f, 0f, 1f
        )
    }
}
