package com.frmewtwo.bloom.engine

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.frmewtwo.bloom.discord.ActivityVerb

/**
 * Zero-database auto-categorization using ApplicationInfo.category and media session hints.
 */
object Categorizer {
    private val VIDEO_PACKAGE_HINTS = setOf(
        "youtube", "netflix", "primevideo", "hotstar", "crunchyroll",
        "twitch", "vlc", "mpv", "mxtech", "revanced", "plex", "jellyfin",
        "disney", "hulu", "max", "bilibili", "vimeo", "animetv",
    )

    fun categorizeApp(info: ApplicationInfo): ActivityVerb {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (info.category) {
                ApplicationInfo.CATEGORY_GAME -> return ActivityVerb.PLAYING
                ApplicationInfo.CATEGORY_AUDIO -> return ActivityVerb.LISTENING
                ApplicationInfo.CATEGORY_VIDEO -> return ActivityVerb.WATCHING
            }
        }
        @Suppress("DEPRECATION")
        if ((info.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
            return ActivityVerb.PLAYING
        }
        val lowerPkg = info.packageName.lowercase()
        if (VIDEO_PACKAGE_HINTS.any { lowerPkg.contains(it) }) {
            return ActivityVerb.WATCHING
        }
        return ActivityVerb.PLAYING
    }

    fun categorizePackage(pm: PackageManager, packageName: String): ActivityVerb {
        return runCatching {
            categorizeApp(pm.getApplicationInfo(packageName, 0))
        }.getOrDefault(ActivityVerb.PLAYING)
    }

    fun categorizeMedia(packageName: String, hasVideoDurationHint: Boolean = false): ActivityVerb {
        val lower = packageName.lowercase()
        if (hasVideoDurationHint || VIDEO_PACKAGE_HINTS.any { lower.contains(it) }) {
            return ActivityVerb.WATCHING
        }
        return ActivityVerb.LISTENING
    }
}
