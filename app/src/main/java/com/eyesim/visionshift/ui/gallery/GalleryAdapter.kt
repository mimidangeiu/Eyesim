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
 * 3-column grid adapter displaying captured session photos and videos with DiffUtil + LruCache.
 */
class GalleryAdapter(
    private val scope: CoroutineScope,
    private val onEntryClick: (GalleryEntry) -> Unit
) : ListAdapter<GalleryEntry, GalleryAdapter.GalleryViewHolder>(DIFF_CALLBACK) {

    private val thumbCache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun clearCache() {
        thumbCache.evictAll()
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

            binding.root.setOnClickListener {
                onEntryClick(entry)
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
