package com.frmewtwo.bloom.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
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
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.db.RecentActivityEntity
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.PresenceMode
import com.frmewtwo.bloom.data.prefs.TimestampMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.ConnectionMode
import com.frmewtwo.bloom.discord.ConnectionStateMapper
import com.frmewtwo.bloom.discord.DiscordBridge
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BloomService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val teardownMutex = Mutex()
    private var engineJob: Job? = null
    private var pollJob: Job? = null
    private var statusJob: Job? = null

    private lateinit var app: BloomApp
    private lateinit var notificationManager: NotificationManager
    private lateinit var dispatcher: PresenceDispatcher

    private val debounceMachine = AppDebounceMachine()
    private val mediaArbitrator = MediaArbitrator()

    private var screenInteractive = true
    private var latestSettings = BloomSettings()
    private var isStopping = false
    private var lastNotificationTitle = ""
    private var lastNotificationText = ""
    private var lastAuthSeqSeen = -1
    private var pausedMediaSinceMs = -1L
    private var appSessionStartEpochSec = 0L
    private var appSessionPkg = ""
    private var customSessionStartEpochSec = 0L
    private var initializedMode: ConnectionMode? = null
    private var initializedAppId: Long = 0L

    private var mediaSessionManager: MediaSessionManager? = null
    private val sessionControllers = LinkedHashMap<String, MediaController>()
    private val sessionCallbacks = LinkedHashMap<String, MediaController.Callback>()
    private val activeMediaLock = Any()
    private var activeMediaSnapshot: List<ActiveMediaEvent> = emptyList()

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
                    if (latestSettings.pauseOnScreenOff) {
                        debounceMachine.clear()
                        serviceScope.launch {
                            if (latestSettings.presenceMode == PresenceMode.APPS) {
                                dispatcher.resetAndClear()
                                if (DiscordBridge.isLibraryLoaded) DiscordBridge.nativeClearOnly()
                            }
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
        rebuildMediaControllers(list.orEmpty())
    }

    override fun onCreate() {
        super.onCreate()
        app = application as BloomApp
        notificationManager = getSystemService(NotificationManager::class.java)
        dispatcher = PresenceDispatcher(serviceScope)
        ensureNotificationChannel()
        val pm = getSystemService(PowerManager::class.java)
        screenInteractive = pm?.isInteractive ?: true
        refreshDynamicFilters()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                EngineBus.updateSnapshot {
                    it.copy(connectionState = BloomPresence.Idle, isBroadcasting = false)
                }
                serviceScope.launch { stopSharing("notification_stop") }
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                EngineBus.updateSnapshot {
                    it.copy(connectionState = BloomPresence.Paused, isBroadcasting = false)
                }
                serviceScope.launch { stopSharing("pause_toggle") }
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                serviceScope.launch {
                    requeryMediaSessions()
                    evaluateAndDispatch()
                }
            }
        }

        startForegroundInPlace("Bloom", "Starting presence engine...")
        if (engineJob?.isActive != true && !isStopping) {
            startEngine()
        }
        return START_STICKY
    }

    private fun initDiscordClientIfNeeded(settings: BloomSettings) {
        if (!DiscordBridge.isLibraryLoaded) return
        val needsInit = initializedMode != settings.connectionMode || initializedAppId != settings.discordAppId
        if (!needsInit) return

        initializedMode = settings.connectionMode
        initializedAppId = settings.discordAppId

        when (settings.connectionMode) {
            ConnectionMode.DIRECT_RPC -> {
                // Direct RPC: NEVER call Connect() or wait on OAuth Status::Ready
                DiscordBridge.nativeInitDirectRpc(settings.discordAppId)
                EngineBus.updateSnapshot {
                    it.copy(
                        connectionState = BloomPresence.Connected,
                        isBroadcasting = true,
                    )
                }
            }
            ConnectionMode.OAUTH2 -> {
                if (settings.oauthAccessToken.isNotBlank()) {
                    DiscordBridge.nativeInitOAuthWithToken(settings.discordAppId, settings.oauthAccessToken)
                } else if (settings.oauthRefreshToken.isNotBlank()) {
                    DiscordBridge.nativeRefreshToken(settings.discordAppId, settings.oauthRefreshToken)
                } else {
                    EngineBus.updateSnapshot {
                        it.copy(
                            connectionState = BloomPresence.Idle,
                            isBroadcasting = true,
                            title = "Sign in required",
                            subtitle = "Open Settings → Discord Connection",
                        )
                    }
                }
            }
        }
    }

    private fun startEngine() {
        engineJob = serviceScope.launch {
            latestSettings = app.preferences.settings.first()
            debounceMachine.launcherGraceHoldMs = latestSettings.launcherGraceHoldMs
            app.preferences.setBroadcasting(true)
            refreshDynamicFilters()

            val initialState = if (latestSettings.connectionMode == ConnectionMode.DIRECT_RPC) {
                BloomPresence.Connected
            } else {
                BloomPresence.Connecting
            }
            EngineBus.updateSnapshot {
                it.copy(
                    connectionState = initialState,
                    isBroadcasting = true,
                    title = if (initialState == BloomPresence.Connected) "Live on Direct RPC" else "Connecting to Discord",
                    subtitle = if (initialState == BloomPresence.Connected) "Detecting active app or media" else "Establishing OAuth2 session",
                )
            }

            initDiscordClientIfNeeded(latestSettings)
            dispatcher.startCallbackPump()
            registerMediaSessions()

            // Observe settings live
            launch {
                app.preferences.settings.collect { settings ->
                    val modeOrAppChanged = settings.connectionMode != latestSettings.connectionMode ||
                        settings.discordAppId != latestSettings.discordAppId
                    latestSettings = settings
                    debounceMachine.launcherGraceHoldMs = settings.launcherGraceHoldMs
                    if (modeOrAppChanged) {
                        initDiscordClientIfNeeded(settings)
                    }
                    evaluateAndDispatch()
                }
            }

            // Observe Accessibility candidate emissions (optional boost)
            launch {
                EngineBus.foregroundCandidate.collect { pkg ->
                    if (!screenInteractive && latestSettings.pauseOnScreenOff) return@collect
                    debounceMachine.onCandidate(
                        packageName = pkg,
                        nowMs = SystemClock.elapsedRealtime(),
                        ignoredPackages = dynamicIgnored,
                        launcherPackages = dynamicLaunchers,
                    )
                }
            }

            // Observe NLS media fallback emissions
            launch {
                EngineBus.notificationMedia.collect {
                    evaluateAndDispatch()
                }
            }

            // Re-query MediaSessionManager whenever NLS sees notification posted/removed (fixes YouTube)
            launch {
                EngineBus.mediaRefreshSeq.collect {
                    requeryMediaSessions()
                }
            }

            // UsageStats primary default detector (60s lookback) + periodic 2s MediaSession safety poll
            pollJob = launch {
                var lastUsageQueryMs = 0L
                var lastMediaRequeryMs = 0L
                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    if (debounceMachine.tick(now)) {
                        evaluateAndDispatch()
                    }
                    val pollInterval = latestSettings.usagePollIntervalMs
                    val a11yOn = EngineBus.a11yConnected.value
                    val usageOk = AppDetector.hasUsageAccess(this@BloomService)
                    if (screenInteractive && !a11yOn && usageOk && now - lastUsageQueryMs >= pollInterval) {
                        lastUsageQueryMs = now
                        AppDetector.queryLatestForegroundPackage(
                            context = this@BloomService,
                            ignoredPackages = dynamicIgnored,
                            lookbackMs = AppDetector.DEFAULT_LOOKBACK_MS,
                        )?.let { pkg ->
                            debounceMachine.onCandidate(
                                packageName = pkg,
                                nowMs = now,
                                ignoredPackages = dynamicIgnored,
                                launcherPackages = dynamicLaunchers,
                            )
                        }
                    }
                    if (now - lastMediaRequeryMs >= 2_000L) {
                        lastMediaRequeryMs = now
                        requeryMediaSessions()
                    }
                    delay(if (screenInteractive) 100L else 1_000L)
                }
            }

            // Status / diagnostics / OAuth token persistence pump
            statusJob = launch {
                while (isActive) {
                    syncDiagnosticsAndAuth()
                    delay(500L)
                }
            }

            evaluateAndDispatch()
        }
    }

    private suspend fun syncDiagnosticsAndAuth() {
        val loaded = DiscordBridge.isLibraryLoaded
        val nativeStatus = if (loaded) DiscordBridge.nativeGetStatus() else 0
        val directActive = loaded && DiscordBridge.nativeIsDirectRpcActive()
        val lastResultType = if (loaded) DiscordBridge.nativeGetLastResultType() else -1
        val lastResultText = if (loaded) DiscordBridge.nativeGetLastResultText() else "native_not_loaded"
        val lastErr = if (loaded) DiscordBridge.nativeGetLastError() else "native_not_loaded"
        val lastTear = if (loaded) DiscordBridge.nativeGetLastTeardown() else "none"
        val authState = if (loaded) DiscordBridge.nativeGetAuthState() else "unavailable"

        if (loaded) {
            val authSeq = DiscordBridge.nativeGetAuthSeq()
            if (authSeq != lastAuthSeqSeen) {
                lastAuthSeqSeen = authSeq
                val at = DiscordBridge.nativeGetAccessToken()
                val rt = DiscordBridge.nativeGetRefreshToken()
                val exp = DiscordBridge.nativeGetTokenExpiresIn()
                if (authState == "signed_in" && at.isNotBlank()) {
                    app.preferences.setOAuthTokens(at, rt, exp)
                } else if (authState == "signed_out") {
                    app.preferences.clearOAuthTokens()
                }
            }
        }

        val mapped = ConnectionStateMapper.resolve(
            isBroadcasting = !isStopping,
            connectionMode = latestSettings.connectionMode,
            directRpcActive = directActive,
            nativeStatus = nativeStatus,
            lastResultErrorType = lastResultType,
        )
        val bloomState = when (mapped) {
            "connected" -> BloomPresence.Connected
            "connecting" -> BloomPresence.Connecting
            else -> BloomPresence.Idle
        }

        val usageOk = AppDetector.hasUsageAccess(this)
        val detectorSource = when (AppDetector.selectActiveMode(EngineBus.a11yConnected.value, usageOk)) {
            DetectorMode.ACCESSIBILITY -> "Accessibility (Boost)"
            DetectorMode.USAGE_STATS -> "UsageStats (${latestSettings.usagePollIntervalMs}ms)"
            DetectorMode.NONE -> "None (grant Usage Access)"
        } + if (EngineBus.nlsConnected.value) " | Media+NLS" else " | MediaSession"

        val activeMediaCount = synchronized(activeMediaLock) { activeMediaSnapshot.size } +
            EngineBus.notificationMedia.value.size

        EngineBus.updateSnapshot { snap ->
            snap.copy(
                connectionState = bloomState,
                isBroadcasting = !isStopping,
                diagnostics = snap.diagnostics.copy(
                    sdkMode = latestSettings.connectionMode.label,
                    connectionStatus = "$mapped (sdk=$nativeStatus)",
                    authState = authState,
                    lastClientResult = lastResultText,
                    activeDetectorSource = detectorSource,
                    activeMediaSessionCount = activeMediaCount,
                    lastApiStatus = app.apiClient.lastStatus,
                    lastTeardownEvent = lastTear,
                    lastNativeError = lastErr,
                ),
            )
        }
    }

    private fun registerMediaSessions() {
        runCatching {
            val mgr = getSystemService(MediaSessionManager::class.java) ?: return
            mediaSessionManager = mgr
            val nls = ComponentName(this, BloomNotificationListener::class.java)
            mgr.addOnActiveSessionsChangedListener(activeSessionsListener, nls)
            rebuildMediaControllers(mgr.getActiveSessions(nls))
        }
    }

    private fun requeryMediaSessions() {
        runCatching {
            val mgr = mediaSessionManager ?: getSystemService(MediaSessionManager::class.java)?.also {
                mediaSessionManager = it
            } ?: return
            val nls = ComponentName(this, BloomNotificationListener::class.java)
            rebuildMediaControllers(mgr.getActiveSessions(nls))
        }
    }

    private fun unregisterMediaSessions() {
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
        synchronized(activeMediaLock) {
            sessionControllers.forEach { (key, ctrl) ->
                sessionCallbacks[key]?.let { runCatching { ctrl.unregisterCallback(it) } }
            }
            sessionControllers.clear()
            sessionCallbacks.clear()
            activeMediaSnapshot = emptyList()
        }
    }

    private fun rebuildMediaControllers(controllers: List<MediaController>) {
        synchronized(activeMediaLock) {
            sessionControllers.forEach { (key, ctrl) ->
                sessionCallbacks[key]?.let { runCatching { ctrl.unregisterCallback(it) } }
            }
            sessionControllers.clear()
            sessionCallbacks.clear()

            controllers.forEach { controller ->
                val key = "${controller.packageName}:${controller.sessionToken.hashCode()}"
                val callback = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        refreshMediaSnapshot(controllers)
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        refreshMediaSnapshot(controllers)
                    }

                    override fun onSessionDestroyed() {
                        refreshMediaSnapshot(controllers.filterNot { it.sessionToken == controller.sessionToken })
                    }
                }
                controller.registerCallback(callback)
                sessionControllers[key] = controller
                sessionCallbacks[key] = callback
            }
        }
        refreshMediaSnapshot(controllers)
    }

    private fun refreshMediaSnapshot(controllers: List<MediaController>) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val events = controllers.mapIndexedNotNull { index, ctrl ->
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

            val directUri = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            val bitmap: Bitmap? = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)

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
                artworkUri = directUri?.takeIf { !it.startsWith("https://") }?.let { runCatching { Uri.parse(it) }.getOrNull() },
            )
        }
        synchronized(activeMediaLock) {
            activeMediaSnapshot = events
        }
        serviceScope.launch { evaluateAndDispatch() }
    }

    private suspend fun evaluateAndDispatch() {
        if (isStopping) return
        val settings = latestSettings
        val mode = settings.presenceMode
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()

        val mediaEvents = synchronized(activeMediaLock) { activeMediaSnapshot } +
            EngineBus.notificationMedia.value.values
        val rawWinner = mediaArbitrator.selectWinner(mediaEvents.map { it.candidate }, nowElapsed)
        val isMediaActive = rawWinner?.playbackState == MediaPlaybackStates.STATE_PLAYING ||
            rawWinner?.playbackState == MediaPlaybackStates.STATE_BUFFERING
        val winnerMediaEvent = if (rawWinner != null) {
            if (isMediaActive) {
                pausedMediaSinceMs = -1L
                mediaEvents.firstOrNull { it.candidate.key == rawWinner.key }
            } else if (settings.showPausedMedia && rawWinner.playbackState == MediaPlaybackStates.STATE_PAUSED) {
                if (pausedMediaSinceMs < 0L) pausedMediaSinceMs = nowElapsed
                val pausedSec = (nowElapsed - pausedMediaSinceMs) / 1000L
                if (pausedSec <= settings.pausedMediaTimeoutSec) {
                    mediaEvents.firstOrNull { it.candidate.key == rawWinner.key }
                } else {
                    null
                }
            } else {
                null
            }
        } else {
            pausedMediaSinceMs = -1L
            null
        }

        val activeAppPkg = debounceMachine.committedPackage

        val chosenPayload = when (mode) {
            PresenceMode.CUSTOM -> buildCustomPayload(settings)
            PresenceMode.MEDIA -> winnerMediaEvent?.let { buildMediaPayload(settings, it, nowWall, nowElapsed) }
            PresenceMode.APPS -> activeAppPkg?.let { buildAppPayload(settings, it) }
            PresenceMode.AUTO -> {
                if (settings.mediaOverridesApps && winnerMediaEvent != null) {
                    buildMediaPayload(settings, winnerMediaEvent, nowWall, nowElapsed)
                } else {
                    activeAppPkg?.let { buildAppPayload(settings, it) }
                        ?: winnerMediaEvent?.let { buildMediaPayload(settings, it, nowWall, nowElapsed) }
                }
            }
        }

        if (chosenPayload == null) {
            EngineBus.updateSnapshot {
                it.copy(
                    title = "Idle",
                    subtitle = "No active app or media detected",
                    largeImageUrl = "",
                    smallImageUrl = "",
                    startEpochSec = 0L,
                    endEpochSec = 0L,
                )
            }
            updateNotificationInPlace("Bloom — Ready", "Waiting for app or media activity")
            return
        }

        runCatching {
            app.database.recentActivityDao().upsert(
                RecentActivityEntity(
                    key = "${chosenPayload.sourcePackage}:${chosenPayload.details}",
                    title = chosenPayload.details.ifBlank { chosenPayload.name },
                    subtitle = chosenPayload.state,
                    verb = chosenPayload.verb.label,
                    packageName = chosenPayload.sourcePackage,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }

        EngineBus.updateSnapshot {
            it.copy(
                title = chosenPayload.details.ifBlank { chosenPayload.name },
                subtitle = chosenPayload.state.ifBlank { chosenPayload.name },
                verb = chosenPayload.verb,
                largeImageUrl = chosenPayload.largeImageUrl,
                smallImageUrl = chosenPayload.smallImageUrl,
                startEpochSec = chosenPayload.startEpochSec,
                endEpochSec = chosenPayload.endEpochSec,
                sourcePackage = chosenPayload.sourcePackage,
                diagnostics = it.diagnostics.copy(
                    lastLargeImage = chosenPayload.largeImageUrl,
                    lastSmallImage = chosenPayload.smallImageUrl,
                ),
            )
        }
        updateNotificationInPlace(
            "${chosenPayload.verb.label} ${chosenPayload.name}",
            chosenPayload.details.ifBlank { chosenPayload.state },
        )
        dispatcher.enqueue(chosenPayload)
    }

    private fun buildCustomPayload(settings: BloomSettings): PresencePayload {
        val c = settings.customRpc
        val nowSec = System.currentTimeMillis() / 1000L
        if (customSessionStartEpochSec == 0L) customSessionStartEpochSec = nowSec

        val (startSec, endSec) = when (c.timestampMode) {
            TimestampMode.ELAPSED -> customSessionStartEpochSec to 0L
            TimestampMode.CUSTOM -> c.customStartEpochSec to c.customEndEpochSec
            TimestampMode.OFF -> 0L to 0L
        }

        return PresencePayload(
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
    }

    private suspend fun buildAppPayload(settings: BloomSettings, pkg: String): PresencePayload? {
        val override = app.database.appOverrideDao().get(pkg)
        if (override?.hidden == true) return null

        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val verb = override?.verbOverride?.takeIf { !it.equals("Auto", ignoreCase = true) }
            ?.let { ActivityVerb.fromLabel(it) }
            ?: Categorizer.categorizePackage(packageManager, pkg)

        val statusDisplay = override?.statusDisplayOverride?.let { StatusDisplayMode.fromSdkValue(it) }
            ?: settings.defaultStatusDisplayMode

        if (appSessionPkg != pkg) {
            appSessionPkg = pkg
            appSessionStartEpochSec = System.currentTimeMillis() / 1000L
        }
        val startSec = if (settings.showElapsedTimestamps) appSessionStartEpochSec else 0L

        val name = override?.customName?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel) }
            ?: appLabel
        val title = override?.customTitle?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel) }
            ?: appLabel
        val details = override?.customDetails?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, app = appLabel) }
            ?: "On Android"

        val customLarge = PresenceValidator.sanitizeImageUrl(override?.largeImageOverride)
        val customSmall = PresenceValidator.sanitizeImageUrl(override?.smallImageOverride)

        val iconUrl = customLarge.ifEmpty {
            val l1Icon = app.artworkPipeline.peekL1AppIcon(pkg)
            l1Icon ?: app.artworkPipeline.resolveAppIcon(
                packageName = pkg,
                apiBaseUrl = settings.bloomApiUrl,
                apiKey = settings.bloomApiKey,
                onLateReady = { lateUrl ->
                    serviceScope.launch {
                        val updated = PresencePayload(
                            name = name,
                            verb = verb,
                            statusDisplayMode = statusDisplay,
                            details = title,
                            state = details,
                            largeImageUrl = lateUrl,
                            largeText = appLabel,
                            smallImageUrl = customSmall,
                            smallText = if (customSmall.isNotEmpty()) appLabel else "",
                            startEpochSec = startSec,
                            sourcePackage = pkg,
                            sourceLabel = appLabel,
                        )
                        EngineBus.updateSnapshot { snap ->
                            if (snap.sourcePackage == pkg) {
                                snap.copy(
                                    largeImageUrl = lateUrl,
                                    diagnostics = snap.diagnostics.copy(lastLargeImage = lateUrl),
                                )
                            } else snap
                        }
                        dispatcher.enqueue(updated)
                    }
                },
            ).orEmpty()
        }

        return PresencePayload(
            name = name,
            verb = verb,
            statusDisplayMode = statusDisplay,
            details = title,
            state = details,
            largeImageUrl = iconUrl,
            largeText = appLabel,
            smallImageUrl = customSmall,
            smallText = if (customSmall.isNotEmpty()) appLabel else "",
            startEpochSec = startSec,
            sourcePackage = pkg,
            sourceLabel = appLabel,
        )
    }

    private suspend fun buildMediaPayload(
        settings: BloomSettings,
        event: ActiveMediaEvent,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): PresencePayload? {
        val c = event.candidate
        val override = app.database.appOverrideDao().get(c.packageName)
        if (override?.hidden == true) return null

        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(c.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(c.packageName.substringAfterLast('.'))

        val verb = override?.verbOverride?.takeIf { !it.equals("Auto", ignoreCase = true) }
            ?.let { ActivityVerb.fromLabel(it) }
            ?: Categorizer.categorizeMedia(c.packageName, hasVideoDurationHint = c.durationMs > 8 * 60 * 1000L)

        val statusDisplay = override?.statusDisplayOverride?.let { StatusDisplayMode.fromSdkValue(it) }
            ?: settings.defaultStatusDisplayMode

        val rawTs = mediaArbitrator.computeTimestamps(c, nowWallMs, nowElapsedMs)
        val startSec = if (settings.showElapsedTimestamps) rawTs?.startEpochSec ?: 0L else 0L
        val endSec = if (settings.showMediaProgressBar && settings.showElapsedTimestamps) {
            rawTs?.endEpochSec ?: 0L
        } else {
            0L
        }

        val name = override?.customName?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, appLabel, c.title, c.artist, c.album) }
            ?: appLabel
        val details = override?.customTitle?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, appLabel, c.title, c.artist, c.album) }
            ?: c.title
        val state = override?.customDetails?.takeIf { it.isNotBlank() }
            ?.let { TemplateExpander.expand(it, appLabel, c.title, c.artist, c.album) }
            ?: c.artist.ifBlank { c.album.ifBlank { appLabel } }

        val customLarge = PresenceValidator.sanitizeImageUrl(override?.largeImageOverride)
        val customSmall = PresenceValidator.sanitizeImageUrl(override?.smallImageOverride)
        val appIconSmall = customSmall.ifEmpty {
            if (settings.showAppBadgeOnMedia) {
                app.artworkPipeline.peekL1AppIcon(c.packageName)
                    ?: app.artworkPipeline.getCachedAppIcon(c.packageName).orEmpty()
            } else {
                ""
            }
        }

        val largeUrl = customLarge.ifEmpty {
            app.artworkPipeline.resolveMediaArtwork(
                directUrl = c.artworkUri,
                bitmap = event.artworkBitmap,
                uri = event.artworkUri,
                apiBaseUrl = settings.bloomApiUrl,
                apiKey = settings.bloomApiKey,
                allowBitmapUpload = settings.uploadLocalBitmaps,
                onLateReady = { lateUrl ->
                    serviceScope.launch {
                        val followUp = PresencePayload(
                            name = name,
                            verb = verb,
                            statusDisplayMode = statusDisplay,
                            details = details,
                            state = state,
                            largeImageUrl = lateUrl,
                            largeText = c.album.ifBlank { c.title },
                            smallImageUrl = if (lateUrl != appIconSmall) appIconSmall else "",
                            smallText = appLabel,
                            startEpochSec = startSec,
                            endEpochSec = endSec,
                            sourcePackage = c.packageName,
                            sourceLabel = appLabel,
                        )
                        EngineBus.updateSnapshot { snap ->
                            if (snap.sourcePackage == c.packageName) {
                                snap.copy(
                                    largeImageUrl = lateUrl,
                                    diagnostics = snap.diagnostics.copy(lastLargeImage = lateUrl),
                                )
                            } else snap
                        }
                        dispatcher.enqueue(followUp)
                    }
                },
            ) ?: appIconSmall
        }

        return PresencePayload(
            name = name,
            verb = verb,
            statusDisplayMode = statusDisplay,
            details = details,
            state = state,
            largeImageUrl = largeUrl,
            largeText = c.album.ifBlank { c.title },
            smallImageUrl = if (largeUrl != appIconSmall) appIconSmall else "",
            smallText = appLabel,
            startEpochSec = startSec,
            endEpochSec = endSec,
            sourcePackage = c.packageName,
            sourceLabel = appLabel,
        )
    }

    private fun refreshDynamicFilters() {
        val ignored = HashSet(staticIgnoredPackages)
        runCatching {
            val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            defaultIme?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let { ignored.add(it) }
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let { ignored.add(it) }
            }
        }
        val launchers = HashSet(extraLaunchers)
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved.forEach { info ->
                info.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let { launchers.add(it) }
            }
        }
        dynamicIgnored = ignored
        dynamicLaunchers = launchers
    }

    private suspend fun stopSharing(reason: String) {
        teardownMutex.withLock {
            if (isStopping) return
            isStopping = true

            pollJob?.cancel()
            pollJob = null
            statusJob?.cancel()
            statusJob = null
            engineJob?.cancel()
            engineJob = null

            unregisterMediaSessions()
            dispatcher.stopCallbackPump()
            dispatcher.resetAndClear()
            debounceMachine.clear()
            initializedMode = null

            app.preferences.setBroadcasting(false)

            if (DiscordBridge.isLibraryLoaded) {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    DiscordBridge.nativeClearAndDisconnect(reason)
                }
            }

            EngineBus.updateSnapshot { snap ->
                snap.copy(
                    connectionState = if (reason == "pause_toggle") BloomPresence.Paused else BloomPresence.Idle,
                    isBroadcasting = false,
                    diagnostics = snap.diagnostics.copy(
                        lastTeardownEvent = reason,
                        activeDetectorSource = "stopped",
                        connectionStatus = "disconnected",
                    ),
                )
            }

            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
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
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BloomService::class.java).setAction(ACTION_STOP),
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
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotificationInPlace(title: String, text: String) {
        if (isStopping) return
        if (title == lastNotificationTitle && text == lastNotificationText) return
        lastNotificationTitle = title
        lastNotificationText = text
        notificationManager.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        serviceScope.launch { stopSharing("task_removed") }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        if (!isStopping) {
            isStopping = true
            unregisterMediaSessions()
            dispatcher.stopCallbackPump()
            if (DiscordBridge.isLibraryLoaded) {
                DiscordBridge.nativeClearAndDisconnect("service_destroy")
            }
            EngineBus.updateSnapshot {
                it.copy(
                    connectionState = BloomPresence.Idle,
                    isBroadcasting = false,
                    diagnostics = it.diagnostics.copy(lastTeardownEvent = "service_destroy"),
                )
            }
        }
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
        const val ACTION_REFRESH = "com.frmewtwo.bloom.action.REFRESH"

        fun start(context: Context) {
            val intent = Intent(context, BloomService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            EngineBus.updateSnapshot {
                it.copy(connectionState = BloomPresence.Paused, isBroadcasting = false)
            }
            runCatching {
                context.startService(Intent(context, BloomService::class.java).setAction(ACTION_PAUSE))
            }
        }

        fun stop(context: Context) {
            EngineBus.updateSnapshot {
                it.copy(connectionState = BloomPresence.Idle, isBroadcasting = false)
            }
            runCatching {
                context.startService(Intent(context, BloomService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
