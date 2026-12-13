package com.eyesim.visionshift.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Surface
import com.eyesim.visionshift.data.model.VisionMode

/**
 * Full-screen GLSurfaceView hosting the real-time camera shader pipeline.
 */
class CameraGLSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var surfaceTextureCallback: ((SurfaceTexture) -> Unit)? = null

    val renderer: VisionRenderer

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        renderer = VisionRenderer(
            onSurfaceTextureReady = { surfaceTexture ->
                mainHandler.post {
                    surfaceTextureCallback?.invoke(surfaceTexture)
                }
            },
            onRequestRender = { requestRender() }
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setOnSurfaceTextureReadyListener(listener: (SurfaceTexture) -> Unit) {
        surfaceTextureCallback = listener
    }

    fun updateCameraFormat(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        isFrontCamera: Boolean
    ) {
        queueEvent {
            renderer.updateCameraFormat(width, height, rotationDegrees, isFrontCamera)
        }
    }

    fun updateVisionState(
        mode: VisionMode,
        sliderValue: Float,
        digitalZoom: Float = 1.0f,
        splitViewEnabled: Boolean = false,
        splitFraction: Float = 0.5f
    ) {
        queueEvent {
            renderer.updateVisionState(
                mode = mode,
                sliderValue = sliderValue,
                digitalZoom = digitalZoom,
                splitEnabled = splitViewEnabled,
                splitRatio = splitFraction
            )
            requestRender()
        }
    }

    fun startRecordingSurface(surface: Surface, width: Int, height: Int, onReady: () -> Unit = {}) {
        queueEvent {
            renderer.startRecordingSurface(surface, width, height)
            mainHandler.post(onReady)
        }
    }

    fun stopRecordingSurface(onStopped: () -> Unit) {
        renderer.markRecordingStopping()
        queueEvent {
            renderer.stopRecordingSurface()
            mainHandler.post(onStopped)
        }
    }

    fun stopRecordingSurfaceBlocking(timeoutMs: Long = 150L) {
        renderer.markRecordingStopping()
        val latch = java.util.concurrent.CountDownLatch(1)
        queueEvent {
            renderer.stopRecordingSurface()
            latch.countDown()
        }
        runCatching { latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    fun setStaticImage(bitmap: Bitmap) {
        queueEvent {
            renderer.setStaticImage(bitmap)
            requestRender()
        }
    }

    fun clearStaticImage() {
        queueEvent {
            renderer.clearStaticImage()
            requestRender()
        }
    }

    fun sampleColorAt(normX: Float, normY: Float, onSampled: (ColorInspectResult?) -> Unit) {
        queueEvent {
            renderer.requestColorSample(normX, normY) { res ->
                mainHandler.post { onSampled(res) }
            }
        }
    }

    fun capturePhoto(onCaptured: (Result<VisionRenderer.CapturedPhotoBundle>) -> Unit) {
        queueEvent {
            renderer.requestCapture { result ->
                mainHandler.post { onCaptured(result) }
            }
        }
    }

    fun releaseGl() {
        queueEvent {
            renderer.release()
        }
    }
}
