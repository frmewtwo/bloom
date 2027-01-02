package com.frmewtwo.bloom.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.frmewtwo.bloom.BloomApp
import com.frmewtwo.bloom.MainActivity
import com.frmewtwo.bloom.R
import com.frmewtwo.bloom.artwork.BitmapProcessor
import com.frmewtwo.bloom.artwork.MusicArtworkResolver
import com.frmewtwo.bloom.artwork.YouTubeThumbnailGuard
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.db.RecentActivityEntity
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.data.prefs.SpoofTarget
import com.frmewtwo.bloom.data.prefs.TimestampMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.PresenceButton
import com.frmewtwo.bloom.discord.PresenceDispatcher
import com.frmewtwo.bloom.discord.PresencePayload
import com.frmewtwo.bloom.discord.PresenceValidator
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.discord.TemplateExpander
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Host ForegroundService (`FOREGROUND_SERVICE_SPECIAL_USE`) using Pure Kotlin
 * `IDiscordRpcService` AIDL transport with real JSON nonce ACKs on SET_ACTIVITY and clear.
 */
class BloomService : Service() {

    @Volatile private var appOverrides = emptyMap<String, com.frmewtwo.bloom.data.db.AppOverrideEntity>()
    @Volatile private var activeMediaCandidate: MediaSessionCandidate? = null
    @Volatile private var activeAppPackage: String? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var app: BloomApp
    private lateinit var notificationManager: NotificationManager
    private lateinit var dispatcher: PresenceDispatcher

    private var settingsJob: Job? = null
    private var statusJob: Job? = null
    private var screenInteractive = true
    private var latestSettings = BloomSettings()
    private var lastNotificationTitle = ""
    private var lastNotificationText = ""

    private var mediaSessionManager: MediaSessionManager? = null
    private val activeMediaLock = Any()
    private val registeredControllers = LinkedHashMap<String, MediaController>()
    private val registeredCallbacks = LinkedHashMap<String, MediaController.Callback>()
    private var activeMediaSnapshot: List<ActiveMediaEvent> = emptyList()
    private val ytThumbnailGuard = YouTubeThumbnailGuard()

