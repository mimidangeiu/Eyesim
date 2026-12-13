package com.eyesim.visionshift.ui.camera

import com.eyesim.visionshift.data.model.FlashState
import com.eyesim.visionshift.data.model.VisionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraViewModelTest {

    @Test
    fun `selectMode resets sliderValue to mode default`() {
        val vm = CameraViewModel()
        vm.selectMode(VisionMode.MYOPIA)
        assertEquals(VisionMode.MYOPIA, vm.uiState.value.activeMode)
        assertEquals(VisionMode.MYOPIA.sliderDefault, vm.uiState.value.sliderValue, 0.001f)
    }

    @Test
    fun `updateSliderValue clamps within active mode bounds`() {
        val vm = CameraViewModel()
        vm.selectMode(VisionMode.EAGLE)
        vm.updateSliderValue(20f)
        assertEquals(VisionMode.EAGLE.sliderMax, vm.uiState.value.sliderValue, 0.001f)

        vm.updateSliderValue(0.1f)
        assertEquals(VisionMode.EAGLE.sliderMin, vm.uiState.value.sliderValue, 0.001f)
    }

    @Test
    fun `toggleCameraLens turns off flash when switching to front camera`() {
        val vm = CameraViewModel()
        vm.cycleFlashState()
        assertEquals(FlashState.ON, vm.uiState.value.flashState)

        vm.toggleCameraLens()
        assertTrue(vm.uiState.value.isFrontCamera)
        assertEquals(FlashState.OFF, vm.uiState.value.flashState)

        vm.cycleFlashState()
        assertEquals(FlashState.OFF, vm.uiState.value.flashState)

        vm.toggleCameraLens()
        assertFalse(vm.uiState.value.isFrontCamera)
    }

    @Test
    fun `toggleSplitView and setSplitFraction clamp within 0_15 to 0_85`() {
        val vm = CameraViewModel()
        assertFalse(vm.uiState.value.splitViewEnabled)

        vm.toggleSplitView()
        assertTrue(vm.uiState.value.splitViewEnabled)

        vm.setSplitFraction(0.02f)
        assertEquals(0.15f, vm.uiState.value.splitFraction, 0.001f)

        vm.setSplitFraction(0.99f)
        assertEquals(0.85f, vm.uiState.value.splitFraction, 0.001f)
    }

    @Test
    fun `markDraftSaved and clearDraftIfMatches track saved draft state`() {
        val vm = CameraViewModel()
        val file = java.io.File("draft_sample.jpg")
        vm.onDraftCaptured(file)
        assertFalse(vm.isDraftSaved(file))

        vm.markDraftSaved(file)
        assertTrue(vm.isDraftSaved(file))

        vm.clearDraftIfMatches(file)
        assertFalse(vm.isDraftSaved(file))
        assertEquals(null, vm.uiState.value.latestDraftFile)
    }

    @Test
    fun `toggleAutoSweep requires splitView and non-normal mode`() {
        val vm = CameraViewModel()
        vm.selectMode(VisionMode.DOG)

        // Cannot enable auto-sweep when splitView is off.
        vm.toggleAutoSweep()
        assertFalse(vm.uiState.value.isAutoSweepEnabled)

        vm.toggleSplitView()
        vm.toggleAutoSweep()
        assertTrue(vm.uiState.value.isAutoSweepEnabled)

        // Switching to NORMAL disables auto-sweep automatically.
        vm.selectMode(VisionMode.NORMAL)
        assertFalse(vm.uiState.value.isAutoSweepEnabled)
    }
}
