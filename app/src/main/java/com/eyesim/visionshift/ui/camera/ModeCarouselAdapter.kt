package com.eyesim.visionshift.ui.camera

import android.animation.ValueAnimator
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.databinding.ItemVisionModeBinding

/**
 * Horizontal carousel adapter for selecting VisionMode items with center focus scaling.
 */
class ModeCarouselAdapter(
    private val modes: List<VisionMode>,
    private val onItemClick: (position: Int, mode: VisionMode) -> Unit
) : RecyclerView.Adapter<ModeCarouselAdapter.ModeViewHolder>() {

    private var selectedPosition: Int = 0

    fun setSelectedPosition(position: Int) {
        if (position !in modes.indices || position == selectedPosition) return
        val previous = selectedPosition
        selectedPosition = position
        notifyItemChanged(previous)
        notifyItemChanged(selectedPosition)
    }

    fun positionOf(mode: VisionMode): Int = modes.indexOf(mode).coerceAtLeast(0)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ModeViewHolder {
        val binding = ItemVisionModeBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ModeViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ModeViewHolder, position: Int) {
        holder.bind(modes[position], position == selectedPosition)
    }

    override fun getItemCount(): Int = modes.size

    inner class ModeViewHolder(
        private val binding: ItemVisionModeBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(mode: VisionMode, isSelected: Boolean) {
            binding.ivModeIcon.setImageResource(iconResFor(mode))
            binding.ivModeIcon.contentDescription = mode.displayName
            binding.ivModeIcon.setBackgroundResource(
                if (isSelected) R.drawable.bg_mode_item_selected else R.drawable.bg_mode_item_normal
            )
            val targetScale = if (isSelected) 1.2f else 0.9f
            val targetAlpha = if (isSelected) 1.0f else 0.58f
            binding.ivModeIcon.animate().cancel()
            if (ValueAnimator.areAnimatorsEnabled()) {
                binding.ivModeIcon.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .alpha(targetAlpha)
                    .setDuration(160L)
                    .start()
            } else {
                binding.ivModeIcon.scaleX = targetScale
                binding.ivModeIcon.scaleY = targetScale
                binding.ivModeIcon.alpha = targetAlpha
            }

            binding.root.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onItemClick(pos, modes[pos])
                }
            }
        }

        private fun iconResFor(mode: VisionMode): Int = when (mode) {
            VisionMode.NORMAL -> R.drawable.ic_mode_normal
            VisionMode.MYOPIA -> R.drawable.ic_mode_myopia
            VisionMode.HYPEROPIA -> R.drawable.ic_mode_hyperopia
            VisionMode.ASTIGMATISM -> R.drawable.ic_mode_astigmatism
            VisionMode.HUMAN_COLORBLIND -> R.drawable.ic_mode_colorblind
            VisionMode.GLAUCOMA -> R.drawable.ic_mode_glaucoma
            VisionMode.AMD -> R.drawable.ic_mode_amd
            VisionMode.DOG -> R.drawable.ic_mode_dog
            VisionMode.CAT -> R.drawable.ic_mode_cat
            VisionMode.FLY -> R.drawable.ic_mode_fly
            VisionMode.EAGLE -> R.drawable.ic_mode_eagle
            VisionMode.SNAKE -> R.drawable.ic_mode_snake
        }
    }
}
