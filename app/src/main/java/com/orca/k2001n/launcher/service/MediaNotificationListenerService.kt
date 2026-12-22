package com.orca.k2001n.launcher.service

import android.service.notification.NotificationListenerService

/**
 * NotificationListenerService ringan yang diperlukan oleh MediaSessionManager
 * untuk membaca judul lagu, artis, dan status pemutaran media aktif.
 */
class MediaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        onConnectionChanged?.invoke(true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        onConnectionChanged?.invoke(false)
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var onConnectionChanged: ((Boolean) -> Unit)? = null
    }
}
