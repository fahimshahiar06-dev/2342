package com.ringlight.studio.audio

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.service.RingNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shows which app/track is playing and whether anything is playing at all (for auto-pause).
 * Needs Notification Access – that is how Android lets apps read other apps' media sessions.
 */
class MediaWatcher(private val context: Context, private val log: DiagnosticsLog) {

    data class NowPlaying(
        val available: Boolean = false,
        val playing: Boolean = false,
        val appLabel: String? = null,
        val title: String? = null,
        val artist: String? = null,
    )

    private val _now = MutableStateFlow(NowPlaying())
    val now: StateFlow<NowPlaying> = _now.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private val controllers = mutableListOf<MediaController>()
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = recompute()
        override fun onMetadataChanged(metadata: MediaMetadata?) = recompute()
        override fun onSessionDestroyed() = recompute()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> attach(list ?: emptyList()) }

    fun hasAccess() = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun start() {
        if (msm != null) return
        if (!hasAccess()) { _now.value = NowPlaying(available = false); return }
        try {
            val m = context.getSystemService(MediaSessionManager::class.java)
            val cn = ComponentName(context, RingNotificationListener::class.java)
            m.addOnActiveSessionsChangedListener(sessionsListener, cn, main)
            msm = m
            attach(m.getActiveSessions(cn))
            log.i(TAG, "media session watcher started")
        } catch (e: SecurityException) {
            log.w(TAG, "no notification access: ${e.message}")
            _now.value = NowPlaying(available = false)
        }
    }

    fun stop() {
        msm?.removeOnActiveSessionsChangedListener(sessionsListener)
        msm = null
        controllers.forEach { it.unregisterCallback(callback) }
        controllers.clear()
    }

    private fun attach(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers.clear()
        list.forEach { it.registerCallback(callback, main); controllers += it }
        recompute()
    }

    private fun recompute() {
        val active = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
        if (active == null) { _now.value = NowPlaying(available = true); return }
        val pm = context.packageManager
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(active.packageName, 0)).toString() }
            .getOrDefault(active.packageName)
        val md = active.metadata
        _now.value = NowPlaying(
            available = true,
            playing = active.playbackState?.state == PlaybackState.STATE_PLAYING,
            appLabel = label,
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST),
        )
    }

    companion object { const val TAG = "Media" }
}
