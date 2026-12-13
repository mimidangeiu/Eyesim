package com.eyesim.visionshift.ui.sheet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.data.prefs.CameraResolution
import com.eyesim.visionshift.data.repository.ModeRepository
import com.eyesim.visionshift.databinding.BottomSheetInfoSettingsBinding
import com.eyesim.visionshift.ui.camera.CameraViewModel
import com.eyesim.visionshift.ui.common.GlassEffectHelper
import com.eyesim.visionshift.ui.quiz.IshiharaQuizBottomSheet
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

/**
 * Seamless BottomSheet overlay that renders either the pure Settings panel
 * or the active mode's Educational Info panel depending on how it was opened.
 */
class InfoSettingsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetInfoSettingsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CameraViewModel by activityViewModels()
    private var isBindingSettings = false

    override fun getTheme(): Int = R.style.ThemeOverlay_EyeSim_BottomSheet

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetInfoSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        GlassEffectHelper.applyFrostedGlass(dialog)
        binding.btnCloseSheet.setOnClickListener { dismiss() }

        val initialTab = requireArguments().getInt(ARG_INITIAL_TAB, TAB_INFO)
        showSingleSection(initialTab)

        setupSettingsListeners()
        binding.btnOpenColorQuiz.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            if (fm.findFragmentByTag(IshiharaQuizBottomSheet.TAG) == null) {
                IshiharaQuizBottomSheet.newInstance().show(fm, IshiharaQuizBottomSheet.TAG)
            }
        }
        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        GlassEffectHelper.applyFrostedGlass(dialog)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun showSingleSection(section: Int) {
        val showInfo = section == TAB_INFO
        binding.tvSheetSettingsTitle.visibility = if (showInfo) View.GONE else View.VISIBLE
        binding.infoContainer.visibility = if (showInfo) View.VISIBLE else View.GONE
        binding.settingsContainer.visibility = if (showInfo) View.GONE else View.VISIBLE
    }

    private fun setupSettingsListeners() {
        binding.rgResolution.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingSettings) return@setOnCheckedChangeListener
            val res = if (checkedId == R.id.rb1080p) {
                CameraResolution.FHD_1080P
            } else {
                CameraResolution.HD_720P
            }
            viewModel.setResolution(res)
        }

        binding.switchShutterSound.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingSettings) viewModel.setShutterSound(isChecked)
        }
        binding.switchGridLines.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingSettings) viewModel.setGridLines(isChecked)
        }
        binding.switchAutoPreview.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingSettings) viewModel.setAutoPreview(isChecked)
        }
        binding.switchWatermark.setOnCheckedChangeListener { _, isChecked ->
            if (!isBindingSettings) viewModel.setWatermark(isChecked)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    val info = ModeRepository.getEducationalInfo(state.activeMode)
                    binding.tvInfoModeTitle.text = info.mode.displayName
                    binding.tvInfoComparison.text = info.comparisonWithHuman
                    binding.tvInfoMechanism.text = info.scientificMechanism
                    binding.tvInfoFunFact.text = info.funFact

                    val m = info.metrics
                    binding.tvMetricAcuity.text = m.acuityLabel
                    binding.pbMetricAcuity.progress = m.acuityScore
                    binding.tvMetricColor.text = m.colorLabel
                    binding.pbMetricColor.progress = m.colorScore
                    binding.tvMetricFov.text = m.fovLabel
                    binding.pbMetricFov.progress = m.fovScore
                    binding.tvMetricNight.text = m.nightLabel
                    binding.pbMetricNight.progress = m.nightScore
                    binding.btnOpenColorQuiz.visibility =
                        if (state.activeMode == VisionMode.HUMAN_COLORBLIND) View.VISIBLE else View.GONE

                    val settings = state.settings
                    isBindingSettings = true
                    binding.rgResolution.check(
                        if (settings.resolution == CameraResolution.FHD_1080P) {
                            R.id.rb1080p
                        } else {
                            R.id.rb720p
                        }
                    )
                    binding.switchShutterSound.isChecked = settings.shutterSoundEnabled
                    binding.switchGridLines.isChecked = settings.gridLinesEnabled
                    binding.switchAutoPreview.isChecked = settings.autoOpenPreview
                    binding.switchWatermark.isChecked = settings.watermarkEnabled
                    isBindingSettings = false
                }
            }
        }
    }

    companion object {
        const val TAB_INFO = 0
        const val TAB_SETTINGS = 1
        private const val ARG_INITIAL_TAB = "arg_initial_tab"

        fun newInstance(initialTab: Int): InfoSettingsBottomSheet {
            return InfoSettingsBottomSheet().apply {
                arguments = Bundle().apply {
                    putInt(ARG_INITIAL_TAB, initialTab)
                }
            }
        }
    }
}
