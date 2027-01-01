package com.frmewtwo.bloom.engine

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

enum class DetectorMode {
    ACCESSIBILITY,
    USAGE_STATS,
    NONE,
}

data class UsageEventRecord(
    val packageName: String,
    val eventType: Int,
    val timeStamp: Long,
)

/**
 * Primary foreground app detector helper.
 * UsageStatsManager is the default primary detector; AccessibilityService is strictly optional.
 */
object AppDetector {
    const val DEFAULT_LOOKBACK_MS = 60_000L
    const val EVENT_ACTIVITY_RESUMED = UsageEvents.Event.ACTIVITY_RESUMED

    fun hasUsageAccess(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun selectActiveMode(
        a11yConnected: Boolean,
        usageAccessGranted: Boolean,
    ): DetectorMode = when {
        a11yConnected -> DetectorMode.ACCESSIBILITY
        usageAccessGranted -> DetectorMode.USAGE_STATS
        else -> DetectorMode.NONE
    }

    /**
     * Pure testable selector: walks forward to the latest non-ignored ACTIVITY_RESUMED package.
     */
    fun pickLatestResumedPackage(
        events: List<UsageEventRecord>,
        ignoredPackages: Set<String>,
        resumedEventType: Int = EVENT_ACTIVITY_RESUMED,
    ): String? {
        var latestPkg: String? = null
        var latestTs = Long.MIN_VALUE
        for (ev in events) {
            if (ev.eventType != resumedEventType) continue
            if (ev.packageName.isBlank() || ev.packageName in ignoredPackages) continue
            if (ev.timeStamp >= latestTs) {
                latestTs = ev.timeStamp
                latestPkg = ev.packageName
            }
        }
        return latestPkg
    }

    /**
     * Queries UsageStatsManager with a 60s lookback window so staying inside an app
     * longer than 1-2s never loses the last ACTIVITY_RESUMED event.
     */
    fun queryLatestForegroundPackage(
        context: Context,
        ignoredPackages: Set<String> = emptySet(),
        lookbackMs: Long = DEFAULT_LOOKBACK_MS,
    ): String? {
        return runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val end = System.currentTimeMillis()
            val begin = end - lookbackMs
            val events = usm.queryEvents(begin, end) ?: return null
            val event = UsageEvents.Event()
            val records = ArrayList<UsageEventRecord>(64)
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && !event.packageName.isNullOrBlank()) {
                    records.add(
                        UsageEventRecord(
                            packageName = event.packageName,
                            eventType = event.eventType,
                            timeStamp = event.timeStamp,
                        ),
                    )
                }
            }
            pickLatestResumedPackage(records, ignoredPackages)
        }.getOrNull()
    }
}
