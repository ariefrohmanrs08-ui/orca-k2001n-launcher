package com.orca.k2001n.launcher.ui

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import com.orca.k2001n.launcher.R
import kotlin.math.min

/**
 * Masking squircle gaya iOS (~24% corner radius) menggunakan ViewOutlineProvider bawaan Android.
 * Sangat ringan (tanpa alokasi Bitmap ekstra maupun blur real-time), cocok untuk RAM 1GB/2GB.
 */
object SquircleOutlineProvider : ViewOutlineProvider() {

    private const val SQUIRCLE_RADIUS_RATIO = 0.24f

    override fun getOutline(view: View, outline: Outline) {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return
        val radius = min(w, h) * SQUIRCLE_RADIUS_RATIO
        outline.setRoundRect(0, 0, w, h, radius)
    }

    fun applyMask(container: View, enabled: Boolean, useCardBackground: Boolean = true) {
        if (enabled) {
            if (useCardBackground) {
                container.setBackgroundResource(R.drawable.bg_squircle_app_mask)
            }
            container.outlineProvider = this
            container.clipToOutline = true
        } else {
            container.background = null
            container.outlineProvider = ViewOutlineProvider.BACKGROUND
            container.clipToOutline = false
        }
    }
}
