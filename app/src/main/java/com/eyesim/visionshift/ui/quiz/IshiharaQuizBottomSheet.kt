package com.eyesim.visionshift.ui.quiz

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.activityViewModels
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.databinding.BottomSheetIshiharaQuizBinding
import com.eyesim.visionshift.ui.camera.CameraViewModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Interactive 6-plate Ishihara-style educational mini-quiz with live cone-deficiency lens preview.
 */
class IshiharaQuizBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetIshiharaQuizBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CameraViewModel by activityViewModels()

    private val plates = IshiharaQuizCore.plates
    private val answers = arrayOfNulls<String>(plates.size)
    private var currentIndex: Int = 0

    override fun getTheme(): Int = R.style.ThemeOverlay_EyeSim_BottomSheet

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetIshiharaQuizBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }

        setupLensChips()
        setupOptionButtons()
        binding.btnQuizRetake.setOnClickListener { resetQuiz() }
        bindCurrentPlate()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun setupLensChips() {
        binding.chipGroupLensPreview.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: R.id.chipLensNormal
            val type = when (checkedId) {
                R.id.chipLensDeutan -> 1
                R.id.chipLensProtan -> 2
                R.id.chipLensTritan -> 3
                else -> 0
            }
            binding.ishiharaPlateView.setPreviewFilterType(type)
            binding.tvPlateExplanation.visibility = if (type != 0) View.VISIBLE else View.GONE
        }
    }

    private fun setupOptionButtons() {
        val buttons = listOf(
            binding.btnQuizOpt0,
            binding.btnQuizOpt1,
            binding.btnQuizOpt2,
            binding.btnQuizOpt3
        )
        buttons.forEachIndexed { idx, btn ->
            btn.setOnClickListener {
                val plate = plates[currentIndex]
                answers[currentIndex] = plate.options.getOrNull(idx)
                if (currentIndex < plates.lastIndex) {
                    currentIndex++
                    bindCurrentPlate()
                } else {
                    showResults()
                }
            }
        }
    }

    private fun bindCurrentPlate() {
        binding.quizQuestionContainer.visibility = View.VISIBLE
        binding.quizResultContainer.visibility = View.GONE

        val plate = plates[currentIndex]
        binding.tvQuizProgress.text = getString(R.string.quiz_progress_format, currentIndex + 1, plates.size)
        binding.ishiharaPlateView.setPlate(plate)
        binding.chipGroupLensPreview.check(R.id.chipLensNormal)
        binding.ishiharaPlateView.setPreviewFilterType(0)
        binding.tvPlateExplanation.text = plate.explanation
        binding.tvPlateExplanation.visibility = View.GONE

        val buttons = listOf(
            binding.btnQuizOpt0,
            binding.btnQuizOpt1,
            binding.btnQuizOpt2,
            binding.btnQuizOpt3
        )
        buttons.forEachIndexed { idx, btn ->
            val label = plate.options.getOrNull(idx)
            if (label != null) {
                btn.visibility = View.VISIBLE
                btn.text = label
            } else {
                btn.visibility = View.GONE
            }
        }
    }

    private fun showResults() {
        binding.quizQuestionContainer.visibility = View.GONE
        binding.quizResultContainer.visibility = View.VISIBLE
        binding.tvQuizProgress.text = getString(R.string.quiz_done_badge)

        val diagnosis = IshiharaQuizCore.evaluateQuiz(answers.toList())
        binding.tvResultScore.text = diagnosis.scoreText
        binding.tvResultTitle.text = diagnosis.title
        binding.tvResultSummary.text = diagnosis.summary

        val recType = diagnosis.recommendedColorBlindType
        if (recType != null) {
            binding.btnApplySuggestedMode.visibility = View.VISIBLE
            binding.btnApplySuggestedMode.text = getString(R.string.quiz_try_simulation)
            binding.btnApplySuggestedMode.setOnClickListener {
                viewModel.selectMode(VisionMode.HUMAN_COLORBLIND)
                viewModel.updateSliderValue(recType.toFloat())
                dismiss()
            }
        } else {
            binding.btnApplySuggestedMode.visibility = View.VISIBLE
            binding.btnApplySuggestedMode.text = getString(R.string.quiz_explore_deutan)
            binding.btnApplySuggestedMode.setOnClickListener {
                viewModel.selectMode(VisionMode.HUMAN_COLORBLIND)
                viewModel.updateSliderValue(1f)
                dismiss()
            }
        }
    }

    private fun resetQuiz() {
        answers.fill(null)
        currentIndex = 0
        bindCurrentPlate()
    }

    companion object {
        const val TAG = "IshiharaQuizBottomSheet"

        fun newInstance(): IshiharaQuizBottomSheet = IshiharaQuizBottomSheet()
    }
}
