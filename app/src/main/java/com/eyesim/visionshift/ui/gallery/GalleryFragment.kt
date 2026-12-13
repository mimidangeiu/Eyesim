package com.eyesim.visionshift.ui.gallery

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.eyesim.visionshift.R
import com.eyesim.visionshift.databinding.FragmentGalleryBinding
import com.eyesim.visionshift.ui.preview.PreviewFragment
import java.io.File

/**
 * In-app gallery overlay showing all captured photos/videos from the current session with filters.
 */
class GalleryFragment : Fragment() {

    private var _binding: FragmentGalleryBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: GalleryAdapter
    private var currentFilter = GalleryFilter.ALL
    private var allEntries: List<GalleryEntry> = emptyList()

    private val backStackListener = FragmentManager.OnBackStackChangedListener {
        if (isAdded && _binding != null) {
            reloadDrafts()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGalleryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        applyInsets()

        adapter = GalleryAdapter(viewLifecycleOwner.lifecycleScope) { entry ->
            openEntryPreview(entry)
        }
        binding.rvGalleryGrid.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvGalleryGrid.adapter = adapter

        binding.btnGalleryBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            currentFilter = when (checkedIds.firstOrNull()) {
                R.id.chipPhotos -> GalleryFilter.PHOTOS
                R.id.chipVideos -> GalleryFilter.VIDEOS
                else -> GalleryFilter.ALL
            }
            applyFilter()
        }

        parentFragmentManager.addOnBackStackChangedListener(backStackListener)

        reloadDrafts()
    }

    override fun onResume() {
        super.onResume()
        reloadDrafts()
    }

    override fun onDestroyView() {
        parentFragmentManager.removeOnBackStackChangedListener(backStackListener)
        adapter.clearCache()
        _binding = null
        super.onDestroyView()
    }

    private fun applyInsets() {
        val baseTop = binding.galleryTopBar.paddingTop
        val baseBottom = binding.rvGalleryGrid.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.galleryRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.galleryTopBar.updatePadding(top = baseTop + bars.top)
            binding.rvGalleryGrid.updatePadding(bottom = baseBottom + bars.bottom)
            insets
        }
    }

    private fun reloadDrafts() {
        val draftDir = File(requireContext().cacheDir, "drafts")
        val files = draftDir.listFiles()?.toList().orEmpty()
        allEntries = GalleryCore.buildEntries(files)
        applyFilter()
    }

    private fun applyFilter() {
        val filtered = GalleryCore.filterEntries(allEntries, currentFilter)
        adapter.submitList(filtered)
        binding.tvGalleryEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openEntryPreview(entry: GalleryEntry) {
        if (parentFragmentManager.isStateSaved) return
        parentFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.fade_in,
                android.R.anim.fade_out,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            .add(
                R.id.previewContainer,
                PreviewFragment.newInstance(
                    file = entry.file,
                    kind = entry.kind,
                    mode = entry.mode,
                    humanCompanionFile = entry.humanCompanionFile
                )
            )
            .addToBackStack("gallery_preview")
            .commit()
    }
}
