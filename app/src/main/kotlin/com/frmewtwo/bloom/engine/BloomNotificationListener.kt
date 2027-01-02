package com.frmewtwo.bloom.engine

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.session.MediaSession
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Filtered NotificationListenerService providing:
 *  1. ComponentName permission token for MediaSessionManager.getActiveSessions().
 *  2. Direct EXTRA_MEDIA_SESSION token extraction so YouTube/ReVanced/browsers work even
 *     when MediaSessionManager.getActiveSessions() silently omits a session.
 *  3. Immediate refresh trigger on post/remove and requestRebind helper when disconnected.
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
        val token = extractToken(sbn)
        val hasMediaSession = token != null || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        if (!hasMediaSession && !template.contains("MediaStyle", ignoreCase = true)) return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val tokenKey = "${sbn.packageName}:${token?.hashCode() ?: sbn.key.hashCode()}"
        val largeBitmap = extractLargeBitmap(sbn.notification)
        val nowElapsed = SystemClock.elapsedRealtime()

        val playback = token?.let { runCatching { android.media.session.MediaController(this, it).playbackState }.getOrNull() }

        // Even if title is blank in notification extras, publish the token so MediaController reads full metadata!
        val candidate = MediaSessionCandidate(
            key = tokenKey,
            packageName = sbn.packageName,
            title = title,
            artist = artist,
            playbackState = playback?.state ?: MediaPlaybackStates.STATE_NONE,
            positionMs = playback?.position ?: 0L,
            durationMs = 0L,
            playbackSpeed = playback?.playbackSpeed ?: 0f,
            lastPositionUpdateElapsedMs = playback?.lastPositionUpdateTime ?: nowElapsed,
            activeListIndex = 100,
            lastSeenElapsedMs = playback?.lastPositionUpdateTime?.takeIf { it > 0L } ?: nowElapsed,
        )
        EngineBus.putNotificationMedia(
            key = notificationKey(sbn),
            event = ActiveMediaEvent(candidate = candidate, artworkBitmap = largeBitmap),
            token = token,
        )
        return true
    }

    private fun extractToken(sbn: StatusBarNotification): MediaSession.Token? {
        val extras = sbn.notification.extras ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
            }
        }.getOrNull()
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

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context, BloomNotificationListener::class.java)

        fun hasNotificationListenerAccess(context: Context): Boolean {
            val fromCompat = runCatching {
                androidx.core.app.NotificationManagerCompat
                    .getEnabledListenerPackages(context)
                    .contains(context.packageName)
            }.getOrDefault(false)
            if (fromCompat) return true
            return runCatching {
                val flat = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners",
                ).orEmpty()
                flat.split(':').any { entry ->
                    entry.isNotBlank() && ComponentName.unflattenFromString(entry)?.packageName == context.packageName
                }
            }.getOrDefault(false)
        }

        fun requestRebindIfDisconnected(context: Context) {
            if (EngineBus.nlsConnected.value) return
            runCatching {
                requestRebind(componentName(context))
            }
        }
    }
}
