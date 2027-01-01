package com.frmewtwo.bloom.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.frmewtwo.bloom.BuildConfig
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.ConnectionMode
import com.frmewtwo.bloom.discord.StatusDisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "bloom_prefs")

enum class PresenceMode(val label: String) {
    AUTO("Auto"),
    MEDIA("Media"),
    APPS("Apps"),
    CUSTOM("Custom"),
}

enum class ThemeMode(val label: String) {
    DYNAMIC("Dynamic"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light"),
}

enum class TimestampMode(val label: String) {
    ELAPSED("Elapsed"),
    CUSTOM("Custom"),
    OFF("Off"),
}

data class CustomRpcConfig(
    val verb: ActivityVerb = ActivityVerb.PLAYING,
    val statusDisplayMode: StatusDisplayMode = StatusDisplayMode.DETAILS,
    val name: String = "Bloom",
    val details: String = "Vibing on Android",
    val state: String = "Custom Rich Presence",
    val largeImageUrl: String = "",
    val largeText: String = "",
    val smallImageUrl: String = "",
    val smallText: String = "",
    val timestampMode: TimestampMode = TimestampMode.ELAPSED,
    val customStartEpochSec: Long = 0L,
    val customEndEpochSec: Long = 0L,
    val button1Label: String = "",
    val button1Url: String = "",
    val button2Label: String = "",
    val button2Url: String = "",
)

data class BloomSettings(
    val broadcasting: Boolean = false,
    val uploadLocalBitmaps: Boolean = false,
    val dynamicColor: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DYNAMIC,
    val presenceMode: PresenceMode = PresenceMode.AUTO,
    val connectionMode: ConnectionMode = ConnectionMode.DIRECT_RPC,
    val discordAppId: Long = BuildConfig.DISCORD_APP_ID,
    val bloomApiUrl: String = BuildConfig.DEFAULT_BLOOM_API_URL,
    val bloomApiKey: String = "",
    val oauthAccessToken: String = "",
    val oauthRefreshToken: String = "",
    val oauthExpiresAtEpochSec: Long = 0L,
    // Detection tuning
    val usagePollIntervalMs: Long = 1_000L,
    val launcherGraceHoldMs: Long = 2_000L,
    // Global PreMiD / Kizzy formatting toggles
    val defaultStatusDisplayMode: StatusDisplayMode = StatusDisplayMode.DETAILS,
    val showElapsedTimestamps: Boolean = true,
    val showMediaProgressBar: Boolean = true,
    val showAppBadgeOnMedia: Boolean = true,
    val showPausedMedia: Boolean = false,
    val pausedMediaTimeoutSec: Int = 60,
    val mediaOverridesApps: Boolean = true,
    val pauseOnScreenOff: Boolean = true,
    // Rich Custom RPC config
    val customRpc: CustomRpcConfig = CustomRpcConfig(),
)

class BloomPreferences(private val context: Context) {
    private object Keys {
        val BROADCASTING = booleanPreferencesKey("broadcasting")
        val UPLOAD_LOCAL_BITMAPS = booleanPreferencesKey("upload_local_bitmaps")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PRESENCE_MODE = stringPreferencesKey("presence_mode")
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val DISCORD_APP_ID = longPreferencesKey("discord_app_id")
        val BLOOM_API_URL = stringPreferencesKey("bloom_api_url")
        val BLOOM_API_KEY = stringPreferencesKey("bloom_api_key")
        val OAUTH_ACCESS_TOKEN = stringPreferencesKey("oauth_access_token")
        val OAUTH_REFRESH_TOKEN = stringPreferencesKey("oauth_refresh_token")
        val OAUTH_EXPIRES_AT = longPreferencesKey("oauth_expires_at")

        val USAGE_POLL_MS = longPreferencesKey("usage_poll_ms")
        val LAUNCHER_GRACE_MS = longPreferencesKey("launcher_grace_ms")

        val DEFAULT_STATUS_DISPLAY = intPreferencesKey("default_status_display")
        val SHOW_ELAPSED = booleanPreferencesKey("show_elapsed")
        val SHOW_PROGRESS_BAR = booleanPreferencesKey("show_progress_bar")
        val SHOW_APP_BADGE_MEDIA = booleanPreferencesKey("show_app_badge_media")
        val SHOW_PAUSED_MEDIA = booleanPreferencesKey("show_paused_media")
        val PAUSED_MEDIA_TIMEOUT_SEC = intPreferencesKey("paused_media_timeout_sec")
        val MEDIA_OVERRIDES_APPS = booleanPreferencesKey("media_overrides_apps")
        val PAUSE_ON_SCREEN_OFF = booleanPreferencesKey("pause_on_screen_off")

