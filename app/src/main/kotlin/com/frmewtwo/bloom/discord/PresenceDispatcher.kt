package com.frmewtwo.bloom.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

enum class ConnectionMode(val label: String) {
    DIRECT_RPC("Direct RPC"),
    OAUTH2("OAuth2"),
}

/**
 * Pure Kotlin helper determining the UI BloomPresence state for Direct RPC vs OAuth2.
 * In Direct RPC mode we NEVER stall on OAuth Status::Ready.
 */
object ConnectionStateMapper {
    fun resolve(
        isBroadcasting: Boolean,
        connectionMode: ConnectionMode,
        directRpcActive: Boolean,
        nativeStatus: Int,
        lastResultErrorType: Int,
    ): String {
        if (!isBroadcasting) return "idle"
        if (connectionMode == ConnectionMode.DIRECT_RPC) {
            return if (directRpcActive) "connected" else "connecting"
        }
        return when (nativeStatus) {
            2, 3 -> "connected"
            1, 4, 6 -> "connecting"
            else -> if (lastResultErrorType != 0) "idle" else "connecting"
        }
    }
}

/**
 * Pure Kotlin template expander for per-app overrides: {app}, {title}, {artist}, {album}.
 */
object TemplateExpander {
    fun expand(
        template: String,
        app: String,
        title: String = "",
        artist: String = "",
        album: String = "",
    ): String {
        if (template.isBlank()) return ""
        return template
            .replace("{app}", app)
            .replace("{title}", title)
            .replace("{artist}", artist)
            .replace("{album}", album)
            .trim()
    }
}

data class PresenceButton(
    val label: String,
    val url: String,
)

/**
 * Pure Kotlin representation of a Discord Rich Presence payload.
 */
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
)

/**
 * Validation helpers enforced before any image URL, button, or text crosses JNI.
 */
object PresenceValidator {
    const val MAX_IMAGE_URL_LEN = 128
    const val MAX_BUTTON_LABEL_LEN = 32
    const val MAX_BUTTON_URL_LEN = 512
    const val MIN_TEXT_LEN = 2
    const val MAX_TEXT_LEN = 128

    fun sanitizeImageUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val trimmed = url.trim()
        return if (trimmed.startsWith("https://") && trimmed.length <= MAX_IMAGE_URL_LEN) {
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
 * Sliding-window token bucket capping Discord Rich Presence updates at 4 per 20 seconds,
 * reserving 1 slot for instant clear so teardown is never rate-limited.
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
            // Avoid API 35 MutableList.removeFirst() NoSuchMethodError
            timestamps.removeAt(0)
        }
    }
}

/**
 * Single-slot latest-wins conflation dispatcher + 75 ms callback pump for Discord Social SDK.
 */
class PresenceDispatcher(
    private val scope: CoroutineScope,
    private val rateLimiter: PresenceRateLimiter = PresenceRateLimiter(),
) {
    private val mutex = Mutex()
    @Volatile
    private var activeGeneration: Long = 0L
    @Volatile
    private var paused: Boolean = true
    private var pendingSlot: Pair<Long, PresencePayload>? = null
    private var lastSent: PresencePayload? = null
    private var pumpJob: Job? = null
    private var flushJob: Job? = null

    fun startCallbackPump() {
        if (pumpJob?.isActive == true) return
        pumpJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                if (DiscordBridge.isLibraryLoaded) {
                    DiscordBridge.nativeRunCallbacks()
                }
                delay(35L)
            }
        }
    }

    fun stopCallbackPump() {
        pumpJob?.cancel()
        pumpJob = null
        flushJob?.cancel()
        flushJob = null
    }

    suspend fun beginGeneration(nativeGen: Long) {
        mutex.withLock {
            activeGeneration = nativeGen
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
            if (lastSent == sanitized) return
            pendingSlot = generation to sanitized
            if (flushJob?.isActive != true) {
                flushJob = scope.launch(Dispatchers.IO) { drainLoop() }
            }
        }
    }

    private suspend fun drainLoop() {
        while (true) {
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
                if (!rateLimiter.tryAcquire()) {
                    return@withLock null
                }
                pendingSlot = null
                item
            }
            if (skippedStale) continue
            if (pair == null) {
                delay(rateLimiter.msUntilNextSlot())
                continue
            }
            val (gen, next) = pair
            if (DiscordBridge.isLibraryLoaded) {
                val rc = kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                    DiscordBridge.nativeUpdatePresence(
                        expectedGeneration = gen,
                        name = next.name,
                        typeInt = next.verb.sdkType,
                        statusDisplayTypeInt = next.statusDisplayMode.sdkValue,
                        details = next.details,
                        state = next.state,
                        largeImage = next.largeImageUrl,
                        largeText = next.largeText,
                        smallImage = next.smallImageUrl,
                        smallText = next.smallText,
                        startEpochSec = next.startEpochSec,
                        endEpochSec = next.endEpochSec,
                        btn1Label = next.button1?.label.orEmpty(),
                        btn1Url = next.button1?.url.orEmpty(),
                        btn2Label = next.button2?.label.orEmpty(),
                        btn2Url = next.button2?.url.orEmpty(),
                    )
                } ?: -2
                if (rc == 0 || rc == 1) {
                    mutex.withLock {
                        if (!paused && gen == activeGeneration) {
                            lastSent = next
                        }
                    }
                }
            }
        }
    }

    suspend fun pauseAndReset() {
        mutex.withLock {
            paused = true
            activeGeneration += 1L
            pendingSlot = null
            lastSent = null
            flushJob?.cancel()
            flushJob = null
            rateLimiter.reset()
        }
    }
}
