package com.frmewtwo.bloom.engine

import kotlin.math.abs

/**
 * Playback state constants matching android.media.session.PlaybackState.
 */
object MediaPlaybackStates {
    const val STATE_NONE = 0
    const val STATE_STOPPED = 1
    const val STATE_PAUSED = 2
    const val STATE_PLAYING = 3
    const val STATE_FAST_FORWARDING = 4
    const val STATE_REWINDING = 5
    const val STATE_BUFFERING = 6
    const val STATE_ERROR = 7
}

data class MediaSessionCandidate(
    val key: String,
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val playbackState: Int,
    val positionMs: Long,
    val durationMs: Long,
    val playbackSpeed: Float,
    val lastPositionUpdateElapsedMs: Long,
    val activeListIndex: Int,
    val artworkUri: String? = null,
    val lastSeenElapsedMs: Long = lastPositionUpdateElapsedMs,
)

data class MediaTimestamps(
    val startEpochSec: Long,
    val endEpochSec: Long,
)

/**
 * Pure Kotlin multi-session arbitration, 45s zombie-session watchdog,
 * and Unix-second timestamp extrapolation math.
 */
class MediaArbitrator(
    private val bufferingHysteresisMs: Long = 1_500L,
    private val zombieTimeoutMs: Long = 45_000L,
    private val seekDriftThresholdMs: Long = 3_000L,
    private val seekDebounceMs: Long = 500L,
) {
    private var lastWinnerKey: String? = null
    private var lastBufferingSinceMs: Long = -1L
    private var lastEmittedStartEpochSec: Long = 0L
    private var lastSeekEmitMs: Long = 0L

    fun selectWinner(
        candidates: List<MediaSessionCandidate>,
        nowElapsedMs: Long,
    ): MediaSessionCandidate? {
        if (candidates.isEmpty()) {
            resetHysteresis()
            return null
        }

        // Filter out zombie sessions (> 45s stale while not actively playing) and stopped/error
        val alive = candidates.filter { c ->
            val stale = (nowElapsedMs - c.lastSeenElapsedMs) > zombieTimeoutMs
            val isTerminal = c.playbackState == MediaPlaybackStates.STATE_STOPPED ||
                c.playbackState == MediaPlaybackStates.STATE_ERROR ||
                c.playbackState == MediaPlaybackStates.STATE_NONE
            !isTerminal && !(stale && c.playbackState != MediaPlaybackStates.STATE_PLAYING)
        }
        if (alive.isEmpty()) {
            resetHysteresis()
            return null
        }

        // Deduplicate by key keeping newest lastPositionUpdateElapsedMs
        val deduped = alive
            .groupBy { it.key }
            .values
            .map { group -> group.maxBy { it.lastPositionUpdateElapsedMs } }

        val playing = deduped.filter { it.playbackState == MediaPlaybackStates.STATE_PLAYING }
        val buffering = deduped.filter { it.playbackState == MediaPlaybackStates.STATE_BUFFERING }

        val winner = when {
            playing.isNotEmpty() -> {
                lastBufferingSinceMs = -1L
                playing.sortedWith(
                    compareByDescending<MediaSessionCandidate> { it.lastPositionUpdateElapsedMs }
                        .thenBy { it.activeListIndex },
                ).first()
            }
            buffering.isNotEmpty() -> {
                val previous = deduped.firstOrNull { it.key == lastWinnerKey }
                if (previous != null && previous.playbackState == MediaPlaybackStates.STATE_BUFFERING) {
                    if (lastBufferingSinceMs < 0L) lastBufferingSinceMs = nowElapsedMs
                    if (nowElapsedMs - lastBufferingSinceMs < bufferingHysteresisMs) {
                        previous
                    } else {
                        buffering.sortedWith(
                            compareByDescending<MediaSessionCandidate> { it.lastPositionUpdateElapsedMs }
                                .thenBy { it.activeListIndex },
                        ).first()
                    }
                } else {
                    lastBufferingSinceMs = nowElapsedMs
                    buffering.sortedWith(
                        compareByDescending<MediaSessionCandidate> { it.lastPositionUpdateElapsedMs }
                            .thenBy { it.activeListIndex },
                    ).first()
                }
            }
            else -> {
                lastBufferingSinceMs = -1L
                deduped.sortedWith(
                    compareByDescending<MediaSessionCandidate> { it.lastPositionUpdateElapsedMs }
                        .thenBy { it.activeListIndex },
                ).first()
            }
        }

        lastWinnerKey = winner.key
        return winner
    }

    /**
     * Extrapolates current playback position ONLY while STATE_PLAYING and converts
     * start/end timestamps to Unix epoch seconds for Discord Social SDK.
     * Omits timestamps when paused or buffering.
     */
    fun computeTimestamps(
        session: MediaSessionCandidate,
        nowWallEpochMs: Long,
        nowElapsedMs: Long,
    ): MediaTimestamps? {
        if (session.playbackState != MediaPlaybackStates.STATE_PLAYING) {
            lastEmittedStartEpochSec = 0L
            return null
        }

        val elapsedDeltaMs = (nowElapsedMs - session.lastPositionUpdateElapsedMs).coerceAtLeast(0L)
        val speed = if (session.playbackSpeed > 0f) session.playbackSpeed else 1f
        val extrapolatedPosMs = (session.positionMs + (elapsedDeltaMs * speed).toLong())
            .coerceAtLeast(0L)
            .let { pos -> if (session.durationMs > 0L) pos.coerceAtMost(session.durationMs) else pos }

        val computedStartMs = nowWallEpochMs - extrapolatedPosMs
        val computedStartSec = computedStartMs / 1000L
        val computedEndSec = if (session.durationMs > 0L) {
            (computedStartMs + session.durationMs) / 1000L
        } else {
            0L
        }

        if (lastEmittedStartEpochSec > 0L) {
            val driftMs = abs(computedStartSec - lastEmittedStartEpochSec) * 1000L
            if (driftMs <= seekDriftThresholdMs || (nowElapsedMs - lastSeekEmitMs) < seekDebounceMs) {
                val stableEnd = if (session.durationMs > 0L) {
                    lastEmittedStartEpochSec + (session.durationMs / 1000L)
                } else {
                    0L
                }
                return MediaTimestamps(lastEmittedStartEpochSec, stableEnd)
            }
        }

        lastEmittedStartEpochSec = computedStartSec
        lastSeekEmitMs = nowElapsedMs
        return MediaTimestamps(computedStartSec, computedEndSec)
    }

    private fun resetHysteresis() {
        lastWinnerKey = null
        lastBufferingSinceMs = -1L
        lastEmittedStartEpochSec = 0L
    }
}
