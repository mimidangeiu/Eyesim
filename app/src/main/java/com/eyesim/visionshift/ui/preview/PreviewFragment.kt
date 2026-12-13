package com.eyesim.visionshift.ui.preview

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.MediaStoreHelper
import com.eyesim.visionshift.data.model.VisionMode
import com.eyesim.visionshift.databinding.FragmentPreviewBinding
import com.eyesim.visionshift.ui.camera.CameraViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Full-screen preview overlay for inspecting, saving, sharing, or deleting captured photos,
 * videos, and Before/After collages.
 */
class PreviewFragment : Fragment() {

    private var _binding: FragmentPreviewBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CameraViewModel by activityViewModels()

    private var exoPlayer: ExoPlayer? = null
    private var scaleFactor: Float = 1.0f
    private var panX: Float = 0f
    private var panY: Float = 0f
    private var isAlreadySavedSingle: Boolean = false
    private var isAlreadySavedCollage: Boolean = false
    private var isCollageActive: Boolean = false

    private var baseDraftFile: File? = null
    private var humanCompanionFile: File? = null
    private var generatedCollageFile: File? = null
    private var pendingSaveArgs: Triple<File, MediaKind, VisionMode>? = null

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSaveArgs
        pendingSaveArgs = null
        if (granted && pending != null) {
            saveActiveMedia(pending.first, pending.second, pending.third)
        } else if (!granted) {
            Toast.makeText(
                requireContext(),
                R.string.storage_permission_required,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPreviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val filePath = requireArguments().getString(ARG_FILE_PATH) ?: run {
            closePreview()
            return
        }
        val mediaKind = MediaKind.valueOf(
            requireArguments().getString(ARG_MEDIA_KIND) ?: MediaKind.PHOTO.name
        )
        val mode = VisionMode.entries.firstOrNull {
            it.id == requireArguments().getString(ARG_MODE_ID)
        } ?: VisionMode.NORMAL
        val file = File(filePath)
        if (!file.exists()) {
            closePreview()
            return
        }

        baseDraftFile = file
        val humanPath = requireArguments().getString(ARG_HUMAN_PATH)
        humanCompanionFile = humanPath?.let { File(it) }?.takeIf { it.exists() }

        applyInsets()
        binding.tvPreviewModeBadge.text = mode.displayName

        isAlreadySavedSingle = viewModel.isDraftSaved(file)
        refreshSaveButtonState()

        if (mediaKind == MediaKind.PHOTO) {
            setupPhotoPreview(file)
            setupCollageButtonIfAvailable(file, mode)
        } else {
            setupVideoPreview(file)
        }

        binding.btnPreviewBack.setOnClickListener { closePreview() }

        binding.btnPreviewSave.setOnClickListener {
            val activeFile = activeExportFile()
            val alreadySaved = if (isCollageActive) isAlreadySavedCollage else isAlreadySavedSingle
            if (alreadySaved) return@setOnClickListener
            if (needsLegacyWritePermission()) {
                pendingSaveArgs = Triple(activeFile, mediaKind, mode)
                legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveActiveMedia(activeFile, mediaKind, mode)
            }
        }

        binding.btnPreviewShare.setOnClickListener {
            shareDraft(activeExportFile(), mediaKind, mode)
        }

        binding.btnPreviewDelete.setOnClickListener {
            confirmDelete(file)
        }
    }

    override fun onPause() {
        super.onPause()
        exoPlayer?.pause()
    }

    override fun onDestroyView() {
        exoPlayer?.release()
        exoPlayer = null
        _binding = null
        super.onDestroyView()
    }

    private fun activeExportFile(): File {
        val collage = generatedCollageFile
        return if (isCollageActive && collage != null && collage.exists()) {
            collage
        } else {
            baseDraftFile!!
        }
    }

    private fun refreshSaveButtonState() {
        val saved = if (isCollageActive) isAlreadySavedCollage else isAlreadySavedSingle
        if (saved) {
            binding.tvSaveLabel.setText(R.string.action_saved)
            binding.btnPreviewSave.isEnabled = false
            binding.btnPreviewSave.alpha = 0.6f
        } else {
            binding.tvSaveLabel.setText(R.string.action_save)
            binding.btnPreviewSave.isEnabled = true
            binding.btnPreviewSave.alpha = 1.0f
        }
    }

    private fun setupCollageButtonIfAvailable(filteredFile: File, mode: VisionMode) {
        val humanFile = humanCompanionFile
        if (humanFile == null || mode == VisionMode.NORMAL) {
            binding.btnToggleCollage.visibility = View.GONE
            return
        }
        binding.btnToggleCollage.visibility = View.VISIBLE
        binding.btnToggleCollage.setOnClickListener {
            toggleBeforeAfterCollage(filteredFile, humanFile, mode)
        }
    }

    private fun toggleBeforeAfterCollage(filteredFile: File, humanFile: File, mode: VisionMode) {
        if (isCollageActive) {
            isCollageActive = false
            binding.btnToggleCollage.setText(R.string.collage_toggle)
            binding.btnToggleCollage.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.ink_primary)
            )
            refreshSaveButtonState()
            displayPhotoFile(filteredFile)
            return
        }

