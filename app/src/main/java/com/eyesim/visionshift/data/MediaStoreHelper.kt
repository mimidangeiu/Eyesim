package com.eyesim.visionshift.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.eyesim.visionshift.data.model.VisionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class MediaKind {
    PHOTO,
    VIDEO
}

/**
 * Handles draft storage, optional mode watermark rendering, MediaStore export, and FileProvider URIs.
 */
object MediaStoreHelper {

    suspend fun savePhotoToGallery(
        context: Context,
        draftFile: File,
        mode: VisionMode,
        withWatermark: Boolean
    ): Uri? = withContext(Dispatchers.IO) {
        if (!draftFile.exists()) return@withContext null
        val fileName = "EyeSim_${mode.id}_${System.currentTimeMillis()}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/EyeSim")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "EyeSim"
                ).apply { mkdirs() }
                put(MediaStore.Images.Media.DATA, File(dir, fileName).absolutePath)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        val success = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                if (withWatermark) {
                    val raw = BitmapFactory.decodeFile(draftFile.absolutePath)
                    if (raw != null) {
                        val watermarked = applyWatermark(raw, mode)
                        watermarked.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        if (watermarked !== raw) watermarked.recycle()
                        raw.recycle()
                    } else {
                        FileInputStream(draftFile).use { it.copyTo(out) }
                    }
                } else {
                    FileInputStream(draftFile).use { it.copyTo(out) }
                }
            } ?: error("Cannot open MediaStore output stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        }.isSuccess

        if (!success) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        }
        uri
    }

    suspend fun saveVideoToGallery(
        context: Context,
        draftFile: File,
        mode: VisionMode
    ): Uri? = withContext(Dispatchers.IO) {
        if (!draftFile.exists()) return@withContext null
        val fileName = "EyeSim_${mode.id}_${System.currentTimeMillis()}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/EyeSim")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "EyeSim"
                ).apply { mkdirs() }
                put(MediaStore.Video.Media.DATA, File(dir, fileName).absolutePath)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        val success = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(draftFile).use { it.copyTo(out) }
            } ?: error("Cannot open MediaStore video stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        }.isSuccess

        if (!success) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        }
        uri
    }

    suspend fun prepareShareUri(
        context: Context,
        draftFile: File,
        mediaKind: MediaKind,
        mode: VisionMode,
        withWatermark: Boolean
    ): Uri? = withContext(Dispatchers.IO) {
        if (!draftFile.exists()) return@withContext null
        val shareTarget = if (mediaKind == MediaKind.PHOTO && withWatermark) {
            val raw = BitmapFactory.decodeFile(draftFile.absolutePath) ?: return@withContext null
            val watermarked = applyWatermark(raw, mode)
            val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
            val outFile = File(shareDir, "share_${mode.id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                watermarked.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (watermarked !== raw) watermarked.recycle()
            raw.recycle()
            outFile
        } else {
            draftFile
        }

        runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareTarget
            )
        }.getOrNull()
    }

    fun applyWatermark(source: Bitmap, mode: VisionMode): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val label = "${mode.displayName} • EyeSim"
        val textSize = (result.width * 0.032f).coerceIn(22f, 52f)
        val padH = textSize * 0.85f
        val padV = textSize * 0.45f
        val margin = textSize * 0.9f

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            isFakeBoldText = true
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 15, 23, 42)
            style = Paint.Style.FILL
        }

        val textWidth = textPaint.measureText(label)
        val fm = textPaint.fontMetrics
        val textHeight = fm.descent - fm.ascent

        val pillRect = RectF(
            result.width - margin - textWidth - padH * 2,
            result.height - margin - textHeight - padV * 2,
            result.width - margin,
            result.height - margin
        )
        canvas.drawRoundRect(pillRect, textSize * 0.7f, textSize * 0.7f, bgPaint)
        canvas.drawText(
            label,
            pillRect.left + padH,
            pillRect.bottom - padV - fm.descent,
            textPaint
        )
        return result
    }

    /**
     * Builds a clean white-framed Before/After vertical collage comparing Human Vision (top)
     * with the active VisionMode (bottom).
     */
    fun createBeforeAfterCollage(
        humanBitmap: Bitmap,
        filteredBitmap: Bitmap,
        mode: VisionMode
    ): Bitmap {
        val targetW = filteredBitmap.width.coerceAtMost(1080)
        val panelH = ((filteredBitmap.height.toFloat() / filteredBitmap.width.coerceAtLeast(1)) * (targetW * 0.5f))
            .toInt()
            .coerceIn(320, 960)
        val pad = (targetW * 0.03f).toInt().coerceAtLeast(16)
        val gap = (pad * 0.75f).toInt()
        val totalW = targetW
        val panelW = totalW - pad * 2
        val totalH = pad * 2 + panelH * 2 + gap

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val topDest = RectF(pad.toFloat(), pad.toFloat(), (pad + panelW).toFloat(), (pad + panelH).toFloat())
        val botTop = (pad + panelH + gap).toFloat()
        val botDest = RectF(pad.toFloat(), botTop, (pad + panelW).toFloat(), botTop + panelH)

        drawCenterCroppedBitmap(canvas, humanBitmap, topDest)
        drawCenterCroppedBitmap(canvas, filteredBitmap, botDest)

        drawPanelBadge(canvas, "Human Eye", topDest.left + 16f, topDest.top + 16f, totalW)
        drawPanelBadge(canvas, "${mode.displayName} • EyeSim", botDest.left + 16f, botDest.top + 16f, totalW)
        return out
    }

    private fun drawCenterCroppedBitmap(canvas: Canvas, src: Bitmap, dest: RectF) {
        val srcAspect = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dstAspect = dest.width() / dest.height().coerceAtLeast(1f)
        val srcRect = if (srcAspect > dstAspect) {
            val cropW = (src.height * dstAspect).toInt()
            val x = ((src.width - cropW) / 2).coerceAtLeast(0)
            android.graphics.Rect(x, 0, x + cropW, src.height)
        } else {
            val cropH = (src.width / dstAspect).toInt()
            val y = ((src.height - cropH) / 2).coerceAtLeast(0)
            android.graphics.Rect(0, y, src.width, y + cropH)
        }
        canvas.drawBitmap(src, srcRect, dest, null)
    }

    private fun drawPanelBadge(canvas: Canvas, text: String, x: Float, y: Float, refWidth: Int) {
        val textSize = (refWidth * 0.032f).coerceIn(22f, 40f)
        val padH = textSize * 0.7f
        val padV = textSize * 0.35f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            this.textSize = textSize
            isFakeBoldText = true
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            style = Paint.Style.FILL
        }
        val tw = textPaint.measureText(text)
        val fm = textPaint.fontMetrics
        val th = fm.descent - fm.ascent
        val rect = RectF(x, y, x + tw + padH * 2, y + th + padV * 2)
        canvas.drawRoundRect(rect, textSize * 0.6f, textSize * 0.6f, bgPaint)
        canvas.drawText(text, rect.left + padH, rect.bottom - padV - fm.descent, textPaint)
    }
}
