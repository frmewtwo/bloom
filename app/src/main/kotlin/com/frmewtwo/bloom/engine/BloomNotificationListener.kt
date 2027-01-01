package com.frmewtwo.bloom.engine

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.session.MediaSession
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Filtered NotificationListenerService providing:
 *  1. Access token ComponentName for MediaSessionManager.getActiveSessions().
 *  2. Immediate refresh trigger on onNotificationPosted/Removed (fixes YouTube/ReVanced/browser sessions).
 *  3. MediaStyle / EXTRA_MEDIA_SESSION / getLargeIcon() fallback when MediaSession metadata is incomplete.
 */
class BloomNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        EngineBus.setNlsConnected(true)
        try {
            activeNotifications?.forEach { processNotification(it) }
            EngineBus.triggerMediaRefresh()
        } catch (_: Throwable) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            if (sbn != null) {
                val handled = processNotification(sbn)
                if (handled || isLikelyMediaPackage(sbn.packageName)) {
                    EngineBus.triggerMediaRefresh()
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        try {
            if (sbn == null) return
            EngineBus.removeNotificationMedia(notificationKey(sbn))
            EngineBus.triggerMediaRefresh()
        } catch (_: Throwable) {
        }
    }

    private fun isLikelyMediaPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("youtube") || lower.contains("spotify") ||
            lower.contains("music") || lower.contains("vlc") ||
            lower.contains("revanced") || lower.contains("chrome") ||
            lower.contains("firefox") || lower.contains("browser") ||
            lower.contains("plex") || lower.contains("netflix") ||
            lower.contains("crunchyroll") || lower.contains("twitch")
    }

    private fun processNotification(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification.extras ?: return false
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        if (!hasMediaSession && !template.contains("MediaStyle", ignoreCase = true)) return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank()) return true

        val tokenKey = extractTokenKey(sbn)
        val largeBitmap = extractLargeBitmap(sbn.notification)
        val nowElapsed = SystemClock.elapsedRealtime()

        val candidate = MediaSessionCandidate(
            key = tokenKey,
            packageName = sbn.packageName,
            title = title,
            artist = artist,
            playbackState = MediaPlaybackStates.STATE_PLAYING,
            positionMs = 0L,
            durationMs = 0L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = nowElapsed,
            activeListIndex = 100,
            lastSeenElapsedMs = nowElapsed,
        )
        EngineBus.putNotificationMedia(
            notificationKey(sbn),
            ActiveMediaEvent(candidate = candidate, artworkBitmap = largeBitmap),
        )
        return true
    }

    private fun extractTokenKey(sbn: StatusBarNotification): String {
        val extras = sbn.notification.extras
        val token = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras?.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras?.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }
        return "${sbn.packageName}:${token?.hashCode() ?: sbn.key.hashCode()}"
    }

    private fun extractLargeBitmap(notification: Notification): Bitmap? {
        return runCatching {
            val icon = notification.getLargeIcon() ?: return@runCatching null
            val drawable = icon.loadDrawable(this) ?: return@runCatching null
            if (drawable is BitmapDrawable) drawable.bitmap else null
        }.getOrNull()
    }

    private fun notificationKey(sbn: StatusBarNotification): String =
        "nls:${sbn.packageName}:${sbn.id}"

    override fun onListenerDisconnected() {
        EngineBus.setNlsConnected(false)
        EngineBus.clearNotificationMedia()
        EngineBus.triggerMediaRefresh()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        EngineBus.setNlsConnected(false)
        EngineBus.clearNotificationMedia()
        super.onDestroy()
    }
}
