package com.ringlight.studio.service

import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.ringlight.studio.R
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.audio.SystemAudioCapture
import com.ringlight.studio.core.Program
import com.ringlight.studio.core.VibeSource
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import com.ringlight.studio.hardware.DiagnosticsLog
import com.ringlight.studio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Foreground service for "Any-App Vibe": owns the MediaProjection (playback capture) or the
 * Visualizer, keeps working while you scroll TikTok/Reels/YouTube, and stops itself when the
 * vibe program is turned off.
 */
class VibeCaptureService : Service() {
    private val capture: SystemAudioCapture by inject()
    private val engine: LightPatternEngine by inject()
    private val media: MediaWatcher by inject()
    private val settings: SettingsRepository by inject()
    private val log: DiagnosticsLog by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var projection: MediaProjection? = null
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { engine.stop(); shutdown(); return START_NOT_STICKY }
        LightService.ensureChannel(this)
        val mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_VISUALIZER
        val type = if (mode == MODE_PROJECTION)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, notification("Listening to playback…"), type)
        } catch (e: Exception) {
            log.e(TAG, "cannot start foreground capture", e)
            stopSelf(); return START_NOT_STICKY
        }

        val ok = if (mode == MODE_PROJECTION) {
            val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
            val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
            if (code != Activity.RESULT_OK || data == null) false else {
                val mpm = getSystemService(MediaProjectionManager::class.java)
                projection?.stop()
                val mp = mpm.getMediaProjection(code, data)
                projection = mp
                mp.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() { log.i(TAG, "projection stopped by system/user"); engine.stop() }
                }, Handler(Looper.getMainLooper()))
                capture.startPlaybackCapture(mp)
            }
        } else capture.startVisualizer()

        if (!ok) { shutdown(); return START_NOT_STICKY }

        val style = settings.settings.value.vibeStyle
        engine.play(Program.AudioVibe(VibeSource.SYSTEM, style))
        media.start()
        if (!watching) {
            watching = true
            scope.launch {
                var seen = false   // engine.current updates asynchronously after play()
                combine(engine.current, media.now) { p, np -> p to np }.collect { (p, np) ->
                    if (p !is Program.AudioVibe || p.source != VibeSource.SYSTEM) {
                        if (seen) shutdown()
                        return@collect
                    }
                    seen = true
                    val text = when {
                        np.playing && np.appLabel != null -> "♪ ${np.appLabel}${np.title?.let { " — $it" } ?: ""}"
                        np.available && !np.playing && settings.settings.value.autoPauseNoMedia -> "Paused – nothing playing"
                        else -> "Vibing to system audio (${p.style.label})"
                    }
                    getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String) = NotificationCompat.Builder(this, LightService.CHANNEL)
        .setSmallIcon(R.drawable.ic_tile)
        .setContentTitle("Any-App Vibe")
        .setContentText(text)
        .setOngoing(true).setSilent(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "Stop", PendingIntent.getService(this, 3, Intent(this, VibeCaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun shutdown() {
        capture.stop()
        projection?.stop()
        projection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        capture.stop()
        projection?.stop()
        super.onDestroy()
    }

    companion object {
        const val TAG = "VibeService"
        private const val NOTIF_ID = 43
        const val ACTION_STOP = "com.ringlight.studio.VIBE_STOP"
        const val EXTRA_MODE = "mode"
        const val EXTRA_RESULT_CODE = "code"
        const val EXTRA_DATA = "data"
        const val MODE_PROJECTION = "projection"
        const val MODE_VISUALIZER = "visualizer"

        fun startProjection(c: Context, resultCode: Int, data: Intent) {
            c.startForegroundService(Intent(c, VibeCaptureService::class.java)
                .putExtra(EXTRA_MODE, MODE_PROJECTION).putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_DATA, data))
        }

        fun startVisualizer(c: Context) {
            c.startForegroundService(Intent(c, VibeCaptureService::class.java).putExtra(EXTRA_MODE, MODE_VISUALIZER))
        }
    }
}
