package com.ringlight.studio.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ringlight.studio.audio.MediaWatcher
import com.ringlight.studio.data.SettingsRepository
import com.ringlight.studio.engine.LightPatternEngine
import org.koin.android.ext.android.inject

/**
 * Notification access is used for (1) reading media sessions (now-playing badge, auto-pause)
 * and (2) the optional notification blink. Notification contents are never read or stored.
 */
class RingNotificationListener : NotificationListenerService() {
    private val engine: LightPatternEngine by inject()
    private val settings: SettingsRepository by inject()
    private val media: MediaWatcher by inject()

    override fun onListenerConnected() {
        media.start()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val s = settings.settings.value
        if (!s.notificationFlash) return
        if (sbn.packageName == packageName || sbn.isOngoing) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        engine.notificationFlash(s.notificationColor)
    }
}
