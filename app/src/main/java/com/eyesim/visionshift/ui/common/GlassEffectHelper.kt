package com.eyesim.visionshift.ui.common

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Configures BottomSheetDialog windows and full-screen overlay backdrops with
 * translucent frosted white-gray glass and real background blur (Android 12+).
 */
object GlassEffectHelper {

    fun applyFrostedGlass(dialog: Dialog?, blurRadiusPx: Int = 64) {
        if (dialog == null) return

        fun applyNow() {
            (dialog as? BottomSheetDialog)?.apply {
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
                    sheet.background = null
                    sheet.backgroundTintList = null
                }
            }
            val window = dialog.window ?: return
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setDimAmount(0.04f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = blurRadiusPx
                }
            }
        }

        applyNow()
        dialog.setOnShowListener { applyNow() }
    }

    fun applyBackdropBlur(imageView: ImageView, sourceBitmap: Bitmap) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            imageView.setImageBitmap(sourceBitmap)
            imageView.setRenderEffect(
                RenderEffect.createBlurEffect(48f, 48f, Shader.TileMode.CLAMP)
            )
        } else {
            val tinyW = (sourceBitmap.width / 8).coerceAtLeast(16)
            val tinyH = (sourceBitmap.height / 8).coerceAtLeast(16)
            val downscaled = Bitmap.createScaledBitmap(sourceBitmap, tinyW, tinyH, true)
            val blurred = Bitmap.createScaledBitmap(
                downscaled,
                sourceBitmap.width.coerceAtLeast(1),
                sourceBitmap.height.coerceAtLeast(1),
                true
            )
            if (downscaled !== sourceBitmap) downscaled.recycle()
            imageView.setImageBitmap(blurred)
        }
    }

    fun clearBackdropBlur(imageView: ImageView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            imageView.setRenderEffect(null)
        }
        imageView.setImageDrawable(null)
        imageView.visibility = View.GONE
    }
}
