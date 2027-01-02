package com.frmewtwo.bloom.engine

import com.frmewtwo.bloom.data.db.RecentActivityEntity
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.PresencePayload

/**
 * Pure Kotlin PreMiD-inspired formatting, live-stream detection, anime/TV episode cleanup,
 * privacy masking, priority ordering, and local activity stats aggregation.
 */
object ActivityFormatter {
    private val SEASON_EP_REGEX = Regex(
        """(?i)\b(?:s(?:eason)?\s*0*(\d{1,2})\s*[-._:\s]*e(?:p(?:isode)?)?\s*0*(\d{1,3})|0*(\d{1,2})x0*(\d{1,3}))\b""",
    )
    private val EP_ONLY_REGEX = Regex(
        """(?i)\b(?:episode|ep\.?)\s*0*(\d{1,4})\b""",
    )
    private val LIVE_TAG_REGEX = Regex(
        """(?i)(?:^|[\s\[\(•|-])(live(?:\s+now|\s+stream)?|livestream|on\s+air)(?:$|[\s\]\)•|-])""",
    )
    private val SEPARATOR_TRIM_REGEX = Regex("""^[\s\-–—:|•]+|[\s\-–—:|•]+$""")

    /**
     * Converts common season/episode patterns (e.g. `S01E04`, `1x04`, `Season 2 Episode 5`)
     * into compact `S1:E4 Episode Title` formatting while preserving non-matching titles verbatim.
     */
    fun formatEpisodeTitle(rawTitle: String): String {
        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) return trimmed

        SEASON_EP_REGEX.find(trimmed)?.let { match ->
            val season = (match.groupValues[1].ifEmpty { match.groupValues[3] }).toIntOrNull() ?: return trimmed
            val episode = (match.groupValues[2].ifEmpty { match.groupValues[4] }).toIntOrNull() ?: return trimmed
            val prefix = "S$season:E$episode"
            val cleaned = trimmed.removeRange(match.range)
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            val rest = cleaned.replace(SEPARATOR_TRIM_REGEX, "").trim()
            return if (rest.isNotEmpty()) "$prefix $rest" else prefix
        }

        EP_ONLY_REGEX.find(trimmed)?.let { match ->
            val episode = match.groupValues[1].toIntOrNull() ?: return trimmed
            val prefix = "E$episode"
            val cleaned = trimmed.removeRange(match.range)
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            val rest = cleaned.replace(SEPARATOR_TRIM_REGEX, "").trim()
            return if (rest.isNotEmpty()) "$prefix $rest" else prefix
        }

        return trimmed
    }

    /**
     * Detects live streams heuristically: zero duration combined with explicit live marker,
     * or unusually huge rolling live DVR markers (>= 24 hours).
     */
    fun isLiveStream(
        durationMs: Long,
        title: String,
        subtitle: String = "",
    ): Boolean {
        if (durationMs >= 24L * 60L * 60L * 1000L) return true
        if (durationMs == 0L && (LIVE_TAG_REGEX.containsMatchIn(title) || LIVE_TAG_REGEX.containsMatchIn(subtitle))) {
            return true
        }
        return false
    }

    fun resolvePlaybackStatusLabel(isLive: Boolean, isPlaying: Boolean): String = when {
        isLive && isPlaying -> "Live"
        !isPlaying -> "Paused"
        else -> "Playing"
    }

    /**
     * Strips exact titles, artists, buttons, timestamps, and artwork text so Discord shows
     * only generic app activity (e.g. `Watching YouTube` / `Listening to Spotify`).
     */
    fun applyPrivacyMode(payload: PresencePayload): PresencePayload {
        val genericVerb = when (payload.verb) {
            ActivityVerb.LISTENING -> "Listening to ${payload.name}"
            ActivityVerb.WATCHING -> "Watching ${payload.name}"
            ActivityVerb.COMPETING -> "Competing in ${payload.name}"
            ActivityVerb.PLAYING -> "Using ${payload.name}"
        }
        return payload.copy(
            details = genericVerb,
            state = "Privacy mode",
            largeImageUrl = "",
            largeText = payload.name,
            smallImageUrl = "",
            smallText = "",
            startEpochSec = 0L,
            endEpochSec = 0L,
            button1 = null,
            button2 = null,
        )
    }

    fun parsePriorityOrder(raw: String): List<RpcMode> {
        val allowed = listOf(RpcMode.MEDIA, RpcMode.APPS, RpcMode.CUSTOM)
        val parsed = raw.split(',')
            .mapNotNull { token -> runCatching { RpcMode.valueOf(token.trim()) }.getOrNull() }
            .filter { it in allowed }
            .distinct()
        return parsed + allowed.filter { it !in parsed }
    }

    fun movePriority(raw: String, mode: RpcMode, delta: Int): String {
        val list = parsePriorityOrder(raw).toMutableList()
        val idx = list.indexOf(mode)
        if (idx < 0) return list.joinToString(",") { it.name }
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target != idx) {
            val item = list.removeAt(idx)
            list.add(target, item)
        }
        return list.joinToString(",") { it.name }
    }
}

data class AppStatRow(
    val packageName: String,
    val label: String,
    val count: Int,
    val lastVerb: String,
)

data class LocalActivityStats(
    val totalSessions: Int,
    val uniqueApps: Int,
    val topApps: List<AppStatRow>,
    val verbCounts: Map<String, Int>,
) {
    companion object {
        fun compute(
            recents: List<RecentActivityEntity>,
            labelResolver: (String) -> String = { pkg ->
                pkg.substringAfterLast('.').replaceFirstChar { it.uppercaseChar() }.ifBlank { pkg }
            },
        ): LocalActivityStats {
            if (recents.isEmpty()) {
                return LocalActivityStats(
                    totalSessions = 0,
                    uniqueApps = 0,
                    topApps = emptyList(),
                    verbCounts = emptyMap(),
                )
            }
            val byPkg = recents.groupBy { it.packageName.ifBlank { "custom" } }
            val top = byPkg.entries
                .map { (pkg, entries) ->
                    val newest = entries.maxBy { it.updatedAtMs }
                    AppStatRow(
                        packageName = pkg,
                        label = labelResolver(pkg),
                        count = entries.size,
                        lastVerb = newest.verb,
                    )
                }
                .sortedWith(compareByDescending<AppStatRow> { it.count }.thenBy { it.label.lowercase() })
                .take(8)
            val verbs = recents.groupingBy { it.verb.ifBlank { "Playing" } }.eachCount()
            return LocalActivityStats(
                totalSessions = recents.size,
                uniqueApps = byPkg.size,
                topApps = top,
                verbCounts = verbs,
            )
        }
    }
}
