package com.eyesim.visionshift.ui.camera

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.model.FlashState
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.data.prefs.AppSettings
import com.eyesim.visionshift.data.prefs.CameraResolution
import com.eyesim.visionshift.data.prefs.SettingsManager
import com.eyesim.visionshift.gl.ColorInspectResult
import com.eyesim.visionshift.ui.gallery.GalleryCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class CameraUiState(
    val activeMode: VisionMode = VisionMode.NORMAL,
    val sliderValue: Float = VisionMode.NORMAL.sliderDefault,
    val isFrontCamera: Boolean = false,
    val flashState: FlashState = FlashState.OFF,
    val hasCameraPermission: Boolean = false,
    val isCapturing: Boolean = false,
    val isRecording: Boolean = false,
    val splitViewEnabled: Boolean = false,
    val splitFraction: Float = 0.5f,
    val isAutoSweepEnabled: Boolean = false,
    val colorInspectEnabled: Boolean = false,
    val colorInspectResult: ColorInspectResult? = null,
    val isStaticImageMode: Boolean = false,
    val latestDraftFile: File? = null,
    val latestDraftKind: MediaKind = MediaKind.PHOTO,
    val savedDraftPaths: Set<String> = emptySet(),
    val settings: AppSettings = AppSettings()
)

/**
 * Holds UI state for the single-activity camera workspace and synchronizes DataStore settings.
 */
class CameraViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var settingsManager: SettingsManager? = null

    fun attachSettingsManager(manager: SettingsManager) {
        if (settingsManager != null) return
        settingsManager = manager
        viewModelScope.launch {
            manager.settingsFlow.collect { appSettings ->
                _uiState.update { it.copy(settings = appSettings) }
            }
        }
    }

    fun setCameraPermission(granted: Boolean) {
        _uiState.update { it.copy(hasCameraPermission = granted) }
    }

    fun selectMode(mode: VisionMode) {
        _uiState.update {
            it.copy(
                activeMode = mode,
                sliderValue = mode.sliderDefault,
                isAutoSweepEnabled = if (mode == VisionMode.NORMAL) false else it.isAutoSweepEnabled
            )
        }
    }

    fun updateSliderValue(value: Float) {
        _uiState.update { state ->
            val mode = state.activeMode
            val clamped = value.coerceIn(mode.sliderMin, mode.sliderMax)
            state.copy(sliderValue = clamped)
        }
    }

    fun toggleCameraLens() {
        _uiState.update { state ->
            val nextFront = !state.isFrontCamera
            state.copy(
                isFrontCamera = nextFront,
                flashState = if (nextFront) FlashState.OFF else state.flashState
            )
        }
    }

    fun cycleFlashState() {
        _uiState.update { state ->
            if (state.isFrontCamera) {
                state
            } else {
                state.copy(flashState = state.flashState.next())
            }
        }
    }

    fun setCapturing(capturing: Boolean) {
        _uiState.update { it.copy(isCapturing = capturing) }
    }

    fun setRecording(recording: Boolean) {
        _uiState.update { it.copy(isRecording = recording) }
    }

    fun toggleSplitView() {
        _uiState.update {
            val next = !it.splitViewEnabled
            it.copy(
                splitViewEnabled = next,
                isAutoSweepEnabled = if (next) it.isAutoSweepEnabled else false
            )
        }
    }

    fun setSplitFraction(fraction: Float) {
        _uiState.update { it.copy(splitFraction = fraction.coerceIn(0.15f, 0.85f)) }
    }

    fun toggleAutoSweep() {
        _uiState.update {
            if (!it.splitViewEnabled || it.activeMode == VisionMode.NORMAL) {
                it.copy(isAutoSweepEnabled = false)
            } else {
                it.copy(isAutoSweepEnabled = !it.isAutoSweepEnabled)
            }
        }
    }

    fun setAutoSweep(enabled: Boolean) {
        _uiState.update { it.copy(isAutoSweepEnabled = enabled) }
    }

    fun toggleColorInspect() {
        _uiState.update {
            val next = !it.colorInspectEnabled
            it.copy(
                colorInspectEnabled = next,
                colorInspectResult = if (next) it.colorInspectResult else null
            )
        }
    }

    fun updateColorInspectResult(result: ColorInspectResult?) {
        _uiState.update { it.copy(colorInspectResult = result) }
    }

    fun setStaticImageMode(enabled: Boolean) {
        _uiState.update { it.copy(isStaticImageMode = enabled) }
    }

    fun onDraftCaptured(file: File, kind: MediaKind = MediaKind.PHOTO) {
        _uiState.update {
            it.copy(
                isCapturing = false,
                isRecording = false,
                latestDraftFile = file,
                latestDraftKind = kind
            )
        }
    }

    fun clearDraftIfMatches(file: File) {
        _uiState.update { state ->
            val updatedSaved = state.savedDraftPaths - file.absolutePath
            if (state.latestDraftFile?.absolutePath == file.absolutePath) {
                state.copy(latestDraftFile = null, savedDraftPaths = updatedSaved)
            } else {
                state.copy(savedDraftPaths = updatedSaved)
            }
        }
    }

    fun markDraftSaved(file: File) {
        _uiState.update { state ->
            state.copy(savedDraftPaths = state.savedDraftPaths + file.absolutePath)
        }
    }

    fun isDraftSaved(file: File): Boolean = file.absolutePath in _uiState.value.savedDraftPaths

    fun refreshLatestDraftFromDir(draftDir: File) {
        val entries = GalleryCore.buildEntries(draftDir.listFiles()?.toList().orEmpty())
        val latest = entries.firstOrNull()
        _uiState.update {
            it.copy(
                latestDraftFile = latest?.file,
                latestDraftKind = latest?.kind ?: MediaKind.PHOTO
            )
        }
    }

    fun setResolution(resolution: CameraResolution) {
        viewModelScope.launch { settingsManager?.setResolution(resolution) }
    }

    fun setShutterSound(enabled: Boolean) {
        viewModelScope.launch { settingsManager?.setShutterSound(enabled) }
    }

    fun setGridLines(enabled: Boolean) {
        viewModelScope.launch { settingsManager?.setGridLines(enabled) }
    }

    fun setAutoPreview(enabled: Boolean) {
        viewModelScope.launch { settingsManager?.setAutoPreview(enabled) }
    }

    fun setWatermark(enabled: Boolean) {
        viewModelScope.launch { settingsManager?.setWatermark(enabled) }
    }
}
