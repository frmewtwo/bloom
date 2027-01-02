package com.frmewtwo.bloom.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ActivityVerb(val sdkType: Int, val label: String) {
    PLAYING(0, "Playing"),
    LISTENING(2, "Listening"),
    WATCHING(3, "Watching"),
    COMPETING(5, "Competing"),
    ;

    companion object {
        fun fromLabel(label: String): ActivityVerb =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: PLAYING
    }
}

enum class StatusDisplayMode(val sdkValue: Int, val label: String) {
    NAME(0, "App Name"),
    STATE(1, "State"),
    DETAILS(2, "Details"),
    ;

    companion object {
        fun fromSdkValue(value: Int): StatusDisplayMode =
            entries.firstOrNull { it.sdkValue == value } ?: DETAILS
    }
}

object TemplateExpander {
    private val placeholder = Regex("""\{[a-zA-Z_][a-zA-Z_0-9]*}""")
    private val separator = Regex("""\s+(?:[·•|–—-]|/)\s+""")

    fun expand(
        template: String,
        app: String,
        title: String = "",
        artist: String = "",
        album: String = "",
        battery: String = "",
        playback: String = "",
        season: String = "",
        episode: String = "",
        duration: String = "",
    ): String {
        val values = mapOf(
            "{app}" to app, "{title}" to title, "{artist}" to artist, "{album}" to album,
            "{battery}" to battery, "{playback}" to playback, "{season}" to season,
            "{episode}" to episode, "{duration}" to duration,
        )
        val parts = separator.split(template)
        val separators = separator.findAll(template).map { it.value }.toList()
        return buildString {
            parts.forEachIndexed { index, part ->
                val expanded = placeholder.replace(part) { values[it.value].orEmpty() }.trim()
                if (expanded.isNotEmpty()) {
                    if (isNotEmpty()) append(separators[index - 1])
                    append(expanded)
                }
            }
        }
    }
}

data class PresenceButton(
    val label: String,
    val url: String,
)

data class PresencePayload(
    val name: String,
    val verb: ActivityVerb,
    val statusDisplayMode: StatusDisplayMode = StatusDisplayMode.DETAILS,
    val details: String,
    val state: String,
    val largeImageUrl: String = "",
    val largeText: String = "",
    val smallImageUrl: String = "",
    val smallText: String = "",
    val startEpochSec: Long = 0L,
    val endEpochSec: Long = 0L,
    val button1: PresenceButton? = null,
    val button2: PresenceButton? = null,
    val sourcePackage: String = "",
    val sourceLabel: String = "",
    val applicationIdOverride: Long? = null,
)

/**
 * Validation helpers enforced before any image URL, button, or text enters IPC JSON.
 */
object PresenceValidator {
    const val MAX_IMAGE_URL_LEN = 300
    const val MAX_BUTTON_LABEL_LEN = 32
    const val MAX_BUTTON_URL_LEN = 512
    const val MIN_TEXT_LEN = 2
    const val MAX_TEXT_LEN = 128

    fun sanitizeImageUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val trimmed = url.trim()
        return if ((trimmed.startsWith("https://") || trimmed.startsWith("mp:external/")) && trimmed.length <= MAX_IMAGE_URL_LEN) {
            trimmed
        } else {
            ""
        }
    }

    fun shouldIncludeAssets(largeImageUrl: String?, smallImageUrl: String?): Boolean =
        sanitizeImageUrl(largeImageUrl).isNotEmpty() || sanitizeImageUrl(smallImageUrl).isNotEmpty()

    fun sanitizeButton(button: PresenceButton?): PresenceButton? {
        if (button == null) return null
        val label = button.label.trim().take(MAX_BUTTON_LABEL_LEN)
        val url = button.url.trim()
        if (label.isEmpty() || url.length > MAX_BUTTON_URL_LEN) return null
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return PresenceButton(label, url)
    }

    fun clampText(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val trimmed = text.trim()
        val padded = if (trimmed.length < MIN_TEXT_LEN) trimmed.padEnd(MIN_TEXT_LEN, ' ') else trimmed
        return if (padded.length > MAX_TEXT_LEN) padded.substring(0, MAX_TEXT_LEN) else padded
    }
}

/**
 * Sliding-window token bucket capping updates at 4 per 20 seconds so Discord IPC stays healthy.
 */
class PresenceRateLimiter(
    private val maxUpdatesPerWindow: Int = 4,
    private val windowMs: Long = 20_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val timestamps = ArrayList<Long>(maxUpdatesPerWindow)

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        prune(now)
        return if (timestamps.size < maxUpdatesPerWindow) {
            timestamps.add(now)
            true
        } else {
            false
        }
    }

    @Synchronized
    fun msUntilNextSlot(): Long {
        val now = clockMs()
        prune(now)
        if (timestamps.size < maxUpdatesPerWindow) return 0L
        val oldest = timestamps[0]
        return (oldest + windowMs - now).coerceAtLeast(100L)
    }

    @Synchronized
    fun reset() {
        timestamps.clear()
    }

    private fun prune(now: Long) {
        val cutoff = now - windowMs
        while (timestamps.isNotEmpty() && timestamps[0] <= cutoff) {
            timestamps.removeAt(0)
        }
    }
}

/**
 * Clean RPC transport abstraction allowing future fallback transports (e.g. Discord Social SDK OAuth2)
 * to plug in without changing detection, arbitration, artwork, privacy, or UI layers.
 */
