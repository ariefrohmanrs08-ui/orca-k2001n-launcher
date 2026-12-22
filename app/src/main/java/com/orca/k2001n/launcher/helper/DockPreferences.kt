package com.orca.k2001n.launcher.helper

import android.content.Context
import android.content.SharedPreferences

/**
 * Menyimpan paket aplikasi untuk 4 slot Quick Dock serta preferensi masking squircle iOS.
 */
class DockPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPackageName(slotIndex: Int): String? {
        if (slotIndex !in 0 until SLOT_COUNT) return null
        val value = prefs.getString(slotKey(slotIndex), null)
        return if (value.isNullOrBlank()) null else value
    }

    fun setPackageName(slotIndex: Int, packageName: String) {
        if (slotIndex !in 0 until SLOT_COUNT) return
        prefs.edit().putString(slotKey(slotIndex), packageName).apply()
    }

    fun clearSlot(slotIndex: Int) {
        if (slotIndex !in 0 until SLOT_COUNT) return
        prefs.edit().remove(slotKey(slotIndex)).apply()
    }

    fun isSquircleMaskEnabled(): Boolean = prefs.getBoolean(KEY_SQUIRCLE_MASK, true)

    fun setSquircleMaskEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SQUIRCLE_MASK, enabled).apply()
    }

    private fun slotKey(slotIndex: Int): String = "$KEY_PREFIX$slotIndex"

    companion object {
        const val SLOT_COUNT = 4
        private const val PREFS_NAME = "orca_k2001n_dock_prefs"
        private const val KEY_PREFIX = "dock_slot_"
        private const val KEY_SQUIRCLE_MASK = "drawer_squircle_mask"
    }
}
