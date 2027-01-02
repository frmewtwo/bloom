package com.frmewtwo.bloom.discord

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Fallback RPC transport backed by Discord Social SDK (1.11.25943, arm64-v8a release only)
 * using OAuth2 PKCE authentication and hardware-backed Android Keystore token storage.
 */
class SocialSdkFallbackTransport(
    context: Context,
    val tokenStore: EncryptedTokenStore = EncryptedTokenStore(context),
) : PresenceTransport {

    private val eventLog = RpcEventRingBuffer(30)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var onStateChanged: (() -> Unit)? = null

    @Volatile
    private var currentAppId: Long = 0L

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    override var hasPublishedActivity: Boolean = false
        private set

    @Volatile
    override var lastAckJson: String = "none"
        private set

    @Volatile
    override var lastAction: String = "idle"
        private set

    @Volatile
    override var lastError: String = ""
        private set

    override val isOpen: Boolean
        get() = DiscordBridge.isLibraryLoaded && initialized && when (DiscordBridge.nativeGetStatus()) {
            2, 3 -> true // Connected or Ready
            else -> false
        }

    override val isConnecting: Boolean
        get() = DiscordBridge.isLibraryLoaded && when (DiscordBridge.nativeGetStatus()) {
            1, 4, 6 -> true // Connecting, Reconnecting, HttpWait
            else -> false
        }

    override val connectedPackage: String
        get() = if (isOpen) "Social SDK (OAuth2)" else ""

    override fun setStateListener(listener: (() -> Unit)?) {
        onStateChanged = listener
    }

    override fun recentEvents(): List<String> = eventLog.snapshot()

    private fun logEvent(msg: String) {
        eventLog.add("[${timeFmt.format(Date())}] sdk: $msg")
    }

    private val _isSignedInFlow = MutableStateFlow(tokenStore.hasToken())
    val isSignedInFlow: StateFlow<Boolean> = _isSignedInFlow.asStateFlow()

    private val _authStateLabelFlow = MutableStateFlow(computeAuthStateLabel())
    val authStateLabelFlow: StateFlow<String> = _authStateLabelFlow.asStateFlow()

    private fun refreshAuthFlows() {
        _isSignedInFlow.value = tokenStore.hasToken()
        _authStateLabelFlow.value = computeAuthStateLabel()
    }

    private fun notifyState() {
        refreshAuthFlows()
        onStateChanged?.invoke()
    }

    val isSignedIn: Boolean
        get() = tokenStore.hasToken()

    val authStateLabel: String
        get() = computeAuthStateLabel()

    private fun computeAuthStateLabel(): String = when {
        isOpen -> "Connected (Discord OAuth2)"
        !DiscordBridge.isLibraryLoaded -> "SDK unavailable"
        else -> {
            val raw = runCatching { DiscordBridge.nativeGetAuthState() }.getOrDefault("signed_out")
            when (raw) {
                "signed_in" -> "Signed in (connecting…)"
                "connecting" -> "Connecting…"
                "authorizing" -> "Waiting for browser…"
                "error" -> "Auth error"
                else -> if (tokenStore.hasToken()) "Saved session" else "Not connected"
            }
        }
    }

    private val callbackHandler = Handler(Looper.getMainLooper())
    private var callbackPumpRunning = false
    private val callbackPump = object : Runnable {
        override fun run() {
            if (!callbackPumpRunning) return
            if (!initialized && !isConnecting && !isOpen) {
                callbackPumpRunning = false
                return
            }
            DiscordBridge.nativeRunCallbacks()
            refreshAuthFlows()
            callbackHandler.postDelayed(this, 50L)
        }
    }

    private fun startCallbackPump() {
        if (!DiscordBridge.isLibraryLoaded) return
        callbackHandler.post {
            if (!callbackPumpRunning) {
                callbackPumpRunning = true
                callbackHandler.post(callbackPump)
            }
        }
    }

    private fun stopCallbackPump() {
        callbackHandler.post {
            callbackPumpRunning = false
            callbackHandler.removeCallbacks(callbackPump)
        }
    }

    init {
        refreshAuthFlows()
        if (tokenStore.hasToken()) startCallbackPump()
    }

    /**
     * Launches Discord OAuth2 PKCE (S256) in the system browser / Custom Tab after persisting
     * `code_verifier` and `state` in DataStore so HyperOS process kills never wipe the flow.
     */
    suspend fun startOAuthWithPkce(
        appId: Long,
        preferences: com.frmewtwo.bloom.data.prefs.BloomPreferences,
        launchUrl: (String) -> Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val session = DiscordOAuthPkce.generateSession()
        val redirectUri = DiscordOAuthPkce.redirectUriForAppId(appId)
        preferences.savePkceSession(session.codeVerifier, session.state)
        val url = DiscordOAuthPkce.buildAuthorizeUrl(
            appId = appId,
            redirectUri = redirectUri,
            session = session,
        )
        currentAppId = appId
        lastAction = "OAUTH_START"
        logEvent("starting PKCE S256 OAuth2 flow (redirect=$redirectUri)")
        val launched = withContext(Dispatchers.Main) { launchUrl(url) }
        if (!launched) {
            preferences.clearPkceSession()
            lastError = "No browser found for Discord OAuth2"
            logEvent(lastError)
        } else {
            lastError = ""
        }
        notifyState()
        launched
    }

    /**
     * Completes an OAuth2 redirect (`discord-<APP_ID>:/authorize/callback?code=...&state=...`)
     * by validating persisted `state` and exchanging `code` with `application/x-www-form-urlencoded`.
     */
    suspend fun handleOAuthCallback(
        appId: Long,
        code: String,
        returnedState: String,
        preferences: com.frmewtwo.bloom.data.prefs.BloomPreferences,
        httpClient: okhttp3.OkHttpClient,
    ): Result<OAuthTokenBundle> = withContext(Dispatchers.IO) {
        val saved = preferences.readPkceSession()
            ?: return@withContext Result.failure<OAuthTokenBundle>(IllegalStateException("Missing PKCE session"))
        val (verifier, expectedState) = saved
        if (returnedState != expectedState) {
            preferences.clearPkceSession()
            lastError = "OAuth2 state mismatch"
            logEvent(lastError)
            notifyState()
            return@withContext Result.failure<OAuthTokenBundle>(SecurityException("OAuth2 state mismatch"))
        }
        val result = DiscordOAuthPkce.exchangeCodeForToken(
            httpClient = httpClient,
            appId = appId,
            code = code,
            codeVerifier = verifier,
        )
        preferences.clearPkceSession()
        result.onSuccess { bundle ->
            tokenStore.save(bundle)
            currentAppId = appId
            lastError = ""
            lastAction = "OAUTH_CONNECTED"
            logEvent("exchanged PKCE token (form-urlencoded) and stored in Keystore")
            if (DiscordBridge.isLibraryLoaded) {
                runCatching { DiscordBridge.nativeInitOAuthWithToken(appId, bundle.accessToken) }
                    .onSuccess { ok ->
                        initialized = ok
                        if (ok) startCallbackPump()
                    }
            }
        }.onFailure { t ->
            lastError = t.message ?: "Token exchange failed"
            logEvent("token exchange failed: $lastError")
        }
        notifyState()
        result
    }

    suspend fun startOAuth(appId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!DiscordBridge.isLibraryLoaded) {
            lastError = "Discord Social SDK library not loaded"
            logEvent(lastError)
            notifyState()
            return@withContext false
        }
        currentAppId = appId
        lastAction = "OAUTH_START"
        logEvent("starting OAuth2 PKCE flow")
        val ok = runCatching { DiscordBridge.nativeStartOAuth(appId) }.getOrDefault(false)
        if (!ok) {
            lastError = DiscordBridge.nativeGetLastError().ifBlank { "OAuth start failed" }
            logEvent(lastError)
        } else {
            lastError = ""
            initialized = true
            startCallbackPump()
        }
        notifyState()
        ok
    }

    suspend fun signOut(appId: Long): Boolean = withContext(Dispatchers.IO) {
        stopCallbackPump()
        val token = tokenStore.load()?.accessToken.orEmpty()
        tokenStore.clear()
        hasPublishedActivity = false
        initialized = false
        lastAction = "OAUTH_SIGN_OUT"
        logEvent("cleared encrypted OAuth session")
        val ok = if (DiscordBridge.isLibraryLoaded && token.isNotEmpty()) {
            runCatching { DiscordBridge.nativeSignOut(appId, token) }.getOrDefault(true)
        } else {
            true
        }
        lastError = ""
        notifyState()
        ok
    }

    suspend fun syncToken() = withContext(Dispatchers.IO) {
        if (!DiscordBridge.isLibraryLoaded || !initialized) return@withContext
        val authState = runCatching { DiscordBridge.nativeGetAuthState() }.getOrDefault("signed_out")
        if (authState == "signed_in") {
            val access = runCatching { DiscordBridge.nativeGetAccessToken() }.getOrDefault("")
            val refresh = runCatching { DiscordBridge.nativeGetRefreshToken() }.getOrDefault("")
            val expiresIn = runCatching { DiscordBridge.nativeGetTokenExpiresIn() }.getOrDefault(0L)
            if (access.isNotBlank() && access != tokenStore.load()?.accessToken) {
                val expiresAt = if (expiresIn > 0L) (System.currentTimeMillis() / 1000L) + expiresIn else 0L
                tokenStore.save(OAuthTokenBundle(access, refresh, expiresAt))
                logEvent("stored OAuth2 session in Keystore")
            }
        }
        val err = runCatching { DiscordBridge.nativeGetLastError() }.getOrDefault("")
        if (err.isNotBlank()) lastError = err
        notifyState()
    }

    private fun ensureInitialized(appId: Long): Boolean {
        if (!DiscordBridge.isLibraryLoaded) {
            lastError = "Discord Social SDK native library unavailable"
            return false
        }
        if (initialized && currentAppId == appId && (isOpen || isConnecting)) {
            startCallbackPump()
            return true
        }
        val bundle = tokenStore.load() ?: run {
            lastError = "Connect Discord OAuth2 in Settings → Connection"
            return false
        }
        val ok = runCatching {
            if (bundle.expiresAtEpochSec > 0L &&
                System.currentTimeMillis() / 1000L >= bundle.expiresAtEpochSec - 60L &&
                bundle.refreshToken.isNotBlank()
            ) {
                DiscordBridge.nativeRefreshToken(appId, bundle.refreshToken)
            } else {
                DiscordBridge.nativeInitOAuthWithToken(appId, bundle.accessToken)
            }
        }.getOrDefault(false)
        if (ok) {
            initialized = true
            currentAppId = appId
            lastError = ""
            startCallbackPump()
            logEvent("initialized OAuth2 session")
        } else {
            lastError = runCatching { DiscordBridge.nativeGetLastError() }.getOrDefault("SDK init failed")
            logEvent(lastError)
        }
        return ok
    }

    override suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcFrameReply? =
        withContext(Dispatchers.IO) {
            if (!ensureInitialized(appId)) {
                notifyState()
                return@withContext null
            }
            // Allow the main-thread pump up to five seconds to complete the connection.
            if (!isOpen) {
                var waitedReady = 0
                while (waitedReady < 50 && !isOpen) {
                    val authState = runCatching { DiscordBridge.nativeGetAuthState() }.getOrDefault("")
                    if (authState == "error") {
                        lastError = runCatching { DiscordBridge.nativeGetLastError() }.getOrDefault("Auth error")
                        logEvent("aborted wait for Ready: $lastError")
                        notifyState()
                        return@withContext null
                    }
                    delay(100L)
                    waitedReady++
                }
                refreshAuthFlows()
                if (!isOpen) {
                    val err = runCatching { DiscordBridge.nativeGetLastError() }.getOrDefault("")
                    lastError = err.ifBlank { "Timed out waiting for Discord OAuth2 Ready" }
                    logEvent(lastError)
                    notifyState()
                    return@withContext null
                }
            }
            val gen = DiscordBridge.nativeBeginGeneration()
            val prevSeq = DiscordBridge.nativeGetLastUpdateSeq()
            val code = DiscordBridge.nativeUpdatePresence(
                expectedGeneration = gen,
                name = payload.name,
                typeInt = payload.verb.sdkType,
                statusDisplayTypeInt = payload.statusDisplayMode.sdkValue,
                details = payload.details,
                state = payload.state,
                largeImage = payload.largeImageUrl,
                largeText = payload.largeText,
                smallImage = payload.smallImageUrl,
                smallText = payload.smallText,
                startEpochSec = payload.startEpochSec,
                endEpochSec = payload.endEpochSec,
                btn1Label = payload.button1?.label.orEmpty(),
                btn1Url = payload.button1?.url.orEmpty(),
                btn2Label = payload.button2?.label.orEmpty(),
                btn2Url = payload.button2?.url.orEmpty(),
            )
            lastAction = "SDK_UPDATE (${payload.verb.label} ${payload.name})"
            // Wait briefly for callback delivery
            var waited = 0
            while (waited < 15 && DiscordBridge.nativeGetLastUpdateSeq() == prevSeq) {
                delay(100L)
                waited++
            }
            val resultText = DiscordBridge.nativeGetLastResultText()
            val resultCode = DiscordBridge.nativeGetLastResultCode()
            val ok = code == 1 || (code == 0 && resultCode == 0 && DiscordBridge.nativeGetLastError().isBlank())
            if (ok) {
                hasPublishedActivity = true
                lastError = ""
            } else {
                lastError = DiscordBridge.nativeGetLastError().ifBlank { resultText }
            }
            lastAckJson = resultText.take(300)
            logEvent("update code=$code result=$resultText")
            notifyState()
            RpcFrameReply(
                nonce = "sdk-$gen",
                cmd = "SDK_UPDATE_PRESENCE",
                evt = if (ok) null else "ERROR",
                ok = ok,
                errorCode = if (ok) null else resultCode,
                errorMessage = if (ok) null else lastError,
                rawJson = resultText,
            )
        }

    override suspend fun clearActivity(
        reason: String,
        disconnectAfterClear: Boolean,
        appIdForReconnect: Long,
    ): RpcFrameReply? = withContext(Dispatchers.IO) {
        if (!DiscordBridge.isLibraryLoaded || !initialized) {
            return@withContext null
        }
        lastAction = "SDK_CLEAR ($reason)"
        logEvent("clear reason=$reason disconnect=$disconnectAfterClear")
        val ok = runCatching {
            if (disconnectAfterClear) {
                stopCallbackPump()
                DiscordBridge.nativeShutdown(reason).also { initialized = false }
            } else {
                DiscordBridge.nativePauseAndClear(reason)
            }
        }.getOrDefault(false)
        if (ok) hasPublishedActivity = false
        notifyState()
        RpcFrameReply(
            nonce = "sdk-clear",
            cmd = "SDK_CLEAR_PRESENCE",
            evt = if (ok) null else "ERROR",
            ok = ok,
            rawJson = if (ok) "OK" else "SDK clear failed",
        )
    }

    override suspend fun close(reason: String) = withContext(Dispatchers.IO) {
        stopCallbackPump()
        if (!DiscordBridge.isLibraryLoaded || !initialized) return@withContext
        runCatching { DiscordBridge.nativeShutdown(reason) }
        initialized = false
        hasPublishedActivity = false
        logEvent("closed reason=$reason")
        notifyState()
    }
}
