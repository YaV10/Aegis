package com.thor.silkoverlay.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Minimal passive [NotificationListenerService] used solely so Android's
 * `MediaSessionManager.getActiveSessions(ComponentName)` allows Aegis to read
 * playback metadata and control any active music app (Spotify, YouTube Music,
 * Apple Music, VLC, Poweramp, Square, etc.).
 *
 * Does not read, inspect, log, or store any user notifications.
 */
class AegisNotificationListenerService : NotificationListenerService() {
    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, AegisNotificationListenerService::class.java)

        fun isEnabled(context: Context): Boolean {
            return try {
                val flat = componentName(context).flattenToString()
                val short = componentName(context).flattenToShortString()
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ).orEmpty()
                enabled.split(':').any {
                    val entry = it.trim()
                    entry.equals(flat, ignoreCase = true) || entry.equals(short, ignoreCase = true)
                }
            } catch (_: Throwable) {
                false
            }
        }
    }
}
