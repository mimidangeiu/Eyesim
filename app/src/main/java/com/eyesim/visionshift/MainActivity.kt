package com.eyesim.visionshift

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.media.MediaActionSound
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Size
import android.util.TypedValue
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.eyesim.visionshift.camera.CameraController
import com.eyesim.visionshift.camera.MotionAnalyzer
import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.model.FlashState
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.data.prefs.SettingsManager
import com.eyesim.visionshift.data.repository.ModeRepository
import com.eyesim.visionshift.databinding.ActivityMainBinding
import com.eyesim.visionshift.gl.VideoEncoderHelper
import com.eyesim.visionshift.gl.shaders.ShaderParams
import com.eyesim.visionshift.ui.camera.CameraViewModel
import com.eyesim.visionshift.ui.camera.ModeCarouselAdapter
import com.eyesim.visionshift.ui.camera.ShutterButtonView
import com.eyesim.visionshift.ui.chart.SnellenChartGenerator
import com.eyesim.visionshift.ui.common.GlassEffectHelper
import com.eyesim.visionshift.ui.gallery.GalleryCore
import com.eyesim.visionshift.ui.gallery.GalleryFragment
import com.eyesim.visionshift.ui.hunt.ColorHuntCore
import com.eyesim.visionshift.ui.preview.PreviewFragment
import com.eyesim.visionshift.ui.sheet.InfoSettingsBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Single-Activity host keeping the CameraX + OpenGL ES pipeline alive across UI overlays.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: CameraViewModel by viewModels()

    private lateinit var cameraController: CameraController
    private lateinit var motionAnalyzer: MotionAnalyzer
    private lateinit var videoEncoderHelper: VideoEncoderHelper
    private lateinit var carouselAdapter: ModeCarouselAdapter
    private lateinit var carouselLayoutManager: LinearLayoutManager
    private val snapHelper = LinearSnapHelper()
    private val mediaActionSound by lazy { MediaActionSound() }

    private val coreModes = ModeRepository.getCoreModes()
    private var hasRequestedCameraOnce = false
    private var hasRequestedAudioOnce = false
    private var isUpdatingSliderFromState = false
    private var lastTooltipMode: VisionMode? = null
    private var lastPresetMode: VisionMode? = null
    private var lastLoadedThumbPath: String? = null
    private var lastInspectMode: VisionMode? = null
    private var lastInspectSlider: Float = Float.NaN
    private var isGlPausedForOverlay: Boolean = false
    private var isSnellenChartActive: Boolean = false
    private var autoSweepAnimator: ValueAnimator? = null
    private var splashProgressAnimator: ValueAnimator? = null
    private var splashDotsJob: Job? = null
    private var currentSweepFraction: Float = 0.5f
    private var lastAppliedDigitalZoom: Float = 1.0f
    private var tooltipJob: Job? = null
    private var isColorHuntActive: Boolean = false
    private var isColorHuntPausedForSummary: Boolean = false
    private var huntRoundIndex: Int = 0
    private var huntScore: Int = 0
    private var huntHits: Int = 0
    private var huntRemainingSeconds: Int = ColorHuntCore.INITIAL_SECONDS
    private var huntRestoreMode: VisionMode? = null
    private var huntRestoreSlider: Float = 0f
    private var huntTimerJob: Job? = null
    private var huntAdvanceJob: Job? = null
    private var lastHuntSamplePoint: Pair<Float, Float>? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setCameraPermission(granted)
        if (granted) {
            cameraController.bindCamera()
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Toast.makeText(
            this,
            if (granted) R.string.mic_granted_hint else R.string.mic_denied_hint,
            Toast.LENGTH_SHORT
        ).show()
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            loadStaticPhotoFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_EyeSim)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.thumbnailContainer.clipToOutline = true
        showLaunchSplashIfNeeded(savedInstanceState)

        viewModel.attachSettingsManager(SettingsManager(applicationContext))
        videoEncoderHelper = VideoEncoderHelper(applicationContext)

        applySystemBarInsets()
        cleanupStaleCacheFiles()
        setupCameraPipeline()
        setupModeCarousel()
        setupAdaptiveSlider()
        setupControls()
        observeBackStackForPreviewPause()
        observeUiState()
        if (savedInstanceState != null) {
            checkAndRequestCameraPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (supportFragmentManager.backStackEntryCount == 0) {
            binding.cameraGlSurfaceView.onResume()
        }
        val granted = hasCameraPermission()
        viewModel.setCameraPermission(granted)
        if (granted) {
            cameraController.bindCamera()
        }
    }

    override fun onPause() {
        // Wait briefly for GLThread to detach MediaRecorder's EGLSurface before pausing GL/stopping MediaRecorder.
        if (videoEncoderHelper.isRecording) {
            binding.cameraGlSurfaceView.stopRecordingSurfaceBlocking()
            val recordedFile = videoEncoderHelper.stopRecording()
            if (recordedFile != null) {
                viewModel.onDraftCaptured(recordedFile, MediaKind.VIDEO)
            } else {
                viewModel.setRecording(false)
            }
        }
        binding.btnShutter.resetRecordingVisuals()
        stopAutoSweepAnimator(persistFraction = true)
        if (viewModel.uiState.value.isCapturing) {
            viewModel.setCapturing(false)
            cameraController.restoreConfiguredFlash()
        }
        binding.cameraGlSurfaceView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        tooltipJob?.cancel()
        huntTimerJob?.cancel()
        huntAdvanceJob?.cancel()
        splashDotsJob?.cancel()
        splashDotsJob = null
        splashProgressAnimator?.cancel()
        splashProgressAnimator = null
        stopAutoSweepAnimator(persistFraction = false)
        videoEncoderHelper.release()
        cameraController.release()
        binding.cameraGlSurfaceView.releaseGl()
        runCatching { mediaActionSound.release() }
        super.onDestroy()
    }

    private fun showLaunchSplashIfNeeded(savedInstanceState: Bundle?) {
        if (savedInstanceState != null) {
            binding.splashOverlay.visibility = View.GONE
            return
        }

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        binding.splashOverlay.alpha = 1f
        binding.splashOverlay.visibility = View.VISIBLE

        if (ValueAnimator.areAnimatorsEnabled()) {
            splashProgressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3000L
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    binding.pbSplashProgress.progress = anim.animatedValue as Float
                }
                start()
            }
        } else {
            binding.pbSplashProgress.progress = 1f
        }

        val loadingBase = getString(R.string.splash_loading)
        val dotStart = loadingBase.length - 3
        splashDotsJob?.cancel()
        splashDotsJob = lifecycleScope.launch {
            var visibleDots = 0
            while (true) {
                val span = SpannableString(loadingBase)
                if (visibleDots < 3) {
                    span.setSpan(
                        ForegroundColorSpan(Color.TRANSPARENT),
                        dotStart + visibleDots,
                        loadingBase.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                binding.tvSplashLoading.text = span
                visibleDots = (visibleDots + 1) % 4
                delay(250L)
            }
        }

        lifecycleScope.launch {
            delay(3000L)
            splashDotsJob?.cancel()
            splashDotsJob = null
            insetsController.isAppearanceLightStatusBars = true
            checkAndRequestCameraPermission()
            if (!ValueAnimator.areAnimatorsEnabled()) {
                binding.splashOverlay.visibility = View.GONE
            } else {
                binding.splashOverlay.animate()
                    .alpha(0f)
                    .setDuration(320L)
                    .withEndAction { binding.splashOverlay.visibility = View.GONE }
                    .start()
            }
        }
    }

    private fun applySystemBarInsets() {
        val baseTop = binding.topBar.paddingTop
        val baseBottom = binding.bottomControlBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootWorkspace) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topBar.updatePadding(top = baseTop + bars.top)
            binding.bottomControlBar.updatePadding(bottom = baseBottom + bars.bottom)
            insets
        }
    }

    private fun setupCameraPipeline() {
        motionAnalyzer = MotionAnalyzer { box ->
            binding.targetOverlayView.updateTargetBox(box)
        }

        binding.targetOverlayView.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            motionAnalyzer.viewportWidth = (right - left).coerceAtLeast(1)
            motionAnalyzer.viewportHeight = (bottom - top).coerceAtLeast(1)
        }

        cameraController = CameraController(
            context = this,
            lifecycleOwner = this,
            motionAnalyzer = motionAnalyzer,
            onCameraFormatChanged = { width, height, rotationDegrees, isFront ->
                binding.cameraGlSurfaceView.updateCameraFormat(
                    width = width,
                    height = height,
                    rotationDegrees = rotationDegrees,
                    isFrontCamera = isFront
                )
            }
        )

        binding.cameraGlSurfaceView.setOnSurfaceTextureReadyListener { surfaceTexture ->
            cameraController.attachSurfaceTexture(surfaceTexture)
            if (hasCameraPermission()) {
                cameraController.bindCamera()
            }
        }
    }

    private fun setupModeCarousel() {
        carouselLayoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        carouselAdapter = ModeCarouselAdapter(coreModes) { position, mode ->
            smoothScrollCarouselToCenter(position)
            carouselAdapter.setSelectedPosition(position)
            viewModel.selectMode(mode)
        }

        binding.rvModeCarousel.apply {
            layoutManager = carouselLayoutManager
            adapter = carouselAdapter
            snapHelper.attachToRecyclerView(this)

            post {
                val itemWidthPx = (64 * resources.displayMetrics.density).toInt()
                val sidePadding = ((width - itemWidthPx) / 2).coerceAtLeast(0)
                setPadding(sidePadding, 0, sidePadding, 0)
                val initialPos = carouselAdapter.positionOf(viewModel.uiState.value.activeMode)
                carouselLayoutManager.scrollToPositionWithOffset(initialPos, 0)
                carouselAdapter.setSelectedPosition(initialPos)
            }

            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        val centerView = snapHelper.findSnapView(carouselLayoutManager) ?: return
                        val pos = carouselLayoutManager.getPosition(centerView)
                        if (pos in coreModes.indices) {
                            carouselAdapter.setSelectedPosition(pos)
                            val snappedMode = coreModes[pos]
                            if (viewModel.uiState.value.activeMode != snappedMode) {
                                viewModel.selectMode(snappedMode)
                            }
                        }
                    }
                }
            })
        }
    }

    private fun setupAdaptiveSlider() {
        binding.modeSlider.setLabelFormatter { uiValue ->
            val mode = viewModel.uiState.value.activeMode
            val stored = ShaderParams.storedValueFromUiSlider(mode, uiValue)
            ShaderParams.formatSliderTooltip(mode, stored)
        }
        binding.modeSlider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser || isUpdatingSliderFromState) return@addOnChangeListener
            val mode = viewModel.uiState.value.activeMode
            val stored = ShaderParams.storedValueFromUiSlider(mode, value)
            viewModel.updateSliderValue(stored)
        }
    }

    private fun setupControls() {
        binding.btnFlipCamera.setOnClickListener {
            viewModel.toggleCameraLens()
        }

        binding.btnFlash.setOnClickListener {
            viewModel.cycleFlashState()
        }

        binding.btnSplitView.setOnClickListener {
            val current = viewModel.uiState.value
            if (current.activeMode == VisionMode.NORMAL && !current.splitViewEnabled) {
                Toast.makeText(this, R.string.split_view_requires_filter, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewModel.toggleSplitView()
        }

        binding.btnColorInspect.setOnClickListener {
            if (isColorHuntActive) {
                stopColorHunt()
            }
            val willEnable = !viewModel.uiState.value.colorInspectEnabled
            viewModel.toggleColorInspect()
            if (willEnable) {
                Toast.makeText(this, R.string.color_inspect_hint, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnColorHunt.setOnClickListener {
            if (isColorHuntActive) {
                stopColorHunt()
            } else {
                startColorHunt()
            }
        }

        binding.btnCloseColorHunt.setOnClickListener { stopColorHunt() }
        binding.btnHuntDone.setOnClickListener { stopColorHunt() }
        binding.btnHuntPlayAgain.setOnClickListener { startColorHunt(preserveRestore = true) }
        binding.btnHuntSkip.setOnClickListener {
            if (isColorHuntActive && !isColorHuntPausedForSummary) {
                huntAdvanceJob?.cancel()
                advanceHuntRound()
            }
        }

        binding.targetOverlayView.onSplitFractionChanged = { fraction ->
            if (viewModel.uiState.value.isAutoSweepEnabled) {
                viewModel.setAutoSweep(false)
            }
            currentSweepFraction = fraction
            viewModel.setSplitFraction(fraction)
        }

        binding.btnAutoSweep.setOnClickListener {
            viewModel.toggleAutoSweep()
        }

        binding.targetOverlayView.onColorSampleTap = { nx, ny ->
            if (isColorHuntActive) {
                handleColorHuntTap(nx, ny)
            } else {
                binding.cameraGlSurfaceView.sampleColorAt(nx, ny) { res ->
                    viewModel.updateColorInspectResult(res)
                }
            }
        }

        binding.colorInspectCard.setOnClickListener {
            binding.tvInspectExplanation.visibility =
                if (binding.tvInspectExplanation.isVisible) View.GONE else View.VISIBLE
        }

        binding.btnImportPhoto.setOnClickListener {
            pickPhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        binding.btnEyeChart.setOnClickListener {
            if (isSnellenChartActive) {
                isSnellenChartActive = false
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
                binding.cameraGlSurfaceView.clearStaticImage()
                viewModel.setStaticImageMode(false)
            } else {
                openSnellenEyeChart()
            }
        }

        binding.btnExitStaticPhoto.setOnClickListener {
            isSnellenChartActive = false
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
            binding.cameraGlSurfaceView.clearStaticImage()
            viewModel.setStaticImageMode(false)
        }

        binding.btnSettings.setOnClickListener {
            openBottomSheet(InfoSettingsBottomSheet.TAB_SETTINGS)
        }

        binding.btnModeInfo.setOnClickListener {
            openBottomSheet(InfoSettingsBottomSheet.TAB_INFO)
        }

        binding.btnThumbnail.setOnClickListener {
            openGalleryFragment()
        }

        binding.btnShutter.listener = object : ShutterButtonView.Listener {
            override fun onPhotoTap() {
                captureFromGlFbo()
            }

            override fun onVideoHoldStart() {
                startVideoRecording()
            }

            override fun onVideoHoldStop() {
                finishVideoRecording(openPreviewIfEnabled = true)
            }

            override fun onVideoProgressTick(elapsedMs: Long) {
                val secs = (elapsedMs / 1000L).toInt()
                val mins = secs / 60
                val rem = secs % 60
                binding.tvRecordingTimer.text = getString(R.string.recording_timer_format, mins, rem)
            }
        }

        binding.btnGrantPermission.setOnClickListener {
            val permanentlyDenied = hasRequestedCameraOnce &&
                !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            if (permanentlyDenied) {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            } else {
                hasRequestedCameraOnce = true
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    private fun observeBackStackForPreviewPause() {
        supportFragmentManager.addOnBackStackChangedListener {
            val overlayOpen = supportFragmentManager.backStackEntryCount > 0
            if (overlayOpen && !isGlPausedForOverlay) {
                isGlPausedForOverlay = true
                stopAutoSweepAnimator(persistFraction = true)
                captureOverlayBackdropAndPauseGl()
            } else if (!overlayOpen && isGlPausedForOverlay) {
                isGlPausedForOverlay = false
                GlassEffectHelper.clearBackdropBlur(binding.ivOverlayBlurBackdrop)
                binding.cameraGlSurfaceView.onResume()
                val st = viewModel.uiState.value
                if (st.isAutoSweepEnabled && st.splitViewEnabled && st.activeMode != VisionMode.NORMAL) {
                    startAutoSweepAnimatorIfNeeded()
                }
            }
        }
    }

    private fun captureOverlayBackdropAndPauseGl() {
        val surfaceView = binding.cameraGlSurfaceView
        val w = surfaceView.width
        val h = surfaceView.height
        if (w <= 0 || h <= 0) {
            surfaceView.onPause()
            return
        }
        val bmp = Bitmap.createBitmap(
            (w / 4).coerceAtLeast(1),
            (h / 4).coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        runCatching {
            PixelCopy.request(
                surfaceView,
                bmp,
                { result ->
                    if (isDestroyed || isFinishing) {
                        bmp.recycle()
                        return@request
                    }
                    if (result == PixelCopy.SUCCESS && supportFragmentManager.backStackEntryCount > 0) {
                        GlassEffectHelper.applyBackdropBlur(binding.ivOverlayBlurBackdrop, bmp)
                        binding.ivOverlayBlurBackdrop.visibility = View.VISIBLE
                    } else {
                        bmp.recycle()
                    }
                    if (isGlPausedForOverlay) {
                        surfaceView.onPause()
                    }
                },
                Handler(Looper.getMainLooper())
            )
        }.onFailure {
            bmp.recycle()
            surfaceView.onPause()
        }
    }

    private fun observeUiState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.permissionOverlay.visibility =
                        if (state.hasCameraPermission) View.GONE else View.VISIBLE

                    val mode = state.activeMode
                    binding.tvActiveMode.text = ShaderParams.formatModeBadge(mode, state.sliderValue)
                    carouselAdapter.setSelectedPosition(carouselAdapter.positionOf(mode))

                    updateSliderUi(mode, state.sliderValue)
                    maybeShowMicroTooltip(mode)

                    val isEagle = mode == VisionMode.EAGLE
                    val splitActive = state.splitViewEnabled && mode != VisionMode.NORMAL
                    val isStatic = state.isStaticImageMode

                    motionAnalyzer.isEnabled = isEagle && state.hasCameraPermission && !isStatic
                    binding.targetOverlayView.setTargetTrackingEnabled(isEagle && !isStatic)
                    binding.targetOverlayView.setGridEnabled(state.settings.gridLinesEnabled)

                    binding.btnAutoSweep.visibility = if (splitActive) View.VISIBLE else View.GONE
                    binding.btnAutoSweep.setText(
                        if (state.isAutoSweepEnabled) R.string.auto_sweep_on else R.string.auto_sweep_off
                    )
                    binding.btnAutoSweep.setTextColor(
                        ContextCompat.getColor(
                            this@MainActivity,
                            if (state.isAutoSweepEnabled) R.color.accent_blue else R.color.ink_primary
                        )
                    )

                    val activeSplitRatio = if (splitActive && state.isAutoSweepEnabled) {
                        currentSweepFraction
                    } else {
                        currentSweepFraction = state.splitFraction
                        state.splitFraction
                    }

                    binding.targetOverlayView.setSplitViewState(
                        enabled = splitActive,
                        fraction = activeSplitRatio,
                        rightModeLabel = mode.displayName
                    )
                    val inspectRes = state.colorInspectResult
                    val tapOverlayEnabled = state.colorInspectEnabled ||
                        (isColorHuntActive && !isColorHuntPausedForSummary)
                    val tapPoint = if (isColorHuntActive) {
                        lastHuntSamplePoint
                    } else {
                        inspectRes?.let { Pair(it.normX, it.normY) }
                    }
                    binding.targetOverlayView.setColorInspectState(
                        enabled = tapOverlayEnabled,
                        samplePoint = tapPoint
                    )

                    if (!isStatic) {
                        isSnellenChartActive = false
                    }
                    binding.btnExitStaticPhoto.visibility =
                        if (isStatic && !isSnellenChartActive) View.VISIBLE else View.GONE
                    binding.btnExitStaticPhoto.setText(R.string.exit_static_photo)
                    if (isSnellenChartActive) {
                        binding.btnEyeChart.setColorFilter(
                            ContextCompat.getColor(this@MainActivity, R.color.butter_yellow),
                            PorterDuff.Mode.MULTIPLY
                        )
                    } else {
                        binding.btnEyeChart.clearColorFilter()
                    }

                    binding.btnSplitView.alpha = if (state.splitViewEnabled) 1.0f else 0.96f
                    if (state.splitViewEnabled) {
                        binding.btnSplitView.setColorFilter(
                            ContextCompat.getColor(this@MainActivity, R.color.butter_yellow),
                            PorterDuff.Mode.MULTIPLY
                        )
                    } else {
                        binding.btnSplitView.clearColorFilter()
                    }
                    binding.btnColorInspect.alpha = if (state.colorInspectEnabled) 1.0f else 0.96f
                    if (state.colorInspectEnabled) {
                        binding.btnColorInspect.setColorFilter(
                            ContextCompat.getColor(this@MainActivity, R.color.butter_yellow),
                            PorterDuff.Mode.MULTIPLY
                        )
                    } else {
                        binding.btnColorInspect.clearColorFilter()
                    }

                    updateColorInspectCard(mode, state.colorInspectEnabled, inspectRes)

                    val requestedZoom = ShaderParams.targetFovZoomRatio(mode, state.sliderValue)
                    val digitalZoom = when {
                        isSnellenChartActive -> 1.0f
                        isStatic -> requestedZoom
                        else -> cameraController.applyHybridZoom(requestedZoom)
                    }
                    lastAppliedDigitalZoom = digitalZoom
                    binding.cameraGlSurfaceView.updateVisionState(
                        mode = mode,
                        sliderValue = state.sliderValue,
                        digitalZoom = digitalZoom,
                        splitViewEnabled = splitActive,
                        splitFraction = activeSplitRatio
                    )

                    if (splitActive && state.isAutoSweepEnabled) {
                        startAutoSweepAnimatorIfNeeded()
                    } else {
                        stopAutoSweepAnimator(persistFraction = false)
                    }

                    val inspectChangedParams = lastInspectMode != mode || lastInspectSlider != state.sliderValue
                    lastInspectMode = mode
                    lastInspectSlider = state.sliderValue
                    if (state.colorInspectEnabled && inspectRes != null && inspectChangedParams) {
                        binding.cameraGlSurfaceView.sampleColorAt(inspectRes.normX, inspectRes.normY) { refreshed ->
                            if (refreshed != null) {
                                viewModel.updateColorInspectResult(refreshed)
                            }
                        }
                    }

                    cameraController.setLensFacing(state.isFrontCamera)
                    cameraController.setFlashState(state.flashState)
                    cameraController.setTargetResolution(
                        state.settings.resolution.width,
                        state.settings.resolution.height
                    )

                    val flashAllowed = !state.isFrontCamera && !isStatic
                    binding.btnFlash.isEnabled = flashAllowed
                    binding.btnFlash.alpha = if (flashAllowed) 1.0f else 0.4f
                    binding.btnFlash.setImageResource(
                        when (state.flashState) {
                            FlashState.OFF -> R.drawable.ic_flash_off
                            FlashState.ON -> R.drawable.ic_flash_on
                            FlashState.AUTO -> R.drawable.ic_flash_auto
                        }
                    )

                    binding.btnShutter.isEnabled = (state.hasCameraPermission || isStatic) && !state.isCapturing
                    binding.btnFlipCamera.isEnabled = !state.isRecording && !isStatic
                    binding.btnFlipCamera.alpha = if (binding.btnFlipCamera.isEnabled) 1.0f else 0.4f
                    binding.btnSettings.isEnabled = !state.isRecording
                    binding.btnThumbnail.isEnabled = !state.isRecording
                    binding.btnImportPhoto.isEnabled = !state.isRecording
                    binding.tvRecordingTimer.visibility =
                        if (state.isRecording) View.VISIBLE else View.GONE

                    val draftFile = state.latestDraftFile
                    if (draftFile != null && draftFile.exists()) {
                        if (draftFile.absolutePath != lastLoadedThumbPath) {
                            lastLoadedThumbPath = draftFile.absolutePath
                            loadThumbnail(draftFile, state.latestDraftKind)
                        }
                    } else {
                        lastLoadedThumbPath = null
                        binding.btnThumbnail.setImageResource(R.drawable.ic_photo_placeholder)
                        binding.btnThumbnail.setColorFilter(
                            ContextCompat.getColor(this@MainActivity, R.color.white)
                        )
                        binding.ivVideoBadge.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun updateSliderUi(mode: VisionMode, storedValue: Float) {
        updatePresetChips(mode, storedValue)

        if (!mode.hasSlider) {
            binding.sliderContainer.animate().cancel()
            if (binding.sliderContainer.visibility == View.VISIBLE) {
                binding.sliderContainer.animate()
                    .alpha(0f)
                    .setDuration(140L)
                    .withEndAction { binding.sliderContainer.visibility = View.GONE }
                    .start()
            }
            return
        }

        binding.sliderContainer.animate().cancel()
        if (binding.sliderContainer.visibility != View.VISIBLE || binding.sliderContainer.alpha < 1f) {
            if (binding.sliderContainer.visibility != View.VISIBLE) {
                binding.sliderContainer.alpha = 0f
                binding.sliderContainer.visibility = View.VISIBLE
            }
            binding.sliderContainer.animate().alpha(1f).setDuration(160L).start()
        }

        val newFrom = ShaderParams.uiSliderMin(mode)
        val newTo = ShaderParams.uiSliderMax(mode)
        val newStep = ShaderParams.uiSliderStep(mode)
        val newUiVal = ShaderParams.uiSliderValueFromStored(mode, storedValue)

        isUpdatingSliderFromState = true
        binding.modeSlider.apply {
            stepSize = 0f
            valueFrom = min(valueFrom, newFrom)
            valueTo = max(valueTo, newTo)
            value = newUiVal
            valueFrom = newFrom
            valueTo = newTo
            stepSize = newStep
        }
        isUpdatingSliderFromState = false
    }

    private fun updatePresetChips(mode: VisionMode, storedValue: Float) {
        val presets = if (mode.hasSlider) ModeRepository.getPresets(mode) else emptyList()
        if (presets.isEmpty()) {
            lastPresetMode = mode
            binding.presetScrollView.animate().cancel()
            if (binding.presetScrollView.isVisible) {
                binding.presetScrollView.animate()
                    .alpha(0f)
                    .setDuration(140L)
                    .withEndAction { binding.presetScrollView.visibility = View.GONE }
                    .start()
            }
            return
        }

        binding.presetScrollView.animate().cancel()
        if (!binding.presetScrollView.isVisible || binding.presetScrollView.alpha < 1f) {
            if (!binding.presetScrollView.isVisible) {
                binding.presetScrollView.alpha = 0f
                binding.presetScrollView.visibility = View.VISIBLE
            }
            binding.presetScrollView.animate().alpha(1f).setDuration(160L).start()
        }

        if (lastPresetMode != mode) {
            lastPresetMode = mode
            binding.presetChipContainer.removeAllViews()
            binding.presetScrollView.scrollTo(0, 0)

            val hPad = dpToPx(14)
            val vPad = dpToPx(8)
            val gapPx = dpToPx(8)
            presets.forEachIndexed { index, preset ->
                val chip = TextView(this).apply {
                    text = preset.label
                    tag = preset.value
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(hPad, vPad, hPad, vPad)
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (index < presets.lastIndex) {
                            marginEnd = gapPx
                        }
                    }
                    setOnClickListener {
                        viewModel.updateSliderValue(preset.value)
                    }
                }
                binding.presetChipContainer.addView(chip)
            }
        }

        for (i in 0 until binding.presetChipContainer.childCount) {
            val chip = binding.presetChipContainer.getChildAt(i) as? TextView ?: continue
            val presetValue = chip.tag as? Float ?: continue
            stylePresetChip(chip, abs(presetValue - storedValue) < 0.05f)
        }
    }

    private fun stylePresetChip(chip: TextView, selected: Boolean) {
        chip.background = null
        chip.setTextColor(ContextCompat.getColor(this, R.color.white))
        chip.alpha = if (selected) 1.0f else 0.72f
        chip.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        chip.setShadowLayer(4f, 0f, 1.5f, 0xE618181B.toInt())
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun maybeShowMicroTooltip(mode: VisionMode) {
        if (lastTooltipMode == mode) return
        val isInitialBind = lastTooltipMode == null
        lastTooltipMode = mode
        if (isInitialBind) return

        tooltipJob?.cancel()
        binding.tvMicroTooltip.animate().cancel()
        binding.tvMicroTooltip.text = mode.shortFact
        binding.tvMicroTooltip.visibility = View.VISIBLE
        binding.tvMicroTooltip.alpha = 0f
        binding.tvMicroTooltip.animate().alpha(1f).setDuration(180L).start()

        tooltipJob = lifecycleScope.launch {
            delay(2500L)
            binding.tvMicroTooltip.animate().cancel()
            binding.tvMicroTooltip.animate()
                .alpha(0f)
                .setDuration(250L)
                .withEndAction { binding.tvMicroTooltip.visibility = View.GONE }
                .start()
        }
    }

    private fun captureFromGlFbo() {
        val state = viewModel.uiState.value
        val canCapture = state.hasCameraPermission || state.isStaticImageMode
        if (!canCapture || state.isCapturing || state.isRecording) return
        viewModel.setCapturing(true)

        val shouldAutoFlash = !state.isStaticImageMode &&
            state.flashState == FlashState.AUTO &&
            cameraController.canUseFlash() &&
            motionAnalyzer.isLowLight

        lifecycleScope.launch {
            if (shouldAutoFlash) {
                cameraController.setTemporaryTorch(true)
                delay(280L)
            }

            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                (!hasCameraPermission() && !viewModel.uiState.value.isStaticImageMode)
            ) {
                if (shouldAutoFlash) cameraController.restoreConfiguredFlash()
                viewModel.setCapturing(false)
                return@launch
            }

            if (viewModel.uiState.value.settings.shutterSoundEnabled) {
                runCatching { mediaActionSound.play(MediaActionSound.SHUTTER_CLICK) }
            }

            binding.cameraGlSurfaceView.capturePhoto { result ->
                if (shouldAutoFlash) {
                    cameraController.restoreConfiguredFlash()
                }
                result.onSuccess { bundle ->
                    val capturedMode = viewModel.uiState.value.activeMode
                    lifecycleScope.launch {
                        val savedPair = saveDraftPairToCache(
                            filtered = bundle.filteredBitmap,
                            human = bundle.humanBitmap,
                            mode = capturedMode
                        )
                        bundle.filteredBitmap.recycle()
                        bundle.humanBitmap?.recycle()
                        if (savedPair != null) {
                            val (savedFile, humanFile) = savedPair
                            viewModel.onDraftCaptured(savedFile, MediaKind.PHOTO)
                            val latest = viewModel.uiState.value
                            if (latest.settings.autoOpenPreview) {
                                openPreviewFragment(
                                    file = savedFile,
                                    kind = MediaKind.PHOTO,
                                    mode = capturedMode,
                                    humanCompanionFile = humanFile
                                )
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    R.string.captured_saved_draft,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            viewModel.setCapturing(false)
                            Toast.makeText(
                                this@MainActivity,
                                R.string.capture_failed,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }.onFailure {
                    viewModel.setCapturing(false)
                    Toast.makeText(this@MainActivity, R.string.capture_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun startVideoRecording() {
        val current = viewModel.uiState.value
        if (current.isStaticImageMode) {
            binding.btnShutter.resetRecordingVisuals()
            captureFromGlFbo()
            return
        }
        if (!hasCameraPermission() || videoEncoderHelper.isRecording) return

        // Prompt once for optional audio permission before first recording if not yet requested.
        if (!hasAudioPermission() && !hasRequestedAudioOnce) {
            hasRequestedAudioOnce = true
            binding.btnShutter.resetRecordingVisuals()
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val state = viewModel.uiState.value
        val draftDir = File(cacheDir, "drafts").apply { mkdirs() }
        val outFile = File(draftDir, "eyesim_vid_${state.activeMode.id}_${System.currentTimeMillis()}.mp4")
        val targetW = if (state.settings.resolution.width >= 1920) 1080 else 720
        val targetH = if (targetW == 1080) 1920 else 1280

        val surface = videoEncoderHelper.prepareAndStart(
            targetFile = outFile,
            width = targetW,
            height = targetH,
            withAudio = hasAudioPermission()
        )
        if (surface == null) {
            outFile.delete()
            binding.btnShutter.resetRecordingVisuals()
            Toast.makeText(this, R.string.video_record_failed, Toast.LENGTH_SHORT).show()
            return
        }

        binding.tvRecordingTimer.text = getString(R.string.recording_timer_format, 0, 0)
        viewModel.setRecording(true)
        if (state.settings.shutterSoundEnabled) {
            runCatching { mediaActionSound.play(MediaActionSound.START_VIDEO_RECORDING) }
        }
        binding.cameraGlSurfaceView.startRecordingSurface(
            surface = surface,
            width = videoEncoderHelper.activeWidth,
            height = videoEncoderHelper.activeHeight
        )
    }

    private fun finishVideoRecording(openPreviewIfEnabled: Boolean) {
        if (!videoEncoderHelper.isRecording) return
        val state = viewModel.uiState.value
        if (state.settings.shutterSoundEnabled) {
            runCatching { mediaActionSound.play(MediaActionSound.STOP_VIDEO_RECORDING) }
        }

        binding.cameraGlSurfaceView.stopRecordingSurface {
            val recordedFile = videoEncoderHelper.stopRecording()
            if (recordedFile != null) {
                viewModel.onDraftCaptured(recordedFile, MediaKind.VIDEO)
                if (openPreviewIfEnabled && viewModel.uiState.value.settings.autoOpenPreview) {
                    openPreviewFragment(
                        recordedFile,
                        MediaKind.VIDEO,
                        viewModel.uiState.value.activeMode
                    )
                }
            } else {
                viewModel.setRecording(false)
                Toast.makeText(this, R.string.video_too_short, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startAutoSweepAnimatorIfNeeded() {
        if (autoSweepAnimator != null || !ValueAnimator.areAnimatorsEnabled()) return
        autoSweepAnimator = ValueAnimator.ofFloat(0.15f, 0.85f).apply {
            duration = 2400L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val frac = anim.animatedValue as Float
                currentSweepFraction = frac
                val state = viewModel.uiState.value
                val mode = state.activeMode
                val splitActive = state.splitViewEnabled && mode != VisionMode.NORMAL
                if (!splitActive || isGlPausedForOverlay) return@addUpdateListener

                binding.targetOverlayView.setSplitViewState(
                    enabled = true,
                    fraction = frac,
                    rightModeLabel = mode.displayName
                )
                binding.cameraGlSurfaceView.updateVisionState(
                    mode = mode,
                    sliderValue = state.sliderValue,
                    digitalZoom = lastAppliedDigitalZoom,
                    splitViewEnabled = true,
                    splitFraction = frac
                )
            }
            start()
        }
    }

    private fun stopAutoSweepAnimator(persistFraction: Boolean) {
        if (autoSweepAnimator != null) {
            autoSweepAnimator?.cancel()
            autoSweepAnimator = null
            if (persistFraction) {
                viewModel.setSplitFraction(currentSweepFraction)
            }
        }
    }

    private fun smoothScrollCarouselToCenter(position: Int) {
        val scroller = object : LinearSmoothScroller(this) {
            override fun calculateDtToFit(
                viewStart: Int,
                viewEnd: Int,
                boxStart: Int,
                boxEnd: Int,
                snapPreference: Int
            ): Int {
                return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2)
            }
        }
        scroller.targetPosition = position
        carouselLayoutManager.startSmoothScroll(scroller)
    }

    private fun openPreviewFragment(
        file: File,
        kind: MediaKind,
        mode: VisionMode,
        humanCompanionFile: File? = null
    ) {
        if (supportFragmentManager.isStateSaved || supportFragmentManager.backStackEntryCount > 0) return
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.fade_in,
                android.R.anim.fade_out,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            .replace(
                R.id.previewContainer,
                PreviewFragment.newInstance(file, kind, mode, humanCompanionFile)
            )
            .addToBackStack("preview")
            .commit()
    }

    private fun openGalleryFragment() {
        if (supportFragmentManager.isStateSaved || supportFragmentManager.backStackEntryCount > 0) return
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.fade_in,
                android.R.anim.fade_out,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            .replace(R.id.previewContainer, GalleryFragment())
            .addToBackStack("gallery")
            .commit()
    }

    private fun openBottomSheet(initialTab: Int) {
        if (supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag("info_settings_sheet") != null) return
        InfoSettingsBottomSheet.newInstance(initialTab)
            .show(supportFragmentManager, "info_settings_sheet")
    }

    private suspend fun saveDraftPairToCache(
        filtered: Bitmap,
        human: Bitmap?,
        mode: VisionMode
    ): Pair<File, File?>? = withContext(Dispatchers.IO) {
        runCatching {
            val draftDir = File(cacheDir, "drafts").apply { mkdirs() }
            val ts = System.currentTimeMillis()
            val file = File(draftDir, "eyesim_${mode.id}_$ts.jpg")
            FileOutputStream(file).use { out ->
                filtered.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            val humanFile = human?.let { hBmp ->
                val companion = GalleryCore.humanCompanionFor(file)
                FileOutputStream(companion).use { out ->
                    hBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                companion
            }
            Pair(file, humanFile)
        }.getOrNull()
    }

    private fun loadThumbnail(file: File, kind: MediaKind) {
        lifecycleScope.launch(Dispatchers.IO) {
            val thumb: Bitmap? = if (kind == MediaKind.PHOTO) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            } else {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ThumbnailUtils.createVideoThumbnail(file, Size(256, 256), null)
                    } else {
                        @Suppress("DEPRECATION")
                        ThumbnailUtils.createVideoThumbnail(
                            file.absolutePath,
                            MediaStore.Images.Thumbnails.MINI_KIND
                        )
                    }
                }.getOrNull()
            }
            if (thumb != null) {
                withContext(Dispatchers.Main) {
                    binding.btnThumbnail.clearColorFilter()
                    binding.btnThumbnail.setImageBitmap(thumb)
                    binding.ivVideoBadge.visibility =
                        if (kind == MediaKind.VIDEO) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun checkAndRequestCameraPermission() {
        if (hasCameraPermission()) {
            viewModel.setCameraPermission(true)
        } else {
            hasRequestedCameraOnce = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun updateColorInspectCard(
        mode: VisionMode,
        enabled: Boolean,
        result: com.eyesim.visionshift.gl.ColorInspectResult?
    ) {
        if (!enabled || result == null) {
            binding.colorInspectCard.visibility = View.GONE
            return
        }
        binding.colorInspectCard.visibility = View.VISIBLE
        binding.tvInspectHuman.text =
            getString(R.string.inspect_color_format, result.humanName, result.humanHex)
        binding.tvInspectSimTitle.text = mode.displayName
        binding.tvInspectSim.text =
            getString(R.string.inspect_color_format, result.simulatedName, result.simulatedHex)

        applySwatchColor(binding.viewSwatchHuman, result.humanRgb)
        applySwatchColor(binding.viewSwatchSim, result.simulatedRgb)
        binding.tvInspectExplanation.text = com.eyesim.visionshift.gl.ColorInspectorCore.explainColorShift(
            mode = mode,
            sliderValue = viewModel.uiState.value.sliderValue,
            humanName = result.humanName,
            simulatedName = result.simulatedName
        )
    }

    private fun startColorHunt(preserveRestore: Boolean = false) {
        if (!preserveRestore && !isColorHuntActive) {
            val current = viewModel.uiState.value
            huntRestoreMode = current.activeMode
            huntRestoreSlider = current.sliderValue
        }
        val stateNow = viewModel.uiState.value
        if (stateNow.splitViewEnabled) {
            viewModel.toggleSplitView()
        }
        if (stateNow.colorInspectEnabled) {
            viewModel.toggleColorInspect()
        }

        huntTimerJob?.cancel()
        huntAdvanceJob?.cancel()
        isColorHuntActive = true
        isColorHuntPausedForSummary = false
        huntRoundIndex = 0
        huntScore = 0
        huntHits = 0
        huntRemainingSeconds = ColorHuntCore.INITIAL_SECONDS
        lastHuntSamplePoint = null

        binding.btnColorHunt.setColorFilter(
            ContextCompat.getColor(this, R.color.butter_yellow),
            PorterDuff.Mode.MULTIPLY
        )
        binding.colorHuntCard.visibility = View.VISIBLE
        binding.colorHuntPlayContainer.visibility = View.VISIBLE
        binding.colorHuntSummaryContainer.visibility = View.GONE
        binding.huntFeedbackRow.visibility = View.GONE

        bindCurrentHuntRound()

        huntTimerJob = lifecycleScope.launch {
            while (isColorHuntActive && !isColorHuntPausedForSummary && huntRemainingSeconds > 0) {
                delay(1000L)
                if (!isColorHuntActive || isColorHuntPausedForSummary) break
                huntRemainingSeconds = (huntRemainingSeconds - 1).coerceAtLeast(0)
                binding.tvHuntTimer.text = getString(R.string.hunt_time_format, huntRemainingSeconds)
                if (huntRemainingSeconds <= 0) {
                    showColorHuntSummary()
                }
            }
        }
    }

    private fun bindCurrentHuntRound() {
        val round = ColorHuntCore.rounds.getOrNull(huntRoundIndex) ?: run {
            showColorHuntSummary()
            return
        }
        lastHuntSamplePoint = null
        binding.targetOverlayView.setColorInspectState(enabled = true, samplePoint = null)
        binding.tvHuntRound.text = "${getString(R.string.hunt_badge)} • ${
            getString(R.string.hunt_round_format, round.number, ColorHuntCore.rounds.size)
        }"
        binding.tvHuntScore.text = getString(R.string.hunt_score_format, huntScore)
        binding.tvHuntTimer.text = getString(R.string.hunt_time_format, huntRemainingSeconds)
        binding.tvHuntPrompt.text = getString(R.string.hunt_find_format, round.target.displayName)
        binding.tvHuntLensInfo.text = getString(R.string.hunt_lens_format, round.lensLabel)
        applySwatchColor(binding.viewHuntTargetSwatch, round.target.swatchColor)
        binding.huntFeedbackRow.visibility = View.GONE

        viewModel.selectMode(round.lensMode)
        viewModel.updateSliderValue(round.lensSliderValue)
    }

    private fun handleColorHuntTap(nx: Float, ny: Float) {
        if (!isColorHuntActive || isColorHuntPausedForSummary || huntAdvanceJob?.isActive == true) {
            return
        }
        val round = ColorHuntCore.rounds.getOrNull(huntRoundIndex) ?: return
        lastHuntSamplePoint = Pair(nx, ny)
        binding.targetOverlayView.setColorInspectState(enabled = true, samplePoint = lastHuntSamplePoint)

        binding.cameraGlSurfaceView.sampleColorAt(nx, ny) { sample ->
            if (!isColorHuntActive || isColorHuntPausedForSummary || sample == null) return@sampleColorAt
            val feedback = ColorHuntCore.evaluateTap(round, sample, huntRemainingSeconds)
            binding.huntFeedbackRow.visibility = View.VISIBLE
            applySwatchColor(binding.viewHuntTapHuman, feedback.humanRgb)
            applySwatchColor(binding.viewHuntTapSim, feedback.simulatedRgb)
            binding.tvHuntFeedbackHeadline.text = feedback.headline
            binding.tvHuntFeedbackHeadline.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (feedback.isHit) R.color.ink_primary else R.color.signal_crimson
                )
            )
            binding.tvHuntFeedbackDetail.text = feedback.detail

            if (feedback.isHit) {
                huntScore += feedback.pointsEarned
                huntHits++
                huntRemainingSeconds += ColorHuntCore.HIT_TIME_BONUS_SECONDS
                binding.tvHuntScore.text = getString(R.string.hunt_score_format, huntScore)
                binding.tvHuntTimer.text = getString(R.string.hunt_time_format, huntRemainingSeconds)
                huntAdvanceJob?.cancel()
                huntAdvanceJob = lifecycleScope.launch {
                    delay(1100L)
                    if (isColorHuntActive && !isColorHuntPausedForSummary) {
                        advanceHuntRound()
                    }
                }
            }
        }
    }

    private fun advanceHuntRound() {
        if (huntRoundIndex < ColorHuntCore.rounds.lastIndex) {
            huntRoundIndex++
            bindCurrentHuntRound()
        } else {
            showColorHuntSummary()
        }
    }

    private fun showColorHuntSummary() {
        huntTimerJob?.cancel()
        huntAdvanceJob?.cancel()
        isColorHuntPausedForSummary = true
        lastHuntSamplePoint = null
        binding.targetOverlayView.setColorInspectState(enabled = false, samplePoint = null)
        binding.colorHuntPlayContainer.visibility = View.GONE
        binding.colorHuntSummaryContainer.visibility = View.VISIBLE
        binding.tvHuntSummaryTitle.text =
            ColorHuntCore.summaryHeadline(huntHits, ColorHuntCore.rounds.size)
        binding.tvHuntSummaryDetail.text =
            getString(R.string.hunt_summary_score_format, huntScore)
    }

    private fun stopColorHunt() {
        huntTimerJob?.cancel()
        huntAdvanceJob?.cancel()
        isColorHuntActive = false
        isColorHuntPausedForSummary = false
        lastHuntSamplePoint = null
        binding.colorHuntCard.visibility = View.GONE
        binding.btnColorHunt.clearColorFilter()
        binding.targetOverlayView.setColorInspectState(
            enabled = viewModel.uiState.value.colorInspectEnabled,
            samplePoint = null
        )
        huntRestoreMode?.let { prevMode ->
            viewModel.selectMode(prevMode)
            if (prevMode.hasSlider) {
                viewModel.updateSliderValue(huntRestoreSlider)
            }
        }
        huntRestoreMode = null
    }

    private fun applySwatchColor(view: View, rgbColor: Int) {
        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(rgbColor)
            setStroke((1.5f * resources.displayMetrics.density).toInt(), 0xFFCBD5E1.toInt())
        }
        view.background = drawable
    }

    private fun loadStaticPhotoFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            val decoded = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val maxSide = max(bounds.outWidth, bounds.outHeight)
                var sampleSize = 1
                while (maxSide / sampleSize > 1920) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val raw = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: return@runCatching null

                val orientation = contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL

                val matrix = Matrix()
                when (orientation) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                }
                if (!matrix.isIdentity) {
                    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                    if (rotated !== raw) raw.recycle()
                    rotated
                } else {
                    raw
                }
            }.getOrNull()

            withContext(Dispatchers.Main) {
                if (decoded != null) {
                    isSnellenChartActive = false
                    viewModel.setStaticImageMode(true)
                    binding.cameraGlSurfaceView.setStaticImage(decoded)
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        R.string.import_photo_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun openSnellenEyeChart() {
        val targetW = binding.cameraGlSurfaceView.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val targetH = binding.cameraGlSurfaceView.height.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels
        lifecycleScope.launch(Dispatchers.Default) {
            val chartBitmap = SnellenChartGenerator.createChartBitmap(targetW, targetH)
            withContext(Dispatchers.Main) {
                if (isDestroyed || isFinishing) {
                    chartBitmap.recycle()
                    return@withContext
                }
                isSnellenChartActive = true
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
                viewModel.setStaticImageMode(true)
                binding.cameraGlSurfaceView.setStaticImage(chartBitmap)
            }
        }
    }

    private fun cleanupStaleCacheFiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val cutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            listOf("drafts", "share").forEach { subDir ->
                File(cacheDir, subDir).listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < cutoffMs) {
                        file.delete()
                    }
                }
            }
            viewModel.refreshLatestDraftFromDir(File(cacheDir, "drafts"))
        }
    }
}