    private val staticIgnoredPackages = setOf(
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.frmewtwo.bloom",
    )
    private val extraLaunchers = setOf(
        "com.mi.android.globallauncher",
        "com.miui.home",
    )
    private var dynamicIgnored: Set<String> = staticIgnoredPackages
    private var dynamicLaunchers: Set<String> = extraLaunchers

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    if (latestSettings.pauseOnScreenOff && RpcCoordinator.state.value.mode == RpcMode.APPS) {
                        serviceScope.launch {
                            dispatcher.pauseAndClear("screen_off", disconnectAfterClear = false)
                        }
                    }
                }
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    refreshDynamicFilters()
                }
            }
        }
    }

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        serviceScope.launch { rebuildAndRefreshMedia(list.orEmpty()) }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as BloomApp
        notificationManager = getSystemService(NotificationManager::class.java)
        dispatcher = PresenceDispatcher(serviceScope, app.discordTransport)
        ensureNotificationChannel()
        screenInteractive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        refreshDynamicFilters()

        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            },
        )

        app.discordTransport.setStateListener { syncDiagnostics() }

        serviceScope.launch {
            app.database.appOverrideDao().observeAll().collect { overrides ->
                appOverrides = overrides.associateBy { it.packageName }
            }
        }
        settingsJob = serviceScope.launch {
            latestSettings = app.preferences.settings.first()
            app.discordTransport.transportMode = latestSettings.transportMode
            runCatching { app.database.artworkCacheDao().pruneExpired(System.currentTimeMillis()) }
            app.preferences.settings.collect { settings ->
                val transportChanged = latestSettings.transportMode != settings.transportMode
                if (transportChanged) dispatcher.clearKeepOpen("transport_changed", latestSettings.discordAppId)
                latestSettings = settings
                app.discordTransport.transportMode = settings.transportMode
            }
        }

        statusJob = serviceScope.launch {
            RpcCoordinator.state.map { it.mode != RpcMode.NONE && it.hasLiveActivity }.distinctUntilChanged().collectLatest { active ->
                if (active) {
                    while (isActive) {
                        app.discordTransport.fallback.syncToken()
                        syncDiagnostics()
                        delay(500L)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInPlace(
            lastNotificationTitle.ifEmpty { "Bloom" },
            lastNotificationText.ifEmpty { "Ready" },
        )

        val action = intent?.action ?: return START_STICKY
        serviceScope.launch {
            latestSettings = app.preferences.settings.first()

            when (action) {
                ACTION_SET_MODE -> {
                    val modeName = intent.getStringExtra(EXTRA_MODE) ?: RpcMode.NONE.name
                    val target = runCatching { RpcMode.valueOf(modeName) }.getOrDefault(RpcMode.NONE)
                    applyMode(target)
                }
                ACTION_PAUSE, ACTION_STOP -> {
                    applyMode(RpcMode.NONE)
                }
                ACTION_START -> {
                    val modeName = intent.getStringExtra(EXTRA_MODE)
                    val target = modeName?.let { runCatching { RpcMode.valueOf(it) }.getOrNull() }
                        ?: latestSettings.rpcMode.takeIf { it != RpcMode.NONE }
                        ?: RpcMode.APPS
                    applyMode(target)
                }
                ACTION_SHUTDOWN -> {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private suspend fun applyMode(target: RpcMode) {
        app.preferences.setRpcMode(target)
        app.preferences.setBroadcasting(target != RpcMode.NONE)

        RpcCoordinator.switchMode(
            target = target,
            scope = serviceScope,
            onClearPresence = { reason ->
                unregisterMediaSessions()
                ytThumbnailGuard.reset()
                // Keep AIDL session open while switching between active modes; only disconnect on NONE
                dispatcher.pauseAndClear(
                    reason = reason,
                    disconnectAfterClear = (target == RpcMode.NONE),
                    targetAppId = latestSettings.discordAppId,
                )
                updateNotificationInPlace("Bloom", if (target == RpcMode.NONE) "Paused" else "Switching…")
                syncDiagnostics()
            },
            onBeginGeneration = {
                val nextGen = RpcCoordinator.state.value.generation + 1L
                dispatcher.beginGeneration(nextGen, latestSettings.discordAppId)
                nextGen
            },
            onStartSource = { mode, gen ->
                when (mode) {
                    RpcMode.MEDIA -> startMediaSource(gen)
                    RpcMode.APPS -> startAppSource(gen)
                    RpcMode.CUSTOM -> startCustomSource(gen)
                    RpcMode.NONE -> Job().apply { complete() }
                }
            },
        )
    }

    // -------------------------------------------------------------------------
    // Independent Source 1: MEDIA ONLY (iTunes -> Deezer -> bloom-api JPEG q84)
    // -------------------------------------------------------------------------
    private fun startMediaSource(generation: Long): Job = serviceScope.launch {
        val arbitrator = MediaArbitrator()
        var pausedSinceMs = -1L
        var pausedSessionKey: String? = null
        var previousSettings = latestSettings

        BloomNotificationListener.requestRebindIfDisconnected(this@BloomService)
        registerMediaSessionsListener()
        requeryAllMediaSources()

        val refreshCollector = launch {
            EngineBus.mediaRefreshSeq.collect { requeryAllMediaSources() }
        }
        val nlsTokenCollector = launch {
            EngineBus.notificationSessionTokens.collect { requeryAllMediaSources() }
        }

        try {
            var lastRequeryMs = 0L
            while (isActive) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                if (nowElapsed - lastRequeryMs >= 1_500L) {
                    lastRequeryMs = nowElapsed
                    BloomNotificationListener.requestRebindIfDisconnected(this@BloomService)
                    requeryAllMediaSources()
                }

                val settings = latestSettings
                val identity = settings.spoofTarget
                val presentationChanged = settings.spoofPrivacyMode != previousSettings.spoofPrivacyMode ||
                    settings.privacyMode != previousSettings.privacyMode ||
                    settings.spoofShowArtwork != previousSettings.spoofShowArtwork ||
                    settings.spoofShowTimestamps != previousSettings.spoofShowTimestamps
                if (identity != previousSettings.spoofTarget || settings.privacyMode != previousSettings.privacyMode ||
                    (identity != SpoofTarget.NONE && presentationChanged)
                ) {
                    dispatcher.clearKeepOpen("streaming_settings_changed", settings.discordAppId)
                }
                previousSettings = settings
                val events = synchronized(activeMediaLock) { activeMediaSnapshot } +
                    EngineBus.notificationMedia.value.values
                val rawWinner = arbitrator.selectWinner(
                    candidates = events.map { it.candidate },
                    nowElapsedMs = nowElapsed,
                    packagePriorities = appOverrides.mapValues { it.value.priority },
                )
                val mediaIdentity = rawWinner?.let { streamingIdentity(settings, it.packageName) } ?: SpoofTarget.NONE
                val showPaused = if (mediaIdentity == SpoofTarget.NONE) settings.showPausedMedia else settings.spoofShowPaused
                val pausedKey = rawWinner?.takeIf { it.playbackState == MediaPlaybackStates.STATE_PAUSED }?.key
                if (pausedKey != pausedSessionKey) {
                    pausedSessionKey = pausedKey
                    pausedSinceMs = nowElapsed
                }
                val isMediaActive = rawWinner?.playbackState == MediaPlaybackStates.STATE_PLAYING ||
                    rawWinner?.playbackState == MediaPlaybackStates.STATE_BUFFERING

                val chosenEvent = if (rawWinner != null) {
                    if (isMediaActive) {
                        events.firstOrNull { it.candidate.key == rawWinner.key }
                    } else if (!settings.instantClear && showPaused && pausedKey != null) {
                        if ((nowElapsed - pausedSinceMs) / 1000L <= settings.pausedMediaTimeoutSec) {
                            events.firstOrNull { it.candidate.key == rawWinner.key }
                        } else null
                    } else null
                } else null

                activeMediaCandidate = chosenEvent?.candidate
                val payload = when {
                    chosenEvent != null ->
                        buildMediaPayload(settings, arbitrator, chosenEvent, generation, nowWall, nowElapsed)
                    rawWinner == null && settings.spoofShowBrowsing &&
                        (identity != SpoofTarget.NONE || appOverrides.values.any { it.streamingIdentity in listOf("NETFLIX", "CRUNCHYROLL") }) ->
                        buildBrowsingPayload(settings)
                    else -> null
                }
                if (payload != null) {
                    val playing = chosenEvent?.candidate?.playbackState == MediaPlaybackStates.STATE_PLAYING
                    dispatchIfActive(generation, RpcMode.MEDIA, payload, isPlaybackActive = playing)
                } else {
                    dispatcher.clearKeepOpen("waiting_for_media", settings.discordAppId)
                    val nlsOk = BloomNotificationListener.hasNotificationListenerAccess(this@BloomService)
                    RpcCoordinator.updateState {
                        if (it.generation == generation) {
                            it.copy(
                                hasLiveActivity = false,
                                isPlaybackActive = false,
                                streamingIdentity = SpoofTarget.NONE,
                                title = "Waiting for media",
                                subtitle = if (EngineBus.nlsConnected.value || nlsOk) {
                                    "Play LastWave, Spotify, YouTube, or any player"
                                } else {
                                    "Enable Notification Access for media"
                                },
                                largeImageUrl = "",
                                smallImageUrl = "",
                                startEpochSec = 0L,
                                endEpochSec = 0L,
                                sourcePackage = "",
                                sourceLabel = "",
                            )
                        } else it
                    }
                    updateNotificationInPlace("Bloom • Media", "Waiting for playback")
                }

                delay(750L)
            }
        } finally {
            refreshCollector.cancel()
            nlsTokenCollector.cancel()
            unregisterMediaSessions()
        }
    }

    private fun registerMediaSessionsListener() {
        runCatching {
            val mgr = getSystemService(MediaSessionManager::class.java) ?: return
            mediaSessionManager = mgr
            mgr.addOnActiveSessionsChangedListener(
                activeSessionsListener,
                BloomNotificationListener.componentName(this),
            )
        }
    }

    private fun requeryAllMediaSources() {
        val merged = LinkedHashMap<String, MediaController>()

        runCatching {
            val mgr = mediaSessionManager ?: getSystemService(MediaSessionManager::class.java)?.also {
                mediaSessionManager = it
            }
            val list = mgr?.getActiveSessions(BloomNotificationListener.componentName(this)).orEmpty()
            for (ctrl in list) {
                merged["${ctrl.packageName}:${ctrl.sessionToken.hashCode()}"] = ctrl
            }
        }

        for ((_, token) in EngineBus.notificationSessionTokens.value) {
            runCatching {
                val ctrl = MediaController(this, token)
                val key = "${ctrl.packageName}:${ctrl.sessionToken.hashCode()}"
                if (key !in merged) {
                    merged[key] = ctrl
                }
            }
        }

        rebuildAndRefreshMedia(merged.values.toList())
    }

    private fun rebuildAndRefreshMedia(controllers: List<MediaController>) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val desiredKeys = controllers.map { "${it.packageName}:${it.sessionToken.hashCode()}" }.toSet()

        synchronized(activeMediaLock) {
            val removed = registeredControllers.keys.filter { it !in desiredKeys }
            for (k in removed) {
                val ctrl = registeredControllers.remove(k)
                val cb = registeredCallbacks.remove(k)
                if (ctrl != null && cb != null) {
                    runCatching { ctrl.unregisterCallback(cb) }
                }
            }
            for (ctrl in controllers) {
                val key = "${ctrl.packageName}:${ctrl.sessionToken.hashCode()}"
                if (key !in registeredControllers) {
                    val cb = object : MediaController.Callback() {
                        override fun onMetadataChanged(metadata: MediaMetadata?) {
                            refreshSnapshotFromRegistered()
                        }

                        override fun onPlaybackStateChanged(state: PlaybackState?) {
                            refreshSnapshotFromRegistered()
                        }

                        override fun onSessionDestroyed() {
                            requeryAllMediaSources()
                        }
                    }
                    runCatching {
                        ctrl.registerCallback(cb)
                        registeredControllers[key] = ctrl
                        registeredCallbacks[key] = cb
                    }
                }
            }
        }
        refreshSnapshotFromRegistered(nowElapsed)
    }

    private fun refreshSnapshotFromRegistered(nowElapsed: Long = SystemClock.elapsedRealtime()) {
        val events = synchronized(activeMediaLock) {
            registeredControllers.values.toList().mapIndexedNotNull { index, ctrl ->
                val meta = ctrl.metadata ?: return@mapIndexedNotNull null
                val pb = ctrl.playbackState
                val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                    ?: return@mapIndexedNotNull null
                val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: ""
                val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
                val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)

                val directUri = meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                // Required priority: ART -> ALBUM_ART -> DISPLAY_ICON
                val bitmap: Bitmap? = meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

                val candidate = MediaSessionCandidate(
                    key = "${ctrl.packageName}:${ctrl.sessionToken.hashCode()}",
                    packageName = ctrl.packageName,
                    title = title,
                    artist = artist,
                    album = album,
                    playbackState = pb?.state ?: MediaPlaybackStates.STATE_NONE,
                    positionMs = pb?.position ?: 0L,
                    durationMs = durationMs,
                    playbackSpeed = pb?.playbackSpeed ?: 1f,
                    lastPositionUpdateElapsedMs = pb?.lastPositionUpdateTime ?: nowElapsed,
                    activeListIndex = index,
                    artworkUri = directUri,
                    lastSeenElapsedMs = nowElapsed,
                )
                ActiveMediaEvent(
                    candidate = candidate,
                    artworkBitmap = bitmap,
                    artworkUri = directUri?.takeIf { !it.startsWith("https://") }
                        ?.let { runCatching { Uri.parse(it) }.getOrNull() },
                )
            }
        }
        synchronized(activeMediaLock) {
            activeMediaSnapshot = events
        }
    }

    private fun unregisterMediaSessions() {
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
        synchronized(activeMediaLock) {
            registeredControllers.forEach { (key, ctrl) ->
                registeredCallbacks[key]?.let { runCatching { ctrl.unregisterCallback(it) } }
            }
            registeredControllers.clear()
            registeredCallbacks.clear()
            activeMediaSnapshot = emptyList()
        }
    }

    // -------------------------------------------------------------------------
    // Independent Source 2: APPS ONLY
    // -------------------------------------------------------------------------
    private fun startAppSource(generation: Long): Job = serviceScope.launch {
        val debounce = AppDebounceMachine(
            appSwitchDebounceMs = 100L,
            launcherGraceHoldMs = latestSettings.launcherGraceHoldMs,
        )
        var sessionPkg = ""
        var sessionStartSec = 0L

        val a11yCollector = launch {
            EngineBus.foregroundCandidate.collect { pkg ->
                if (!screenInteractive && latestSettings.pauseOnScreenOff) return@collect
                debounce.launcherGraceHoldMs = if (latestSettings.instantClear) 0L else latestSettings.launcherGraceHoldMs
                debounce.onCandidate(pkg, SystemClock.elapsedRealtime(), dynamicIgnored, dynamicLaunchers)
            }
        }

        try {
            var lastUsageQueryMs = 0L
            var previousTransport = latestSettings.transportMode
            var previousOverride: com.frmewtwo.bloom.data.db.AppOverrideEntity? = null
            var previousPrivacy = latestSettings.privacyMode
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val settings = latestSettings
                debounce.launcherGraceHoldMs = if (settings.instantClear) 0L else settings.launcherGraceHoldMs

                if (!screenInteractive && settings.pauseOnScreenOff) {
                    delay(1_000L)
                    continue
                }

                if (!EngineBus.a11yConnected.value && AppDetector.hasUsageAccess(this@BloomService) &&
                    now - lastUsageQueryMs >= settings.usagePollIntervalMs
                ) {
                    lastUsageQueryMs = now
                    AppDetector.queryLatestForegroundPackage(
                        context = this@BloomService,
                        ignoredPackages = dynamicIgnored,
                        lookbackMs = AppDetector.DEFAULT_LOOKBACK_MS,
                    )?.let { pkg ->
                        debounce.onCandidate(pkg, now, dynamicIgnored, dynamicLaunchers)
                    }
                }

                val appChanged = debounce.tick(now)
                val currentOverride = debounce.committedPackage?.let(appOverrides::get)
                val settingsChanged = settings.transportMode != previousTransport ||
                    settings.privacyMode != previousPrivacy || currentOverride != previousOverride
                previousTransport = settings.transportMode
                previousPrivacy = settings.privacyMode
                previousOverride = currentOverride
                if (appChanged || settingsChanged) {
                    val pkg = debounce.committedPackage
                    activeAppPackage = pkg
                    if (pkg != null) {
                        if (sessionPkg != pkg) {
                            sessionPkg = pkg
                            sessionStartSec = System.currentTimeMillis() / 1000L
                        }
                        val payload = buildAppPayload(settings, pkg, sessionStartSec, generation)
                        if (payload != null) {
                            dispatchIfActive(generation, RpcMode.APPS, payload)
                        } else {
                            dispatcher.clearKeepOpen("app_override_hidden", settings.discordAppId)
                        }
                    } else {
                        sessionPkg = ""
                        sessionStartSec = 0L
                        dispatcher.clearKeepOpen("launcher_or_none", settings.discordAppId)
                        RpcCoordinator.updateState {
                            if (it.generation == generation) {
                                it.copy(
                                    hasLiveActivity = false,
                                    isPlaybackActive = false,
                                    title = "Waiting for app",
                                    subtitle = "Open any app to show presence",
                                    largeImageUrl = "",
                                    smallImageUrl = "",
                                    startEpochSec = 0L,
                                    endEpochSec = 0L,
                                    sourcePackage = "",
                                    sourceLabel = "",
                                )
                            } else it
                        }
                        updateNotificationInPlace("Bloom • Apps", "Waiting for app")
                    }
                }
                delay(120L)
            }
        } finally {
            a11yCollector.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // Independent Source 3: CUSTOM ONLY
    // -------------------------------------------------------------------------
    private fun startCustomSource(generation: Long): Job = serviceScope.launch {
        val customStartSec = System.currentTimeMillis() / 1000L
        app.preferences.settings.collect { settings ->
            val payload = buildCustomPayload(settings, customStartSec)
            dispatchIfActive(generation, RpcMode.CUSTOM, payload)
        }
    }

    // -------------------------------------------------------------------------
    // Payload Builders & Dispatch
    // -------------------------------------------------------------------------
    private suspend fun dispatchIfActive(
        generation: Long,
        mode: RpcMode,
        payload: PresencePayload,
        isPlaybackActive: Boolean = true,
    ) {
        if (RpcCoordinator.state.value.generation != generation || RpcCoordinator.state.value.mode != mode) {
            return
        }
        runCatching {
            app.database.recentActivityDao().upsert(
                RecentActivityEntity(
                    key = "${payload.sourcePackage}:${payload.details}",
                    title = payload.details.ifBlank { payload.name },
                    subtitle = payload.state,
                    verb = payload.verb.label,
                    packageName = payload.sourcePackage,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }
        val displayTitle = payload.details.ifBlank { payload.name }
        val displaySubtitle = payload.state.ifBlank { payload.name }
        val displaySource = payload.sourceLabel.ifBlank { payload.name }
        RpcCoordinator.updateState {
            if (it.generation == generation) {
                it.copy(
                    mode = mode,
                    isBroadcasting = true,
                    hasLiveActivity = true,
                    isPlaybackActive = isPlaybackActive,
                    streamingIdentity = SpoofTarget.entries.firstOrNull { it.appId == payload.applicationIdOverride }
                        ?: SpoofTarget.NONE,
                    title = displayTitle,
                    subtitle = displaySubtitle,
                    verb = payload.verb,
                    largeImageUrl = payload.largeImageUrl,
                    smallImageUrl = payload.smallImageUrl,
                    startEpochSec = payload.startEpochSec,
                    endEpochSec = payload.endEpochSec,
                    sourcePackage = payload.sourcePackage,
                    sourceLabel = displaySource,
                    lastActiveTitle = displayTitle,
                    lastActiveSubtitle = displaySubtitle,
                    lastActiveSource = displaySource,
                    diagnostics = it.diagnostics.copy(
                        lastLargeImage = payload.largeImageUrl,
                        lastSmallImage = payload.smallImageUrl,
                    ),
                )
            } else it
        }
        updateNotificationInPlace(
            "${payload.verb.label} ${payload.name}",
            payload.details.ifBlank { payload.state },
        )
        dispatcher.enqueue(generation, payload)
    }

    private fun buildCustomPayload(settings: BloomSettings, defaultStartSec: Long): PresencePayload {
        val c = settings.customRpc
        val (startSec, endSec) = when (c.timestampMode) {
            TimestampMode.ELAPSED -> defaultStartSec to 0L
            TimestampMode.REMAINING -> 0L to c.customEndEpochSec
            TimestampMode.CUSTOM -> c.customStartEpochSec to c.customEndEpochSec
            TimestampMode.OFF -> 0L to 0L
        }
        val payload = PresencePayload(
            name = c.name.ifBlank { "Bloom" },
            verb = c.verb,
            statusDisplayMode = c.statusDisplayMode,
            details = c.details,
            state = c.state,
            largeImageUrl = PresenceValidator.sanitizeImageUrl(c.largeImageUrl),
            largeText = c.largeText,
            smallImageUrl = PresenceValidator.sanitizeImageUrl(c.smallImageUrl),
            smallText = c.smallText,
            startEpochSec = startSec,
            endEpochSec = endSec,
            button1 = if (c.button1Label.isNotBlank() && c.button1Url.isNotBlank()) {
                PresenceButton(c.button1Label, c.button1Url)
            } else null,
            button2 = if (c.button2Label.isNotBlank() && c.button2Url.isNotBlank()) {
                PresenceButton(c.button2Label, c.button2Url)
            } else null,
            sourcePackage = packageName,
            sourceLabel = "Custom",
        )
        return if (settings.privacyMode) ActivityFormatter.applyPrivacyMode(payload) else payload
    }

    private suspend fun buildAppPayload(
        settings: BloomSettings,
        pkg: String,
        sessionStartSec: Long,
        generation: Long,
    ): PresencePayload? {
        val override = app.database.appOverrideDao().get(pkg)
        if (override?.hidden == true) return null

        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val verb = override?.verbOverride?.takeIf { !it.equals("Auto", ignoreCase = true) }
            ?.let { ActivityVerb.fromLabel(it) }
            ?: Categorizer.categorizePackage(packageManager, pkg)
        val statusDisplay = override?.statusDisplayOverride?.let { StatusDisplayMode.fromSdkValue(it) }
            ?: settings.defaultStatusDisplayMode
        val showTs = settings.showElapsedTimestamps && (override?.showTimestamps ?: true)
        val showArt = override?.showArtwork ?: true
        val privateMode = settings.privacyMode || (override?.privacyMode == true)
        val startSec = if (showTs) sessionStartSec else 0L

        val battery = batteryLabel()
        val name = override?.customName?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel, battery = battery) } ?: appLabel
        val title = override?.customTitle?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel, battery = battery) } ?: appLabel
        val details = override?.customDetails?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel, battery = battery) } ?: "On Android"

        if (privateMode) {
            return ActivityFormatter.applyPrivacyMode(
                PresencePayload(
                    name = name,
                    verb = verb,
                    statusDisplayMode = statusDisplay,
                    details = title,
                    state = details,
                    sourcePackage = pkg,
                    sourceLabel = appLabel,
                ),
            )
        }

        val customLarge = PresenceValidator.sanitizeImageUrl(override?.largeImageOverride)
        val customSmall = PresenceValidator.sanitizeImageUrl(override?.smallImageOverride)
        val iconUrl = if (!showArt) {
            ""
        } else {
            customLarge.ifEmpty {
                app.artworkPipeline.peekL1AppIcon(pkg) ?: app.artworkPipeline.resolveAppIcon(
                    packageName = pkg,
                    apiBaseUrl = settings.bloomApiUrl,
                    apiKey = settings.bloomApiKey,
                    onLateReady = { lateUrl ->
                        serviceScope.launch {
                            if (latestSettings.privacyMode || activeAppPackage != pkg ||
                                appOverrides[pkg]?.let { it.hidden || it.privacyMode || !it.showArtwork } == true
                            ) return@launch
                            dispatchIfActive(
                                generation,
                                RpcMode.APPS,
                                PresencePayload(
                                    name = name, verb = verb, statusDisplayMode = statusDisplay,
                                    details = title, state = details,
                                    largeImageUrl = lateUrl, largeText = appLabel,
                                    smallImageUrl = customSmall, smallText = if (customSmall.isNotEmpty()) appLabel else "",
                                    startEpochSec = startSec, sourcePackage = pkg, sourceLabel = appLabel,
                                    button1 = appButton(override?.button1Label, override?.button1Url),
                                    button2 = appButton(override?.button2Label, override?.button2Url),
                                ),
                            )
                        }
                    },
                ).orEmpty()
            }
        }

        return PresencePayload(
            name = name, verb = verb, statusDisplayMode = statusDisplay,
            details = title, state = details,
            largeImageUrl = iconUrl, largeText = appLabel,
            smallImageUrl = if (showArt) customSmall else "",
            smallText = if (showArt && customSmall.isNotEmpty()) appLabel else "",
            startEpochSec = startSec, sourcePackage = pkg, sourceLabel = appLabel,
            button1 = appButton(override?.button1Label, override?.button1Url),
            button2 = appButton(override?.button2Label, override?.button2Url),
        )
    }

    private fun batteryLabel(): String =
        getSystemService(android.os.BatteryManager::class.java)
            ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }?.let { "$it%" }.orEmpty()

    private fun streamingIdentity(settings: BloomSettings, pkg: String): SpoofTarget {
        if (settings.transportMode == com.frmewtwo.bloom.data.prefs.TransportMode.FALLBACK_ONLY) return SpoofTarget.NONE
        val override = appOverrides[pkg]?.streamingIdentity
        return SpoofTarget.entries.firstOrNull { it.name == override }
            ?: settings.spoofTarget.takeIf { pkg in it.packageNames }
            ?: SpoofTarget.NONE
    }

    private fun appButton(label: String?, url: String?): PresenceButton? {
        if (label.isNullOrBlank() || url.isNullOrBlank()) return null
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return null
        return PresenceValidator.sanitizeButton(PresenceButton(label, url))
    }

    private suspend fun buildBrowsingPayload(settings: BloomSettings): PresencePayload? {
        if (!screenInteractive) return null
        val foregroundPackage = if (EngineBus.a11yConnected.value) {
            EngineBus.foregroundCandidate.value
        } else if (AppDetector.hasUsageAccess(this)) {
            AppDetector.queryLatestForegroundPackage(this)
        } else null
        val packageName = foregroundPackage ?: return null
        val identity = streamingIdentity(settings, packageName)
        if (identity == SpoofTarget.NONE) return null
        val override = app.database.appOverrideDao().get(packageName)
        if (override?.hidden == true) return null
        val privateMode = settings.privacyMode || settings.spoofPrivacyMode || override?.privacyMode == true
        return PresencePayload(
            name = identity.label,
            verb = ActivityVerb.WATCHING,
            statusDisplayMode = StatusDisplayMode.NAME,
            details = if (privateMode) "Watching ${identity.label}" else "Browsing",
            state = if (privateMode) "Privacy mode" else "Browsing catalog",
            sourcePackage = packageName,
            sourceLabel = identity.label,
            applicationIdOverride = identity.appId,
        )
    }

    private suspend fun buildMediaPayload(
        settings: BloomSettings,
        arbitrator: MediaArbitrator,
        event: ActiveMediaEvent,
        generation: Long,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): PresencePayload? {
        val c = event.candidate
        if (c.title.isBlank()) return null
        val override = app.database.appOverrideDao().get(c.packageName)
        if (override?.hidden == true) return null

        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(c.packageName, 0)).toString()
        }.getOrDefault(c.packageName.substringAfterLast('.'))

        val identity = streamingIdentity(settings, c.packageName)
        val spoofing = identity != SpoofTarget.NONE
        val identityId = identity.appId.takeIf { spoofing }
        val sourceLabel = if (spoofing) identity.label else appLabel
        val isYouTubeVideo = MusicArtworkResolver.isYouTubeVideoPackage(c.packageName)
        val verb = if (spoofing) ActivityVerb.WATCHING else override?.verbOverride?.takeIf { !it.equals("Auto", ignoreCase = true) }
            ?.let { ActivityVerb.fromLabel(it) }
            ?: if (isYouTubeVideo) ActivityVerb.WATCHING else Categorizer.categorizeMedia(
                c.packageName,
                hasVideoDurationHint = c.durationMs > 8 * 60 * 1000L,
            )
        val statusDisplay = if (spoofing) StatusDisplayMode.NAME else override?.statusDisplayOverride?.let { StatusDisplayMode.fromSdkValue(it) }
            ?: settings.defaultStatusDisplayMode

        val privateMode = settings.privacyMode || override?.privacyMode == true ||
            (spoofing && settings.spoofPrivacyMode)
        val showArt = (override?.showArtwork ?: true) && (!spoofing || settings.spoofShowArtwork)
        val showTs = settings.showElapsedTimestamps && (override?.showTimestamps ?: true) &&
            (!spoofing || settings.spoofShowTimestamps)
        val isLive = ActivityFormatter.isLiveStream(c.durationMs, c.title, c.artist)
        val isPlaying = c.playbackState == MediaPlaybackStates.STATE_PLAYING
        val statusText = if (c.playbackState == MediaPlaybackStates.STATE_BUFFERING && spoofing) {
            "Buffering"
        } else ActivityFormatter.resolvePlaybackStatusLabel(isLive = isLive, isPlaying = isPlaying)
        val formattedTitle = ActivityFormatter.formatEpisodeTitle(c.title)

        val episodeMatch = Regex("""(?i)\bS(\d+)\s*E(\d+)\b""").find(c.title)
        val durationSeconds = c.durationMs / 1000L
        val duration = if (durationSeconds > 0L) {
            "${durationSeconds / 60L}:${(durationSeconds % 60L).toString().padStart(2, '0')}"
        } else ""
        val battery = batteryLabel()
        fun expand(template: String) = TemplateExpander.expand(
            template, appLabel, formattedTitle, c.artist, c.album,
            battery = battery, playback = statusText, season = episodeMatch?.groupValues?.get(1).orEmpty(),
            episode = episodeMatch?.groupValues?.get(2).orEmpty(), duration = duration,
        )

        val name = if (spoofing) identity.label else override?.customName?.takeIf { it.isNotBlank() }
            ?.let { expand(it) } ?: appLabel

        if (privateMode) {
            return ActivityFormatter.applyPrivacyMode(
                PresencePayload(
                    name = name,
                    verb = verb,
                    statusDisplayMode = statusDisplay,
                    details = formattedTitle,
                    state = c.artist,
                    sourcePackage = c.packageName,
                    sourceLabel = sourceLabel,
                    applicationIdOverride = identityId,
                ),
            )
        }

        val rawTs = arbitrator.computeTimestamps(c, nowWallMs, nowElapsedMs)
        val startSec = if (showTs && settings.mediaTimestampMode != TimestampMode.REMAINING && settings.mediaTimestampMode != TimestampMode.OFF) {
            rawTs?.startEpochSec ?: if (isLive && isPlaying) nowWallMs / 1000L else 0L
        } else 0L
        val endSec = if (!isLive && showTs &&
            (settings.mediaTimestampMode == TimestampMode.REMAINING ||
                (settings.mediaTimestampMode == null && settings.showMediaProgressBar))
        ) rawTs?.endEpochSec ?: 0L else 0L

        val details = override?.customTitle?.takeIf { it.isNotBlank() }
            ?.let { expand(it) } ?: formattedTitle
        val state = if (spoofing && !isPlaying) statusText else override?.customDetails?.takeIf { it.isNotBlank() }
            ?.let { expand(it) }
            ?: c.artist.ifBlank { c.album.ifBlank { sourceLabel } }

        val customLarge = PresenceValidator.sanitizeImageUrl(override?.largeImageOverride)
        val customSmall = PresenceValidator.sanitizeImageUrl(override?.smallImageOverride)
        val appIconSmall = if (!showArt || spoofing) {
            ""
        } else {
            customSmall.ifEmpty {
                if (settings.showAppBadgeOnMedia) {
                    app.artworkPipeline.peekL1AppIcon(c.packageName)
                        ?: app.artworkPipeline.getCachedAppIcon(c.packageName).orEmpty()
                } else ""
            }
        }
        val smallBadgeText = "$appLabel · $statusText"

        val resolvedLarge = if (!showArt) {
            ""
        } else {
            customLarge.ifEmpty {
                if (isYouTubeVideo) {
                    resolveYouTubeArtwork(settings, event, c.packageName)
                } else {
                    app.artworkPipeline.resolveMusicArtwork(
                        title = c.title,
                        artist = c.artist,
                        directUrl = c.artworkUri,
                        bitmap = event.artworkBitmap,
                        uri = event.artworkUri,
                        apiBaseUrl = settings.bloomApiUrl,
                        apiKey = settings.bloomApiKey,
                        allowBitmapUpload = settings.uploadYouTubeCoverArt,
                        onLateReady = { lateUrl ->
                            serviceScope.launch {
                                // The media loop applies current identity and privacy settings to cached artwork.
                                val active = activeMediaCandidate
                                if (latestSettings.privacyMode || active == null || active.key != c.key || active.title != c.title ||
                                    active.artist != c.artist || active.playbackState != c.playbackState ||
                                    spoofing || streamingIdentity(latestSettings, c.packageName) != SpoofTarget.NONE ||
                                    appOverrides[c.packageName]?.let { it.hidden || it.privacyMode || !it.showArtwork } == true
                                ) return@launch
                                dispatchIfActive(
                                    generation,
                                    RpcMode.MEDIA,
                                    PresencePayload(
                                        name = name, verb = verb, statusDisplayMode = statusDisplay,
                                        details = details, state = state,
                                        largeImageUrl = lateUrl, largeText = c.album.ifBlank { formattedTitle },
                                        smallImageUrl = if (lateUrl != appIconSmall) appIconSmall else "",
                                        smallText = smallBadgeText, startEpochSec = startSec, endEpochSec = endSec,
                                        sourcePackage = c.packageName, sourceLabel = appLabel,
                                        button1 = appButton(override?.button1Label, override?.button1Url),
                                        button2 = appButton(override?.button2Label, override?.button2Url),
                                    ),
                                    isPlaybackActive = isPlaying,
                                )
                            }
                        },
                    ) ?: appIconSmall
                }
            }
        }

        return PresencePayload(
            name = name, verb = verb, statusDisplayMode = statusDisplay,
            details = details, state = state,
            largeImageUrl = resolvedLarge, largeText = c.album.ifBlank { formattedTitle },
            smallImageUrl = if (resolvedLarge != appIconSmall) appIconSmall else "",
            smallText = if (spoofing) "" else smallBadgeText, startEpochSec = startSec, endEpochSec = endSec,
            sourcePackage = c.packageName, sourceLabel = sourceLabel,
            applicationIdOverride = identityId,
            button1 = appButton(override?.button1Label, override?.button1Url),
            button2 = appButton(override?.button2Label, override?.button2Url),
        )
    }

    private suspend fun resolveYouTubeArtwork(
        settings: BloomSettings,
        event: ActiveMediaEvent,
        pkg: String,
    ): String {
        val c = event.candidate
        if (settings.uploadYouTubeCoverArt && (event.artworkBitmap != null || event.artworkUri != null)) {
            val encoded = withContext(Dispatchers.Default) {
                when {
                    event.artworkBitmap != null -> BitmapProcessor.encodeMediaBitmapJpeg(event.artworkBitmap)
                    event.artworkUri != null -> BitmapProcessor.decodeUriToJpeg(contentResolver, event.artworkUri)
                    else -> null
                }
            }
            if (encoded != null) {
                val hash = BitmapProcessor.sha256Hex(encoded)
                if (ytThumbnailGuard.isStaleOnTitleChange(c.title, hash)) {
                    // Wait 500ms for YouTube to swap the thumbnail bitmap before uploading
                    delay(500L)
                    requeryAllMediaSources()
                    return app.artworkPipeline.getCachedAppIcon(pkg).orEmpty()
                }
                val uploaded = app.artworkPipeline.uploadVideoThumbnailJpeg(
                    bitmap = null,
                    uri = null,
                    apiBaseUrl = settings.bloomApiUrl,
                    apiKey = settings.bloomApiKey,
                    precomputedBytes = encoded,
                )
                if (!uploaded.isNullOrEmpty()) {
                    ytThumbnailGuard.commit(c.title, hash)
                    return uploaded
                }
            }
        }
        // Fallback ONLY if bitmap is null or upload is OFF
        return app.artworkPipeline.resolveAppIcon(
            packageName = pkg,
            apiBaseUrl = settings.bloomApiUrl,
            apiKey = settings.bloomApiKey,
            onLateReady = {},
        ).orEmpty()
    }

    private fun syncDiagnostics() {
        val transport = app.discordTransport
        val currentMode = RpcCoordinator.state.value.mode
        val isActive = currentMode != RpcMode.NONE

        val bloomState = when {
            transport.isConnecting -> BloomPresence.Connecting
            !isActive -> if (transport.lastAction.startsWith("CLEAR")) BloomPresence.Paused else BloomPresence.Idle
            transport.isOpen -> BloomPresence.Connected
            transport.lastError.isNotBlank() -> BloomPresence.Error
            transport.hasPublishedActivity -> BloomPresence.Disconnected
            else -> BloomPresence.Idle
        }

        val usageOk = AppDetector.hasUsageAccess(this)
        val nlsOk = BloomNotificationListener.hasNotificationListenerAccess(this)
        val detectorSource = when (AppDetector.selectActiveMode(EngineBus.a11yConnected.value, usageOk)) {
            DetectorMode.ACCESSIBILITY -> "Accessibility (Boost)"
            DetectorMode.USAGE_STATS -> "UsageStats (${latestSettings.usagePollIntervalMs}ms)"
            DetectorMode.NONE -> "None (grant Usage Access)"
        } + when {
            EngineBus.nlsConnected.value -> " | NLS"
            nlsOk -> " | NLS granted (rebinding)"
            else -> " | NLS off"
        }

        val mediaCount = synchronized(activeMediaLock) { activeMediaSnapshot.size } +
            EngineBus.notificationSessionTokens.value.size

        RpcCoordinator.updateState { snap ->
            snap.copy(
                connectionState = bloomState,
                isBroadcasting = isActive,
                diagnostics = snap.diagnostics.copy(
                    transport = transport.activeBackendName,
                    connectedPackage = transport.connectedPackage.ifEmpty { "-" },
                    lastRpcAction = transport.lastAction,
                    lastAckJson = transport.lastAckJson,
                    activeDetectorSource = detectorSource,
                    activeMediaSessionCount = mediaCount,
                    lastApiStatus = app.apiClient.lastStatus,
                    lastError = transport.lastError,
                    isTransportOpen = transport.isOpen,
                    isConnectingAttempt = transport.isConnecting,
                    hasPublishedActivity = transport.hasPublishedActivity,
                    rpcLogEvents = transport.recentEvents(),
                ),
            )
        }
    }

    private fun refreshDynamicFilters() {
        val ignored = HashSet(staticIgnoredPackages)
        runCatching {
            val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            defaultIme?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let { ignored.add(it) }
            getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let { ignored.add(it) }
            }
        }
        val launchers = HashSet(extraLaunchers)
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY).forEach { info ->
                info.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let { launchers.add(it) }
            }
        }
        dynamicIgnored = ignored
        dynamicLaunchers = launchers
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, BloomService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bloom_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun startForegroundInPlace(title: String, text: String) {
        lastNotificationTitle = title
        lastNotificationText = text
        val notification = buildNotification(title, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotificationInPlace(title: String, text: String) {
        if (title == lastNotificationTitle && text == lastNotificationText) return
        lastNotificationTitle = title
        lastNotificationText = text
        notificationManager.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        serviceScope.launch {
            RpcCoordinator.stopAll { reason ->
                dispatcher.pauseAndClear(reason, disconnectAfterClear = true, targetAppId = latestSettings.discordAppId)
            }
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        app.discordTransport.setStateListener(null)
        runCatching { unregisterReceiver(screenReceiver) }
        settingsJob?.cancel()
        statusJob?.cancel()
        unregisterMediaSessions()
        CoroutineScope(Dispatchers.IO).launch {
            kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                dispatcher.pauseAndClear(
                    reason = "service_destroy",
                    disconnectAfterClear = true,
                    targetAppId = latestSettings.discordAppId,
                )
            }
        }
        RpcCoordinator.forceIdleUi("Stopped", paused = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "bloom_presence_channel"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.frmewtwo.bloom.action.START"
        const val ACTION_STOP = "com.frmewtwo.bloom.action.STOP"
        const val ACTION_PAUSE = "com.frmewtwo.bloom.action.PAUSE"
        const val ACTION_SET_MODE = "com.frmewtwo.bloom.action.SET_MODE"
        const val ACTION_SHUTDOWN = "com.frmewtwo.bloom.action.SHUTDOWN"
        const val EXTRA_MODE = "extra_mode"

        fun setMode(context: Context, mode: RpcMode) {
            if (mode == RpcMode.NONE) {
                RpcCoordinator.forceIdleUi("Paused", paused = true)
            }
            val intent = Intent(context, BloomService::class.java)
                .setAction(ACTION_SET_MODE)
                .putExtra(EXTRA_MODE, mode.name)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            setMode(context, RpcMode.NONE)
        }
    }
}