interface PresenceTransport {
    val isOpen: Boolean
    val isConnecting: Boolean
    val hasPublishedActivity: Boolean
    val connectedPackage: String
    val lastAckJson: String
    val lastAction: String
    val lastError: String

    fun setStateListener(listener: (() -> Unit)?)
    fun recentEvents(): List<String>
    suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcFrameReply?
    suspend fun clearActivity(
        reason: String,
        disconnectAfterClear: Boolean,
        appIdForReconnect: Long = 0L,
    ): RpcFrameReply?
    suspend fun close(reason: String = "close")
}

/**
 * Single-slot latest-wins conflation dispatcher sending through `PresenceTransport`.
 */
class PresenceDispatcher(
    private val scope: CoroutineScope,
    private val transport: PresenceTransport,
    private val rateLimiter: PresenceRateLimiter = PresenceRateLimiter(),
) {
    private val mutex = Mutex()
    private val transportMutex = Mutex()
    private var clearRevision = 0L

    @Volatile
    private var activeGeneration: Long = 0L

    @Volatile
    private var paused: Boolean = true

    @Volatile
    private var appId: Long = 0L

    private var pendingSlot: Pair<Long, PresencePayload>? = null
    private var lastSent: PresencePayload? = null
    private var flushJob: Job? = null

    suspend fun beginGeneration(nextGen: Long, targetAppId: Long) {
        mutex.withLock {
            activeGeneration = nextGen
            appId = targetAppId
            paused = false
            pendingSlot = null
            lastSent = null
            rateLimiter.reset()
        }
    }

    suspend fun enqueue(generation: Long, payload: PresencePayload) {
        val sanitized = payload.copy(
            name = PresenceValidator.clampText(payload.name).ifEmpty { "Bloom" },
            details = PresenceValidator.clampText(payload.details),
            state = PresenceValidator.clampText(payload.state),
            largeImageUrl = PresenceValidator.sanitizeImageUrl(payload.largeImageUrl),
            largeText = PresenceValidator.clampText(payload.largeText),
            smallImageUrl = PresenceValidator.sanitizeImageUrl(payload.smallImageUrl),
            smallText = PresenceValidator.clampText(payload.smallText),
            button1 = PresenceValidator.sanitizeButton(payload.button1),
            button2 = PresenceValidator.sanitizeButton(payload.button2),
        )
        mutex.withLock {
            if (paused || generation != activeGeneration) return
            // Strict semantic diffing: never re-send identical payloads
            if (lastSent == sanitized && flushJob?.isActive != true) return
            pendingSlot = generation to sanitized
            if (flushJob?.isActive != true) {
                flushJob = scope.launch(Dispatchers.IO) { drainLoop() }
            }
        }
    }

    private suspend fun drainLoop() {
        while (true) {
            var revision = 0L
            var skippedStale = false
            val pair = mutex.withLock {
                if (paused) {
                    pendingSlot = null
                    flushJob = null
                    return
                }
                val item = pendingSlot ?: run {
                    flushJob = null
                    return
                }
                if (item.first != activeGeneration) {
                    pendingSlot = null
                    skippedStale = true
                    return@withLock null
                }
                if (lastSent == item.second) {
                    pendingSlot = null
                    flushJob = null
                    return
                }
                if (!rateLimiter.tryAcquire()) {
                    return@withLock null
                }
                pendingSlot = null
                revision = clearRevision
                item
            }
            if (skippedStale) continue
            if (pair == null) {
                delay(rateLimiter.msUntilNextSlot())
                continue
            }
            val (gen, next) = pair
            transportMutex.withLock send@{
                val targetAppId = mutex.withLock {
                    if (!paused && gen == activeGeneration && revision == clearRevision) {
                        next.applicationIdOverride ?: appId
                    } else null
                } ?: return@send
                val ack = transport.sendActivity(targetAppId, next)
                if (ack?.ok == true) {
                    mutex.withLock {
                        if (!paused && gen == activeGeneration && revision == clearRevision) {
                            lastSent = next
                        }
                    }
                }
            }
        }
    }

    /**
     * Clears Discord activity while keeping the AIDL session OPEN (used for pause / Waiting for media).
     */
    suspend fun clearKeepOpen(reason: String, targetAppId: Long = appId): RpcFrameReply? = transportMutex.withLock {
        val hasSentOrPublished = mutex.withLock {
            val had = lastSent != null || transport.hasPublishedActivity
            clearRevision++
            lastSent = null
            pendingSlot = null
            had
        }
        if (!hasSentOrPublished) return@withLock null
        transport.clearActivity(
            reason = reason,
            disconnectAfterClear = false,
            appIdForReconnect = targetAppId,
        )
    }

    /**
     * Clears Discord activity and optionally disconnects/unbinds (used on Stop / NONE / onDestroy).
     */
    suspend fun pauseAndClear(
        reason: String,
        disconnectAfterClear: Boolean,
        targetAppId: Long = appId,
    ): RpcFrameReply? {
        val jobToCancel = mutex.withLock {
            paused = true
            activeGeneration += 1L
            pendingSlot = null
            lastSent = null
            rateLimiter.reset()
            flushJob.also { flushJob = null }
        }
        jobToCancel?.cancelAndJoin()
        return transportMutex.withLock {
            transport.clearActivity(
                reason = reason,
                disconnectAfterClear = disconnectAfterClear,
                appIdForReconnect = targetAppId,
            )
        }
    }
}