        val CUSTOM_VERB = stringPreferencesKey("custom_verb")
        val CUSTOM_STATUS_DISPLAY = intPreferencesKey("custom_status_display")
        val CUSTOM_NAME = stringPreferencesKey("custom_name")
        val CUSTOM_DETAILS = stringPreferencesKey("custom_title")
        val CUSTOM_STATE = stringPreferencesKey("custom_details")
        val CUSTOM_LARGE_IMG = stringPreferencesKey("custom_large_img")
        val CUSTOM_LARGE_TXT = stringPreferencesKey("custom_large_txt")
        val CUSTOM_SMALL_IMG = stringPreferencesKey("custom_small_img")
        val CUSTOM_SMALL_TXT = stringPreferencesKey("custom_small_txt")
        val CUSTOM_TS_MODE = stringPreferencesKey("custom_ts_mode")
        val CUSTOM_TS_START = longPreferencesKey("custom_ts_start")
        val CUSTOM_TS_END = longPreferencesKey("custom_ts_end")
        val CUSTOM_BTN1_LABEL = stringPreferencesKey("custom_btn1_label")
        val CUSTOM_BTN1_URL = stringPreferencesKey("custom_btn1_url")
        val CUSTOM_BTN2_LABEL = stringPreferencesKey("custom_btn2_label")
        val CUSTOM_BTN2_URL = stringPreferencesKey("custom_btn2_url")
    }

    val settings: Flow<BloomSettings> = context.dataStore.data.map { prefs ->
        BloomSettings(
            broadcasting = prefs[Keys.BROADCASTING] ?: false,
            uploadLocalBitmaps = prefs[Keys.UPLOAD_LOCAL_BITMAPS] ?: false,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DYNAMIC,
            presenceMode = prefs[Keys.PRESENCE_MODE]?.let { runCatching { PresenceMode.valueOf(it) }.getOrNull() }
                ?: PresenceMode.AUTO,
            connectionMode = prefs[Keys.CONNECTION_MODE]?.let { runCatching { ConnectionMode.valueOf(it) }.getOrNull() }
                ?: ConnectionMode.DIRECT_RPC,
            discordAppId = prefs[Keys.DISCORD_APP_ID]?.takeIf { it > 0L } ?: BuildConfig.DISCORD_APP_ID,
            bloomApiUrl = prefs[Keys.BLOOM_API_URL]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.DEFAULT_BLOOM_API_URL,
            bloomApiKey = prefs[Keys.BLOOM_API_KEY] ?: "",
            oauthAccessToken = prefs[Keys.OAUTH_ACCESS_TOKEN] ?: "",
            oauthRefreshToken = prefs[Keys.OAUTH_REFRESH_TOKEN] ?: "",
            oauthExpiresAtEpochSec = prefs[Keys.OAUTH_EXPIRES_AT] ?: 0L,
            usagePollIntervalMs = (prefs[Keys.USAGE_POLL_MS] ?: 1_000L).coerceIn(500L, 3_000L),
            launcherGraceHoldMs = (prefs[Keys.LAUNCHER_GRACE_MS] ?: 2_000L).coerceIn(1_000L, 5_000L),
            defaultStatusDisplayMode = StatusDisplayMode.fromSdkValue(
                prefs[Keys.DEFAULT_STATUS_DISPLAY] ?: StatusDisplayMode.DETAILS.sdkValue,
            ),
            showElapsedTimestamps = prefs[Keys.SHOW_ELAPSED] ?: true,
            showMediaProgressBar = prefs[Keys.SHOW_PROGRESS_BAR] ?: true,
            showAppBadgeOnMedia = prefs[Keys.SHOW_APP_BADGE_MEDIA] ?: true,
            showPausedMedia = prefs[Keys.SHOW_PAUSED_MEDIA] ?: false,
            pausedMediaTimeoutSec = (prefs[Keys.PAUSED_MEDIA_TIMEOUT_SEC] ?: 60).coerceIn(30, 300),
            mediaOverridesApps = prefs[Keys.MEDIA_OVERRIDES_APPS] ?: true,
            pauseOnScreenOff = prefs[Keys.PAUSE_ON_SCREEN_OFF] ?: true,
            customRpc = CustomRpcConfig(
                verb = ActivityVerb.fromLabel(prefs[Keys.CUSTOM_VERB] ?: "Playing"),
                statusDisplayMode = StatusDisplayMode.fromSdkValue(
                    prefs[Keys.CUSTOM_STATUS_DISPLAY] ?: StatusDisplayMode.DETAILS.sdkValue,
                ),
                name = prefs[Keys.CUSTOM_NAME] ?: "Bloom",
                details = prefs[Keys.CUSTOM_DETAILS] ?: "Vibing on Android",
                state = prefs[Keys.CUSTOM_STATE] ?: "Custom Rich Presence",
                largeImageUrl = prefs[Keys.CUSTOM_LARGE_IMG] ?: "",
                largeText = prefs[Keys.CUSTOM_LARGE_TXT] ?: "",
                smallImageUrl = prefs[Keys.CUSTOM_SMALL_IMG] ?: "",
                smallText = prefs[Keys.CUSTOM_SMALL_TXT] ?: "",
                timestampMode = prefs[Keys.CUSTOM_TS_MODE]?.let {
                    runCatching { TimestampMode.valueOf(it) }.getOrNull()
                } ?: TimestampMode.ELAPSED,
                customStartEpochSec = prefs[Keys.CUSTOM_TS_START] ?: 0L,
                customEndEpochSec = prefs[Keys.CUSTOM_TS_END] ?: 0L,
                button1Label = prefs[Keys.CUSTOM_BTN1_LABEL] ?: "",
                button1Url = prefs[Keys.CUSTOM_BTN1_URL] ?: "",
                button2Label = prefs[Keys.CUSTOM_BTN2_LABEL] ?: "",
                button2Url = prefs[Keys.CUSTOM_BTN2_URL] ?: "",
            ),
        )
    }

