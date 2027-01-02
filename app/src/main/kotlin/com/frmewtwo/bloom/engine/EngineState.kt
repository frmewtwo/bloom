package com.frmewtwo.bloom.engine

import android.graphics.Bitmap
import android.media.session.MediaSession
import android.net.Uri
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.data.prefs.SpoofTarget
import com.frmewtwo.bloom.discord.ActivityVerb
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveMediaEvent(
    val candidate: MediaSessionCandidate,
    val artworkBitmap: Bitmap? = null,
    val artworkUri: Uri? = null,
)

data class LiveDiagnostics(
    val transport: String = "AIDL (IDiscordRpcService)",
    val connectedPackage: String = "-",
    val lastRpcAction: String = "idle",
    val lastAckJson: String = "none",
    val lastLargeImage: String = "",
    val lastSmallImage: String = "",
    val activeDetectorSource: String = "idle",
    val activeMediaSessionCount: Int = 0,
    val lastApiStatus: String = "idle",
    val lastError: String = "",
    val isTransportOpen: Boolean = false,
    val isConnectingAttempt: Boolean = false,
    val hasPublishedActivity: Boolean = false,
    val rpcLogEvents: List<String> = emptyList(),
)

data class ActiveRpcState(
    val mode: RpcMode = RpcMode.NONE,
    val generation: Long = 0L,
    val connectionState: BloomPresence = BloomPresence.Idle,
    val isBroadcasting: Boolean = false,
    val title: String = "Idle",
    val subtitle: String = "Choose Media, Apps, or Custom to go live",
    val verb: ActivityVerb = ActivityVerb.PLAYING,
    val largeImageUrl: String = "",
    val smallImageUrl: String = "",
    val startEpochSec: Long = 0L,
    val endEpochSec: Long = 0L,
    val sourcePackage: String = "",
    val sourceLabel: String = "",
    val hasLiveActivity: Boolean = false,
    val isPlaybackActive: Boolean = false,
    val lastActiveTitle: String = "",
    val lastActiveSubtitle: String = "",
    val lastActiveSource: String = "",
    val diagnostics: LiveDiagnostics = LiveDiagnostics(),
    val streamingIdentity: SpoofTarget = SpoofTarget.NONE,
)

/**
 * In-process event bus linking AccessibilityService, NotificationListenerService,
 * BloomService, and Compose UI.
 */
object EngineBus {
    private val _a11yConnected = MutableStateFlow(false)
    val a11yConnected: StateFlow<Boolean> = _a11yConnected.asStateFlow()

    private val _nlsConnected = MutableStateFlow(false)
    val nlsConnected: StateFlow<Boolean> = _nlsConnected.asStateFlow()

    private val _foregroundCandidate = MutableStateFlow<String?>(null)
    val foregroundCandidate: StateFlow<String?> = _foregroundCandidate.asStateFlow()

    private val _notificationMedia = MutableStateFlow<Map<String, ActiveMediaEvent>>(emptyMap())
    val notificationMedia: StateFlow<Map<String, ActiveMediaEvent>> = _notificationMedia.asStateFlow()

    private val _notificationSessionTokens = MutableStateFlow<Map<String, MediaSession.Token>>(emptyMap())
    val notificationSessionTokens: StateFlow<Map<String, MediaSession.Token>> = _notificationSessionTokens.asStateFlow()

    private val _mediaRefreshSeq = MutableStateFlow(0L)
    val mediaRefreshSeq: StateFlow<Long> = _mediaRefreshSeq.asStateFlow()

    fun setA11yConnected(connected: Boolean) {
        _a11yConnected.value = connected
    }

    fun setNlsConnected(connected: Boolean) {
        _nlsConnected.value = connected
    }

    fun emitForegroundCandidate(packageName: String?) {
        _foregroundCandidate.value = packageName
    }

    fun triggerMediaRefresh() {
        _mediaRefreshSeq.value = _mediaRefreshSeq.value + 1L
    }

    fun putNotificationMedia(key: String, event: ActiveMediaEvent, token: MediaSession.Token? = null) {
        val next = _notificationMedia.value.toMutableMap()
        next[key] = event
        _notificationMedia.value = next

        if (token != null) {
            val nextTokens = _notificationSessionTokens.value.toMutableMap()
            nextTokens[key] = token
            _notificationSessionTokens.value = nextTokens
        }
    }

    fun removeNotificationMedia(key: String) {
        if (key in _notificationMedia.value) {
            val next = _notificationMedia.value.toMutableMap()
            next.remove(key)
            _notificationMedia.value = next
        }
        if (key in _notificationSessionTokens.value) {
            val nextTokens = _notificationSessionTokens.value.toMutableMap()
            nextTokens.remove(key)
            _notificationSessionTokens.value = nextTokens
        }
    }

    fun clearNotificationMedia() {
        _notificationMedia.value = emptyMap()
        _notificationSessionTokens.value = emptyMap()
    }
}
