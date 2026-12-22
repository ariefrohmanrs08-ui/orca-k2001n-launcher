package com.orca.k2001n.launcher.helper

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.orca.k2001n.launcher.R
import com.orca.k2001n.launcher.service.MediaNotificationListenerService

/**
 * Mengelola kontrol musik dan pembacaan metadata lagu menggunakan MediaSessionManager.
 * Menyediakan fallback aman melalui AudioManager.dispatchMediaKeyEvent jika izin
 * NotificationListenerService belum diaktifkan atau belum ada sesi media aktif.
 */
class MediaControlHelper(
    private val context: Context,
    private val onStateChanged: (MediaUiState) -> Unit
) {

    data class MediaUiState(
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
        val hasActiveSession: Boolean,
        val hasListenerPermission: Boolean,
        val activePackageName: String?
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent =
        ComponentName(context, MediaNotificationListenerService::class.java)

    private var activeController: MediaController? = null
    private var isSessionsListenerRegistered = false

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            emitCurrentState()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            emitCurrentState()
        }

        override fun onSessionDestroyed() {
            detachController()
            refreshActiveSession()
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateControllerFromList(controllers.orEmpty())
        }

    fun isNotificationListenerEnabled(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false

        val flatName = listenerComponent.flattenToString()
        val shortName = listenerComponent.flattenToShortString()
        return enabledListeners.split(":").any { entry ->
            entry.equals(flatName, ignoreCase = true) ||
                entry.equals(shortName, ignoreCase = true) ||
                entry.contains(context.packageName, ignoreCase = true)
        }
    }

    fun start() {
        MediaNotificationListenerService.onConnectionChanged = {
            mainHandler.post { refreshActiveSession() }
        }
        refreshActiveSession()
    }

    fun stop() {
        MediaNotificationListenerService.onConnectionChanged = null
        unregisterSessionsListener()
        detachController()
    }

    fun refreshActiveSession() {
        val hasPermission = isNotificationListenerEnabled()
        if (!hasPermission) {
            unregisterSessionsListener()
            detachController()
            emitCurrentState()
            return
        }

        val manager = sessionManager
        if (manager == null) {
            emitCurrentState()
            return
        }

        try {
            if (!isSessionsListenerRegistered) {
                manager.addOnActiveSessionsChangedListener(
                    sessionsChangedListener,
                    listenerComponent,
                    mainHandler
                )
                isSessionsListenerRegistered = true
            }
            val controllers = manager.getActiveSessions(listenerComponent)
            updateControllerFromList(controllers)
        } catch (_: SecurityException) {
            // Fallback aman jika sistem menolak akses sesi media
            unregisterSessionsListener()
            detachController()
            emitCurrentState()
        }
    }

    fun playPause() {
        val controller = activeController
        if (controller != null) {
            val state = controller.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        } else {
            dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    fun next() {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToNext()
        } else {
            dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    fun previous() {
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToPrevious()
        } else {
            dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun getActiveMediaPackage(): String? = activeController?.packageName

    fun openNotificationListenerSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                R.string.media_settings_unavailable,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun updateControllerFromList(controllers: List<MediaController>) {
        // Prioritaskan sesi yang sedang memutar audio, jika tidak ada ambil sesi pertama
        val preferred = controllers.firstOrNull { controller ->
            val st = controller.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull()

        if (activeController?.sessionToken != preferred?.sessionToken) {
            detachController()
            activeController = preferred
            preferred?.registerCallback(controllerCallback, mainHandler)
        }
        emitCurrentState()
    }

    private fun detachController() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
            // Abaikan error saat callback sudah dilepas
        }
        activeController = null
    }

    private fun unregisterSessionsListener() {
        if (!isSessionsListenerRegistered) return
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
            // Abaikan error pelepasan listener
        } finally {
            isSessionsListenerRegistered = false
        }
    }

    private fun dispatchMediaKeyFallback(keyCode: Int) {
        val am = audioManager ?: return
        val eventTime = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun emitCurrentState() {
        val hasPermission = isNotificationListenerEnabled()
        val controller = activeController

        if (!hasPermission) {
            postState(
                MediaUiState(
                    title = context.getString(R.string.media_default_title),
                    artist = context.getString(R.string.media_fallback_subtitle),
                    isPlaying = audioManager?.isMusicActive == true,
                    hasActiveSession = false,
                    hasListenerPermission = false,
                    activePackageName = null
                )
            )
            return
        }

        if (controller == null) {
            postState(
                MediaUiState(
                    title = context.getString(R.string.media_no_active_title),
                    artist = context.getString(R.string.media_no_active_subtitle),
                    isPlaying = audioManager?.isMusicActive == true,
                    hasActiveSession = false,
                    hasListenerPermission = true,
                    activePackageName = null
                )
            )
            return
        }

        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?.takeIf { it.isNotBlank() }
            ?: resolveAppLabel(controller.packageName)
            ?: context.getString(R.string.media_default_title)

        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }
            ?: resolveAppLabel(controller.packageName)
            ?: ""

        val playbackState = controller.playbackState?.state
        val isPlaying = playbackState == PlaybackState.STATE_PLAYING ||
            playbackState == PlaybackState.STATE_BUFFERING

        postState(
            MediaUiState(
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                hasActiveSession = true,
                hasListenerPermission = true,
                activePackageName = controller.packageName
            )
        )
    }

    private fun resolveAppLabel(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun postState(state: MediaUiState) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onStateChanged(state)
        } else {
            mainHandler.post { onStateChanged(state) }
        }
    }
}