    suspend fun setBroadcasting(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BROADCASTING] = enabled }
    }

    suspend fun setUploadLocalBitmaps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.UPLOAD_LOCAL_BITMAPS] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPresenceMode(mode: PresenceMode) {
        context.dataStore.edit { it[Keys.PRESENCE_MODE] = mode.name }
    }

    suspend fun setConnectionMode(mode: ConnectionMode) {
        context.dataStore.edit { it[Keys.CONNECTION_MODE] = mode.name }
    }

    suspend fun setDiscordAppId(appId: Long) {
        val clean = if (appId > 0L) appId else BuildConfig.DISCORD_APP_ID
        context.dataStore.edit { it[Keys.DISCORD_APP_ID] = clean }
    }

    suspend fun setBloomApiConfig(url: String, key: String) {
        context.dataStore.edit {
            it[Keys.BLOOM_API_URL] = url.trim().trimEnd('/').ifBlank { BuildConfig.DEFAULT_BLOOM_API_URL }
            it[Keys.BLOOM_API_KEY] = key.trim()
        }
    }

    suspend fun setOAuthTokens(accessToken: String, refreshToken: String, expiresInSec: Long) {
        val expiresAt = if (expiresInSec > 0L) (System.currentTimeMillis() / 1000L) + expiresInSec else 0L
        context.dataStore.edit {
            it[Keys.OAUTH_ACCESS_TOKEN] = accessToken.trim()
            it[Keys.OAUTH_REFRESH_TOKEN] = refreshToken.trim()
            it[Keys.OAUTH_EXPIRES_AT] = expiresAt
        }
    }

    suspend fun clearOAuthTokens() {
        context.dataStore.edit {
            it[Keys.OAUTH_ACCESS_TOKEN] = ""
            it[Keys.OAUTH_REFRESH_TOKEN] = ""
            it[Keys.OAUTH_EXPIRES_AT] = 0L
        }
    }

    suspend fun setUsagePollIntervalMs(ms: Long) {
        context.dataStore.edit { it[Keys.USAGE_POLL_MS] = ms.coerceIn(500L, 3_000L) }
    }

    suspend fun setLauncherGraceHoldMs(ms: Long) {
        context.dataStore.edit { it[Keys.LAUNCHER_GRACE_MS] = ms.coerceIn(1_000L, 5_000L) }
    }

    suspend fun setDefaultStatusDisplayMode(mode: StatusDisplayMode) {
        context.dataStore.edit { it[Keys.DEFAULT_STATUS_DISPLAY] = mode.sdkValue }
    }

    suspend fun setShowElapsedTimestamps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_ELAPSED] = enabled }
    }

    suspend fun setShowMediaProgressBar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_PROGRESS_BAR] = enabled }
    }

    suspend fun setShowAppBadgeOnMedia(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_APP_BADGE_MEDIA] = enabled }
    }

    suspend fun setShowPausedMedia(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_PAUSED_MEDIA] = enabled }
    }

    suspend fun setPausedMediaTimeoutSec(sec: Int) {
        context.dataStore.edit { it[Keys.PAUSED_MEDIA_TIMEOUT_SEC] = sec.coerceIn(30, 300) }
    }

    suspend fun setMediaOverridesApps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MEDIA_OVERRIDES_APPS] = enabled }
    }

    suspend fun setPauseOnScreenOff(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PAUSE_ON_SCREEN_OFF] = enabled }
    }

    suspend fun setCustomRpc(config: CustomRpcConfig) {
        context.dataStore.edit {
            it[Keys.CUSTOM_VERB] = config.verb.label
            it[Keys.CUSTOM_STATUS_DISPLAY] = config.statusDisplayMode.sdkValue
            it[Keys.CUSTOM_NAME] = config.name
            it[Keys.CUSTOM_DETAILS] = config.details
            it[Keys.CUSTOM_STATE] = config.state
            it[Keys.CUSTOM_LARGE_IMG] = config.largeImageUrl
            it[Keys.CUSTOM_LARGE_TXT] = config.largeText
            it[Keys.CUSTOM_SMALL_IMG] = config.smallImageUrl
            it[Keys.CUSTOM_SMALL_TXT] = config.smallText
            it[Keys.CUSTOM_TS_MODE] = config.timestampMode.name
            it[Keys.CUSTOM_TS_START] = config.customStartEpochSec
            it[Keys.CUSTOM_TS_END] = config.customEndEpochSec
            it[Keys.CUSTOM_BTN1_LABEL] = config.button1Label
            it[Keys.CUSTOM_BTN1_URL] = config.button1Url
            it[Keys.CUSTOM_BTN2_LABEL] = config.button2Label
            it[Keys.CUSTOM_BTN2_URL] = config.button2Url
        }
    }
}