        val existingCollage = generatedCollageFile
        if (existingCollage != null && existingCollage.exists()) {
            isCollageActive = true
            binding.btnToggleCollage.setText(R.string.collage_active)
            binding.btnToggleCollage.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.accent_blue)
            )
            refreshSaveButtonState()
            displayPhotoFile(existingCollage)
            return
        }

        binding.btnToggleCollage.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val collageFile = runCatching {
                val humanBmp = BitmapFactory.decodeFile(humanFile.absolutePath)
                val filteredBmp = BitmapFactory.decodeFile(filteredFile.absolutePath)
                if (humanBmp == null || filteredBmp == null) {
                    humanBmp?.recycle()
                    filteredBmp?.recycle()
                    return@runCatching null
                }
                val collage = MediaStoreHelper.createBeforeAfterCollage(humanBmp, filteredBmp, mode)
                humanBmp.recycle()
                filteredBmp.recycle()

                val outFile = File(filteredFile.parentFile, "collage_${filteredFile.name}")
                FileOutputStream(outFile).use { out ->
                    collage.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                collage.recycle()
                outFile
            }.getOrNull()

            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                binding.btnToggleCollage.isEnabled = true
                if (collageFile != null && collageFile.exists()) {
                    generatedCollageFile = collageFile
                    isCollageActive = true
                    binding.btnToggleCollage.setText(R.string.collage_active)
                    binding.btnToggleCollage.setTextColor(
                        ContextCompat.getColor(requireContext(), R.color.accent_blue)
                    )
                    refreshSaveButtonState()
                    displayPhotoFile(collageFile)
                }
            }
        }
    }

    private fun applyInsets() {
        val baseTop = binding.previewTopBar.paddingTop
        val baseBottom = binding.previewBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.previewRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.previewTopBar.updatePadding(top = baseTop + bars.top)
            binding.previewBottomBar.updatePadding(bottom = baseBottom + bars.bottom)
            insets
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPhotoPreview(file: File) {
        binding.ivPreviewPhoto.visibility = View.VISIBLE
        binding.playerView.visibility = View.GONE
        displayPhotoFile(file)

        val scaleDetector = ScaleGestureDetector(
            requireContext(),
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    scaleFactor = (scaleFactor * detector.scaleFactor).coerceIn(1.0f, 4.0f)
                    if (scaleFactor <= 1.01f) {
                        scaleFactor = 1.0f
                        panX = 0f
                        panY = 0f
                    }
                    applyPhotoTransform()
                    return true
                }
            }
        )

        val gestureDetector = GestureDetector(
            requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float
                ): Boolean {
                    if (scaleFactor <= 1.01f) return false
                    panX -= distanceX
                    panY -= distanceY
                    applyPhotoTransform()
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (scaleFactor > 1.05f) {
                        scaleFactor = 1.0f
                        panX = 0f
                        panY = 0f
                    } else {
                        scaleFactor = 2.2f
                    }
                    applyPhotoTransform()
                    return true
                }
            }
        )

        binding.ivPreviewPhoto.setOnTouchListener { v, event ->
            val scaled = scaleDetector.onTouchEvent(event)
            val scrolled = gestureDetector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP && !scaleDetector.isInProgress) {
                v.performClick()
            }
            scaled || scrolled || true
        }
    }

    private fun applyPhotoTransform() {
        val view = binding.ivPreviewPhoto
        val maxPanX = (view.width * (scaleFactor - 1f) * 0.5f).coerceAtLeast(0f)
        val maxPanY = (view.height * (scaleFactor - 1f) * 0.5f).coerceAtLeast(0f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)
        view.scaleX = scaleFactor
        view.scaleY = scaleFactor
        view.translationX = panX
        view.translationY = panY
    }

    private fun displayPhotoFile(file: File) {
        scaleFactor = 1.0f
        panX = 0f
        panY = 0f
        binding.ivPreviewPhoto.scaleX = 1.0f
        binding.ivPreviewPhoto.scaleY = 1.0f
        binding.ivPreviewPhoto.translationX = 0f
        binding.ivPreviewPhoto.translationY = 0f
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            withContext(Dispatchers.Main) {
                if (_binding != null && bitmap != null) {
                    binding.ivPreviewPhoto.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun setupVideoPreview(file: File) {
        binding.ivPreviewPhoto.visibility = View.GONE
        binding.playerView.visibility = View.VISIBLE

        val player = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            repeatMode = Player.REPEAT_MODE_ALL
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            R.string.video_playback_error,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            })
            prepare()
            playWhenReady = true
        }
        exoPlayer = player
        binding.playerView.player = player
        binding.playerView.setOnClickListener {
            if (player.isPlaying) player.pause() else player.play()
        }
    }

    private fun saveActiveMedia(file: File, mediaKind: MediaKind, mode: VisionMode) {
        // Collages already render mode badge directly onto the white frame.
        val watermark = viewModel.uiState.value.settings.watermarkEnabled && !isCollageActive
        viewLifecycleOwner.lifecycleScope.launch {
            val savedUri = if (mediaKind == MediaKind.PHOTO) {
                MediaStoreHelper.savePhotoToGallery(requireContext(), file, mode, watermark)
            } else {
                MediaStoreHelper.saveVideoToGallery(requireContext(), file, mode)
            }
            if (_binding == null) return@launch
            if (savedUri != null) {
                if (isCollageActive) {
                    isAlreadySavedCollage = true
                } else {
                    isAlreadySavedSingle = true
                    viewModel.markDraftSaved(file)
                }
                refreshSaveButtonState()
                Toast.makeText(requireContext(), R.string.saved_to_gallery, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareDraft(file: File, mediaKind: MediaKind, mode: VisionMode) {
        val watermark = viewModel.uiState.value.settings.watermarkEnabled && !isCollageActive
        viewLifecycleOwner.lifecycleScope.launch {
            val uri = MediaStoreHelper.prepareShareUri(
                context = requireContext(),
                draftFile = file,
                mediaKind = mediaKind,
                mode = mode,
                withWatermark = watermark
            )
            if (_binding == null) return@launch
            if (uri == null) {
                Toast.makeText(requireContext(), R.string.share_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val mimeType = if (mediaKind == MediaKind.PHOTO) "image/jpeg" else "video/mp4"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.action_share)))
        }
    }

    private fun confirmDelete(file: File) {
        if (!isAlreadySavedSingle && !isAlreadySavedCollage) {
            deleteDraftAndClose(file)
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_confirm_title)
            .setMessage(R.string.delete_confirm_message)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                deleteDraftAndClose(file)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteDraftAndClose(file: File) {
        file.delete()
        humanCompanionFile?.delete()
        generatedCollageFile?.delete()
        File(file.parentFile, "collage_${file.name}").delete()
        viewModel.clearDraftIfMatches(file)
        file.parentFile?.let { viewModel.refreshLatestDraftFromDir(it) }
        closePreview()
    }

    private fun needsLegacyWritePermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
    }

    private fun closePreview() {
        parentFragmentManager.popBackStack()
    }

    companion object {
        private const val ARG_FILE_PATH = "arg_file_path"
        private const val ARG_MEDIA_KIND = "arg_media_kind"
        private const val ARG_MODE_ID = "arg_mode_id"
        private const val ARG_HUMAN_PATH = "arg_human_path"

        fun newInstance(
            file: File,
            kind: MediaKind,
            mode: VisionMode,
            humanCompanionFile: File? = null
        ): PreviewFragment {
            return PreviewFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FILE_PATH, file.absolutePath)
                    putString(ARG_MEDIA_KIND, kind.name)
                    putString(ARG_MODE_ID, mode.id)
                    humanCompanionFile?.let { putString(ARG_HUMAN_PATH, it.absolutePath) }
                }
            }
        }
    }
}
