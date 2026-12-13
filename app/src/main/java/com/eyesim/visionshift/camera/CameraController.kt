package com.eyesim.visionshift.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Size
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.eyesim.visionshift.data.model.FlashState
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Manages CameraX lifecycle binding (Preview + low-res ImageAnalysis) and streams frames into OpenGL.
 */
class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val motionAnalyzer: MotionAnalyzer? = null,
    private val onCameraFormatChanged: (width: Int, height: Int, rotationDegrees: Int, isFrontCamera: Boolean) -> Unit
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val surfaceExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var surfaceTexture: SurfaceTexture? = null
    private var activeSurface: Surface? = null

    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var flashState: FlashState = FlashState.OFF
    private var targetResolution: Size = Size(1280, 720)
    private var requestedZoomRatio: Float = 1.0f
    private var boundLensFacing: Int? = null
    private var boundResolution: Size? = null

    fun attachSurfaceTexture(texture: SurfaceTexture) {
        surfaceTexture = texture
        bindCamera(force = true)
    }

    fun setLensFacing(frontCamera: Boolean) {
        val nextFacing = if (frontCamera) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        if (lensFacing != nextFacing) {
            lensFacing = nextFacing
            motionAnalyzer?.isFrontCamera = frontCamera
            bindCamera(force = true)
        }
    }

    fun setFlashState(state: FlashState) {
        flashState = state
        motionAnalyzer?.isLowLightMeterEnabled = (state == FlashState.AUTO)
        applyFlashToCamera()
    }

    fun canUseFlash(): Boolean {
        val camera = boundCamera ?: return false
        return camera.cameraInfo.hasFlashUnit() && lensFacing != CameraSelector.LENS_FACING_FRONT
    }

    fun setTemporaryTorch(enabled: Boolean) {
        val camera = boundCamera ?: return
        if (!canUseFlash()) return
        camera.cameraControl.enableTorch(enabled)
    }

    fun restoreConfiguredFlash() {
        applyFlashToCamera()
    }

    fun setTargetResolution(width: Int, height: Int) {
        val next = Size(width, height)
        if (targetResolution != next) {
            targetResolution = next
            bindCamera(force = true)
        }
    }

    /**
     * Applies hardware optical zoom (including ultra-wide < 1.0x when hardware supports it,
     * up to max telephoto) and returns the remaining scale factor for OpenGL fallback:
     * - >= 1.0f for Eagle digital sharpening/zoom
     * - < 1.0f for wide-FOV animal modes when hardware lacks an ultra-wide lens.
     */
    fun applyHybridZoom(requestedZoom: Float): Float {
        requestedZoomRatio = requestedZoom.coerceIn(0.5f, 8.0f)
        val camera = boundCamera ?: return requestedZoomRatio
        val zoomState = camera.cameraInfo.zoomState.value
        val maxHwZoom = zoomState?.maxZoomRatio ?: 1.0f
        val minHwZoom = zoomState?.minZoomRatio ?: 1.0f
        val appliedHw = requestedZoomRatio.coerceIn(minHwZoom, maxHwZoom)
        camera.cameraControl.setZoomRatio(appliedHw)
        val remainingScale = (requestedZoomRatio / appliedHw).coerceIn(0.5f, 8.0f)
        motionAnalyzer?.digitalZoom = remainingScale.coerceAtLeast(1.0f)
        return remainingScale
    }

    fun bindCamera(force: Boolean = false) {
        val texture = surfaceTexture ?: return
        if (!force && boundCamera != null &&
            boundLensFacing == lensFacing &&
            boundResolution == targetResolution
        ) {
            return
        }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                val provider = providerFuture.get()
                cameraProvider = provider
                bindUseCases(provider, texture)
            },
            mainExecutor
        )
    }

    fun release() {
        cameraProvider?.unbindAll()
        activeSurface?.release()
        activeSurface = null
        surfaceExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    private fun bindUseCases(provider: ProcessCameraProvider, texture: SurfaceTexture) {
        val previewResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(
                    targetResolution,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewResolutionSelector)
            .build()

        val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT
        motionAnalyzer?.isFrontCamera = isFront

        preview.setSurfaceProvider(mainExecutor) { request ->
            val res = request.resolution
            texture.setDefaultBufferSize(res.width, res.height)

            activeSurface?.release()
            val surface = Surface(texture)
            activeSurface = surface

            request.setTransformationInfoListener(mainExecutor) { info ->
                onCameraFormatChanged(res.width, res.height, info.rotationDegrees, isFront)
            }

            request.provideSurface(surface, surfaceExecutor) {
                surface.release()
                if (activeSurface === surface) {
                    activeSurface = null
                }
            }
        }

        val cameraSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        provider.unbindAll()

        val analyzer = motionAnalyzer
        boundCamera = if (analyzer != null) {
            val analysisSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(320, 240),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()
            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(analysisSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(analysisExecutor, analyzer)
                }
            try {
                provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
            } catch (_: IllegalArgumentException) {
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
            }
        } else {
            provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
        }

        applyFlashToCamera()
        applyHybridZoom(requestedZoomRatio)
        boundLensFacing = lensFacing
        boundResolution = targetResolution
    }

    private fun applyFlashToCamera() {
        val camera = boundCamera ?: return
        val hasFlash = camera.cameraInfo.hasFlashUnit()
        if (!hasFlash || lensFacing == CameraSelector.LENS_FACING_FRONT) {
            camera.cameraControl.enableTorch(false)
            return
        }
        camera.cameraControl.enableTorch(flashState == FlashState.ON)
    }
}
