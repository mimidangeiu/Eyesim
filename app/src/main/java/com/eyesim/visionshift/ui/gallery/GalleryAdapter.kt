package com.eyesim.visionshift.ui.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.eyesim.visionshift.R
import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.databinding.ItemGalleryMediaBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3-column grid adapter displaying captured session photos and videos with DiffUtil, LruCache,
 * and zero-flicker partial payload multi-selection.
 */
class GalleryAdapter(
    private val scope: CoroutineScope,
    private val onEntryClick: (GalleryEntry) -> Unit,
    private val onEntryLongClick: (GalleryEntry) -> Unit
) : ListAdapter<GalleryEntry, GalleryAdapter.GalleryViewHolder>(DIFF_CALLBACK) {

    private var selectionMode: Boolean = false
    private var selectedPaths: Set<String> = emptySet()

    private val thumbCache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun clearCache() {
        thumbCache.evictAll()
    }

    fun updateSelection(inSelectionMode: Boolean, selected: Set<String>) {
        if (selectionMode == inSelectionMode && selectedPaths == selected) return
        selectionMode = inSelectionMode
        selectedPaths = selected
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GalleryViewHolder {
        val binding = ItemGalleryMediaBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return GalleryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GalleryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: GalleryViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            holder.bindSelection(getItem(position))
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class GalleryViewHolder(
        private val binding: ItemGalleryMediaBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var boundPath: String? = null

        fun bind(entry: GalleryEntry) {
            val path = entry.file.absolutePath
            boundPath = path
            binding.root.clipToOutline = true
            binding.tvGridModeBadge.text = entry.mode.displayName
            binding.ivGridVideoBadge.visibility =
                if (entry.kind == MediaKind.VIDEO) View.VISIBLE else View.GONE
            val typeLabel = binding.root.context.getString(
                if (entry.kind == MediaKind.VIDEO) R.string.gallery_type_video else R.string.gallery_type_photo
            )
            binding.root.contentDescription = binding.root.context.getString(
                R.string.cd_gallery_item,
                typeLabel,
                entry.mode.displayName
            )

            val cached = thumbCache.get(path)
            if (cached != null && !cached.isRecycled) {
                binding.ivGridThumb.setImageBitmap(cached)
            } else {
                binding.ivGridThumb.setImageBitmap(null)
                scope.launch(Dispatchers.IO) {
                    val thumb = decodeThumb(entry)
                    if (thumb != null) {
                        thumbCache.put(path, thumb)
                        withContext(Dispatchers.Main) {
                            if (boundPath == path && !thumb.isRecycled) {
                                binding.ivGridThumb.setImageBitmap(thumb)
                            }
                        }
                    }
                }
            }

            bindSelection(entry)

            binding.root.setOnClickListener {
                onEntryClick(entry)
            }
            binding.root.setOnLongClickListener {
                onEntryLongClick(entry)
                true
            }
        }

        fun bindSelection(entry: GalleryEntry) {
            if (!selectionMode) {
                binding.viewSelectionScrim.visibility = View.GONE
                binding.ivSelectCheck.visibility = View.GONE
                binding.ivGridThumb.scaleX = 1f
                binding.ivGridThumb.scaleY = 1f
                return
            }
            val isSelected = entry.file.absolutePath in selectedPaths
            binding.ivSelectCheck.visibility = View.VISIBLE
            if (isSelected) {
                binding.viewSelectionScrim.visibility = View.VISIBLE
                binding.ivSelectCheck.setBackgroundResource(R.drawable.bg_select_checked)
                binding.ivSelectCheck.setImageResource(R.drawable.ic_check)
                binding.ivGridThumb.scaleX = 0.94f
                binding.ivGridThumb.scaleY = 0.94f
            } else {
                binding.viewSelectionScrim.visibility = View.GONE
                binding.ivSelectCheck.setBackgroundResource(R.drawable.bg_select_unchecked)
                binding.ivSelectCheck.setImageDrawable(null)
                binding.ivGridThumb.scaleX = 1f
                binding.ivGridThumb.scaleY = 1f
            }
        }

        private fun decodeThumb(entry: GalleryEntry): Bitmap? {
            return if (entry.kind == MediaKind.PHOTO) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(entry.file.absolutePath, opts)
            } else {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ThumbnailUtils.createVideoThumbnail(entry.file, Size(256, 256), null)
                    } else {
                        @Suppress("DEPRECATION")
                        ThumbnailUtils.createVideoThumbnail(
                            entry.file.absolutePath,
                            MediaStore.Images.Thumbnails.MINI_KIND
                        )
                    }
                }.getOrNull()
            }
        }
    }

    companion object {
        private const val MAX_CACHE_BYTES = 8 * 1024 * 1024 // 8 MB thumbnail cache
        private const val PAYLOAD_SELECTION = "payload_selection"

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<GalleryEntry>() {
            override fun areItemsTheSame(oldItem: GalleryEntry, newItem: GalleryEntry): Boolean {
                return oldItem.file.absolutePath == newItem.file.absolutePath
            }

            override fun areContentsTheSame(oldItem: GalleryEntry, newItem: GalleryEntry): Boolean {
                return oldItem == newItem
            }
        }
    }
}
