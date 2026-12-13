package com.eyesim.visionshift.ui.gallery

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.MediaStoreHelper
import com.eyesim.visionshift.databinding.FragmentGalleryBinding
import com.eyesim.visionshift.ui.camera.CameraViewModel
import com.eyesim.visionshift.ui.preview.PreviewFragment
import kotlinx.coroutines.launch
import java.io.File

/**
 * In-app gallery overlay showing all captured photos/videos from the current session with
 * type filters, long-press/button multi-selection, and batch Save / Delete actions.
 */
class GalleryFragment : Fragment() {

    private var _binding: FragmentGalleryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CameraViewModel by activityViewModels()

    private lateinit var adapter: GalleryAdapter
    private var currentFilter = GalleryFilter.ALL
    private var allEntries: List<GalleryEntry> = emptyList()
    private var visibleEntries: List<GalleryEntry> = emptyList()

    private var selectionMode: Boolean = false
    private var selectedPaths: Set<String> = emptySet()
    private var isBatchSaving: Boolean = false
    private var pendingSaveEntries: List<GalleryEntry>? = null
    private var gridBaseBottomPad: Int = 0
    private var lastSystemBottomInset: Int = 0

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSaveEntries
        pendingSaveEntries = null
        if (granted && pending != null && _binding != null) {
            executeBatchSave(pending)
        } else if (!granted && isAdded) {
            Toast.makeText(requireContext(), R.string.storage_permission_required, Toast.LENGTH_SHORT).show()
        }
    }

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            exitSelectionMode()
        }
    }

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
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backPressedCallback)

        adapter = GalleryAdapter(
            scope = viewLifecycleOwner.lifecycleScope,
            onEntryClick = { entry ->
                if (selectionMode) {
                    toggleItemSelection(entry)
                } else {
                    openEntryPreview(entry)
                }
            },
            onEntryLongClick = { entry ->
                if (!selectionMode) {
                    selectionMode = true
                }
                toggleItemSelection(entry)
            }
        )
        binding.rvGalleryGrid.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvGalleryGrid.adapter = adapter

        binding.btnGalleryBack.setOnClickListener {
            if (selectionMode) {
                exitSelectionMode()
            } else {
                parentFragmentManager.popBackStack()
            }
        }

        binding.btnGallerySelectAction.setOnClickListener {
            if (!selectionMode) {
                if (visibleEntries.isNotEmpty()) {
                    selectionMode = true
                    updateSelectionUi()
                }
            } else {
                val allVisibleSelected = visibleEntries.isNotEmpty() &&
                    visibleEntries.all { it.file.absolutePath in selectedPaths }
                selectedPaths = if (allVisibleSelected) {
                    emptySet()
                } else {
                    GalleryCore.selectAllPaths(visibleEntries)
                }
                updateSelectionUi()
            }
        }

        binding.btnBatchSave.setOnClickListener {
            if (!isBatchSaving) {
                saveSelectedEntries()
            }
        }

        binding.btnBatchDelete.setOnClickListener {
            if (!isBatchSaving) {
                confirmBatchDelete()
            }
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
        gridBaseBottomPad = binding.rvGalleryGrid.paddingBottom
        val batchBaseBottomMargin = (binding.galleryBatchBar.layoutParams as? ViewGroup.MarginLayoutParams)
            ?.bottomMargin ?: 0
        ViewCompat.setOnApplyWindowInsetsListener(binding.galleryRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            lastSystemBottomInset = bars.bottom
            binding.galleryTopBar.updatePadding(top = baseTop + bars.top)
            updateGridBottomPadding()
            binding.galleryBatchBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = batchBaseBottomMargin + bars.bottom
            }
            insets
        }
    }

    private fun updateGridBottomPadding() {
        val batchExtra = if (binding.galleryBatchBar.visibility == View.VISIBLE) {
            (84 * resources.displayMetrics.density).toInt()
        } else {
            0
        }
        binding.rvGalleryGrid.updatePadding(bottom = gridBaseBottomPad + lastSystemBottomInset + batchExtra)
    }

    private fun reloadDrafts() {
        val draftDir = File(requireContext().cacheDir, "drafts")
        val files = draftDir.listFiles()?.toList().orEmpty()
        allEntries = GalleryCore.buildEntries(files)
        applyFilter()
    }

    private fun applyFilter() {
        visibleEntries = GalleryCore.filterEntries(allEntries, currentFilter)
        selectedPaths = GalleryCore.pruneSelection(selectedPaths, visibleEntries)
        if (visibleEntries.isEmpty() && selectionMode) {
            selectionMode = false
        }
        adapter.submitList(visibleEntries) {
            if (_binding != null) {
                updateSelectionUi()
            }
        }
        binding.tvGalleryEmpty.visibility = if (visibleEntries.isEmpty()) View.VISIBLE else View.GONE
        updateSelectionUi()
    }

    private fun toggleItemSelection(entry: GalleryEntry) {
        selectedPaths = GalleryCore.toggleSelection(selectedPaths, entry.file.absolutePath)
        updateSelectionUi()
    }

    private fun exitSelectionMode() {
        selectionMode = false
        selectedPaths = emptySet()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        backPressedCallback.isEnabled = selectionMode
        adapter.updateSelection(selectionMode, selectedPaths)

        if (!selectionMode) {
            binding.btnGalleryBack.setImageResource(R.drawable.ic_back)
            binding.btnGalleryBack.contentDescription = getString(R.string.cd_back)
            binding.tvGalleryTitle.setText(R.string.gallery_title)
            binding.btnGallerySelectAction.visibility =
                if (visibleEntries.isNotEmpty()) View.VISIBLE else View.GONE
            binding.btnGallerySelectAction.setText(R.string.gallery_select)
            binding.galleryBatchBar.visibility = View.GONE
            updateGridBottomPadding()
            return
        }

        binding.btnGalleryBack.setImageResource(R.drawable.ic_close)
        binding.btnGalleryBack.contentDescription = getString(R.string.cd_close)
        binding.tvGalleryTitle.text = getString(R.string.gallery_selected_count, selectedPaths.size)
        binding.btnGallerySelectAction.visibility =
            if (visibleEntries.isNotEmpty()) View.VISIBLE else View.GONE

        val allSelected = visibleEntries.isNotEmpty() &&
            visibleEntries.all { it.file.absolutePath in selectedPaths }
        binding.btnGallerySelectAction.setText(
            if (allSelected) R.string.gallery_clear_selection else R.string.gallery_select_all
        )

        val count = selectedPaths.size
        binding.galleryBatchBar.visibility = if (count > 0) View.VISIBLE else View.GONE
        updateGridBottomPadding()
        binding.tvBatchSaveLabel.text = getString(R.string.gallery_batch_save_format, count)
        binding.tvBatchDeleteLabel.text = getString(R.string.gallery_batch_delete_format, count)
        binding.btnBatchSave.isEnabled = !isBatchSaving
        binding.btnBatchDelete.isEnabled = !isBatchSaving
    }

    private fun selectedEntriesList(): List<GalleryEntry> {
        return visibleEntries.filter { it.file.absolutePath in selectedPaths }
    }

    private fun saveSelectedEntries() {
        val targets = selectedEntriesList()
        if (targets.isEmpty()) return
        if (needsLegacyWritePermission()) {
            pendingSaveEntries = targets
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        executeBatchSave(targets)
    }

    private fun executeBatchSave(targets: List<GalleryEntry>) {
        isBatchSaving = true
        binding.btnBatchSave.isEnabled = false
        binding.btnBatchDelete.isEnabled = false
        val watermark = viewModel.uiState.value.settings.watermarkEnabled
        val ctx = requireContext().applicationContext

        viewLifecycleOwner.lifecycleScope.launch {
            var savedCount = 0
            targets.forEachIndexed { index, entry ->
                if (_binding != null) {
                    binding.tvBatchSaveLabel.text =
                        getString(R.string.gallery_batch_saving, index + 1, targets.size)
                }
                val uri = if (entry.kind == MediaKind.PHOTO) {
                    MediaStoreHelper.savePhotoToGallery(ctx, entry.file, entry.mode, watermark)
                } else {
                    MediaStoreHelper.saveVideoToGallery(ctx, entry.file, entry.mode)
                }
                if (uri != null) {
                    savedCount++
                    viewModel.markDraftSaved(entry.file)
                }
            }

            isBatchSaving = false
            if (_binding == null || !isAdded) return@launch

            val toastMsg = if (savedCount == targets.size) {
                getString(R.string.gallery_batch_saved_count, savedCount)
            } else {
                getString(R.string.gallery_batch_saved_partial, savedCount, targets.size)
            }
            Toast.makeText(requireContext(), toastMsg, Toast.LENGTH_SHORT).show()
            exitSelectionMode()
        }
    }

    private fun confirmBatchDelete() {
        val targets = selectedEntriesList()
        if (targets.isEmpty()) return
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.gallery_batch_delete_title, targets.size))
            .setMessage(getString(R.string.gallery_batch_delete_message, targets.size))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                performBatchDelete(targets)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun performBatchDelete(targets: List<GalleryEntry>) {
        val deletedCount = GalleryCore.deleteEntries(targets)
        targets.forEach { entry ->
            viewModel.clearDraftIfMatches(entry.file)
        }
        val draftDir = File(requireContext().cacheDir, "drafts")
        viewModel.refreshLatestDraftFromDir(draftDir)
        if (isAdded) {
            Toast.makeText(
                requireContext(),
                getString(R.string.gallery_batch_deleted_count, deletedCount),
                Toast.LENGTH_SHORT
            ).show()
        }
        exitSelectionMode()
        reloadDrafts()
    }

    private fun needsLegacyWritePermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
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
