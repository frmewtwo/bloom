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
import com.frmewtwo.bloom.discord.StatusDisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "bloom_prefs")

enum class RpcMode(val label: String) {
    NONE("Off"),
    MEDIA("Media"),
    APPS("Apps"),
    CUSTOM("Custom"),
}

enum class BloomThemeId(
    val label: String,
    val description: String,
    val seedArgb: Long,
    val secondarySwatchArgb: Long,
    val tertiarySwatchArgb: Long,
) {
    ORCHID("Orchid", "Soft lavender, rose & sage", 0xFFD8C1F2L, 0xFFE3B8C9L, 0xFFB5D7C9L),
    SAKURA("Sakura", "Dusty pink, lilac & peach", 0xFFE8B7CBL, 0xFFD2C1E8L, 0xFFF2CBB5L),
    BOTANICAL("Botanical", "Soft green, olive & mist", 0xFF9ED1B5L, 0xFFC5CDA0L, 0xFFA4CBE3L),
    DUSK("Dusk", "Periwinkle, lavender & peach", 0xFFB2BFEFL, 0xFFD1B8E8L, 0xFFEFC6B2L),
    HONEY("Honey", "Warm yellow, beige & mint", 0xFFEAD493L, 0xFFDFCEB8L, 0xFFAED7C6L),
    MATERIAL_YOU("Material You", "Follows your wallpaper", 0xFFD8C1F2L, 0xFFE3B8C9L, 0xFFB5D7C9L),
    CUSTOM("Custom", "Your chosen seed colour", 0xFFD8C1F2L, 0xFFE3B8C9L, 0xFFB5D7C9L),
}

enum class AppearanceMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class ThemeMode(val label: String) {
    DYNAMIC("Dynamic"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light"),
}

enum class TimestampMode(val label: String) {
    ELAPSED("Elapsed"),
    REMAINING("Remaining"),
    CUSTOM("Fixed"),
    OFF("None"),
}

enum class TransportMode(val label: String, val subtitle: String) {
    AUTO("Auto", "Try Direct AIDL, then Discord OAuth2"),
    AIDL_ONLY("Direct AIDL", "Official local Discord IPC (no login)"),
    FALLBACK_ONLY("Discord OAuth2", "Account-verified Social SDK RPC"),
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

enum class SpoofTarget(val label: String, val appId: Long, val packageNames: Set<String>) {
    NONE("Bloom", BuildConfig.DISCORD_APP_ID, emptySet()),
    NETFLIX("Netflix", 926541425682829352L, setOf("com.netflix.mediaclient", "com.netflix.ninja")),
    CRUNCHYROLL("Crunchyroll", 981509069309354054L, setOf("com.crunchyroll.crunchyroid")),
}

data class BloomSettings(
    val broadcasting: Boolean = false,
    // Default ON for Media RPC (YouTube/local cover art uploaded to bloom-api, expires after 24h)
    val uploadYouTubeCoverArt: Boolean = true,
    // Soft Botanical Expressive theme controls
    val themeId: BloomThemeId = BloomThemeId.ORCHID,
    val appearanceMode: AppearanceMode = AppearanceMode.DARK,
    val amoledBlack: Boolean = false,
    val customSeedArgb: Long = 0xFFD8C1F2L,
    val contrastLevel: Float = 0f,
    val artworkDynamicPalette: Boolean = true,
    // Legacy compatibility mirror
    val themeMode: ThemeMode = ThemeMode.DARK,
    val rpcMode: RpcMode = RpcMode.NONE,
    val transportMode: TransportMode = TransportMode.AUTO,
    val discordAppId: Long = BuildConfig.DISCORD_APP_ID,
    val bloomApiUrl: String = BuildConfig.DEFAULT_BLOOM_API_URL,
    val bloomApiKey: String = "",
    // Detection tuning
    val usagePollIntervalMs: Long = 1_000L,
    val launcherGraceHoldMs: Long = 2_000L,
    // Global presence formatting and privacy
    val defaultStatusDisplayMode: StatusDisplayMode = StatusDisplayMode.DETAILS,
    val mediaTimestampMode: TimestampMode? = null,
    val showElapsedTimestamps: Boolean = true,
    val showMediaProgressBar: Boolean = true,
    val showAppBadgeOnMedia: Boolean = true,
    val showPausedMedia: Boolean = false,
    val pausedMediaTimeoutSec: Int = 60,
    val pauseOnScreenOff: Boolean = true,
    val privacyMode: Boolean = false,
    val instantClear: Boolean = false,
    val sourcePriorityOrder: String = "MEDIA,APPS,CUSTOM",
    val hasCompletedOnboarding: Boolean = false,
    val customRpc: CustomRpcConfig = CustomRpcConfig(),
    val spoofTarget: SpoofTarget = SpoofTarget.NONE,
    val spoofShowArtwork: Boolean = true,
    val spoofShowBrowsing: Boolean = true,
    val spoofShowPaused: Boolean = true,
    val spoofShowTimestamps: Boolean = true,
    val spoofPrivacyMode: Boolean = false,
)

class BloomPreferences(private val context: Context) {
    private object Keys {
        val BROADCASTING = booleanPreferencesKey("broadcasting")
        val UPLOAD_YOUTUBE_ART = booleanPreferencesKey("upload_youtube_cover_art")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_ID = stringPreferencesKey("theme_id")
        val APPEARANCE_MODE = stringPreferencesKey("appearance_mode")
        val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val CUSTOM_SEED_ARGB = longPreferencesKey("custom_seed_argb")
        val CONTRAST_LEVEL = androidx.datastore.preferences.core.floatPreferencesKey("contrast_level")
        val ARTWORK_DYNAMIC_PALETTE = booleanPreferencesKey("artwork_dynamic_palette")
        val RPC_MODE = stringPreferencesKey("presence_mode")
        val TRANSPORT_MODE = stringPreferencesKey("transport_mode")
        val SPOOF_TARGET = stringPreferencesKey("spoof_target")
        val SPOOF_SHOW_ARTWORK = booleanPreferencesKey("spoof_show_artwork")
        val SPOOF_SHOW_BROWSING = booleanPreferencesKey("spoof_show_browsing")
        val SPOOF_SHOW_PAUSED = booleanPreferencesKey("spoof_show_paused")
        val SPOOF_SHOW_TIMESTAMPS = booleanPreferencesKey("spoof_show_timestamps")
        val SPOOF_PRIVACY_MODE = booleanPreferencesKey("spoof_privacy_mode")
        val DISCORD_APP_ID = longPreferencesKey("discord_app_id")
        val BLOOM_API_URL = stringPreferencesKey("bloom_api_url")
        val BLOOM_API_KEY = stringPreferencesKey("bloom_api_key")

        val USAGE_POLL_MS = longPreferencesKey("usage_poll_ms")
        val LAUNCHER_GRACE_MS = longPreferencesKey("launcher_grace_ms")

        val DEFAULT_STATUS_DISPLAY = intPreferencesKey("default_status_display")
        val MEDIA_TIMESTAMP_MODE = stringPreferencesKey("media_timestamp_mode")
        val SHOW_ELAPSED = booleanPreferencesKey("show_elapsed")
        val SHOW_PROGRESS_BAR = booleanPreferencesKey("show_progress_bar")
        val SHOW_APP_BADGE_MEDIA = booleanPreferencesKey("show_app_badge_media")
        val SHOW_PAUSED_MEDIA = booleanPreferencesKey("show_paused_media")
        val PAUSED_MEDIA_TIMEOUT_SEC = intPreferencesKey("paused_media_timeout_sec")
        val PAUSE_ON_SCREEN_OFF = booleanPreferencesKey("pause_on_screen_off")
        val PRIVACY_MODE = booleanPreferencesKey("privacy_mode")
        val INSTANT_CLEAR = booleanPreferencesKey("instant_clear")
        val SOURCE_PRIORITY_ORDER = stringPreferencesKey("source_priority_order")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val PKCE_CODE_VERIFIER = stringPreferencesKey("pkce_code_verifier")
        val PKCE_STATE = stringPreferencesKey("pkce_state")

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
        val legacyMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK
        val resolvedThemeId = prefs[Keys.THEME_ID]?.let { runCatching { BloomThemeId.valueOf(it) }.getOrNull() }
            ?: if (legacyMode == ThemeMode.DYNAMIC) BloomThemeId.MATERIAL_YOU else BloomThemeId.ORCHID
        val resolvedAppearance = prefs[Keys.APPEARANCE_MODE]?.let { runCatching { AppearanceMode.valueOf(it) }.getOrNull() }
            ?: when (legacyMode) {
                ThemeMode.LIGHT -> AppearanceMode.LIGHT
                ThemeMode.DYNAMIC -> AppearanceMode.SYSTEM
                ThemeMode.DARK, ThemeMode.AMOLED -> AppearanceMode.DARK
            }
        val resolvedAmoled = prefs[Keys.AMOLED_BLACK] ?: (legacyMode == ThemeMode.AMOLED)

        BloomSettings(
            broadcasting = prefs[Keys.BROADCASTING] ?: false,
            uploadYouTubeCoverArt = prefs[Keys.UPLOAD_YOUTUBE_ART] ?: true,
            themeId = resolvedThemeId,
            appearanceMode = resolvedAppearance,
            amoledBlack = resolvedAmoled,
            customSeedArgb = prefs[Keys.CUSTOM_SEED_ARGB] ?: 0xFFD8C1F2L,
            contrastLevel = (prefs[Keys.CONTRAST_LEVEL] ?: 0f).coerceIn(-0.5f, 1.0f),
            artworkDynamicPalette = prefs[Keys.ARTWORK_DYNAMIC_PALETTE] ?: true,
            themeMode = legacyMode,
            rpcMode = prefs[Keys.RPC_MODE]?.let { runCatching { RpcMode.valueOf(it) }.getOrNull() }
                ?: RpcMode.NONE,
            transportMode = prefs[Keys.TRANSPORT_MODE]?.let { runCatching { TransportMode.valueOf(it) }.getOrNull() }
                ?: TransportMode.AUTO,
            discordAppId = prefs[Keys.DISCORD_APP_ID]?.takeIf { it > 0L } ?: BuildConfig.DISCORD_APP_ID,
            bloomApiUrl = prefs[Keys.BLOOM_API_URL]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.DEFAULT_BLOOM_API_URL,
            bloomApiKey = prefs[Keys.BLOOM_API_KEY] ?: "",
            usagePollIntervalMs = (prefs[Keys.USAGE_POLL_MS] ?: 1_000L).coerceIn(500L, 3_000L),
            launcherGraceHoldMs = (prefs[Keys.LAUNCHER_GRACE_MS] ?: 2_000L).coerceIn(1_000L, 5_000L),
            defaultStatusDisplayMode = StatusDisplayMode.fromSdkValue(
                prefs[Keys.DEFAULT_STATUS_DISPLAY] ?: StatusDisplayMode.DETAILS.sdkValue,
            ),
            mediaTimestampMode = TimestampMode.entries.firstOrNull { it.name == prefs[Keys.MEDIA_TIMESTAMP_MODE] },
            showElapsedTimestamps = prefs[Keys.SHOW_ELAPSED] ?: true,
            showMediaProgressBar = prefs[Keys.SHOW_PROGRESS_BAR] ?: true,
            showAppBadgeOnMedia = prefs[Keys.SHOW_APP_BADGE_MEDIA] ?: true,
            showPausedMedia = prefs[Keys.SHOW_PAUSED_MEDIA] ?: false,
            pausedMediaTimeoutSec = (prefs[Keys.PAUSED_MEDIA_TIMEOUT_SEC] ?: 60).coerceIn(30, 300),
            pauseOnScreenOff = prefs[Keys.PAUSE_ON_SCREEN_OFF] ?: true,
            privacyMode = prefs[Keys.PRIVACY_MODE] ?: false,
            instantClear = prefs[Keys.INSTANT_CLEAR] ?: false,
            sourcePriorityOrder = prefs[Keys.SOURCE_PRIORITY_ORDER]?.takeIf { it.isNotBlank() }
                ?: "MEDIA,APPS,CUSTOM",
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            spoofTarget = SpoofTarget.entries.firstOrNull { it.name == prefs[Keys.SPOOF_TARGET] }
                ?: SpoofTarget.NONE,
            spoofShowArtwork = prefs[Keys.SPOOF_SHOW_ARTWORK] ?: true,
            spoofShowBrowsing = prefs[Keys.SPOOF_SHOW_BROWSING] ?: true,
            spoofShowPaused = prefs[Keys.SPOOF_SHOW_PAUSED] ?: true,
            spoofShowTimestamps = prefs[Keys.SPOOF_SHOW_TIMESTAMPS] ?: true,
            spoofPrivacyMode = prefs[Keys.SPOOF_PRIVACY_MODE] ?: false,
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

    suspend fun setUploadYouTubeCoverArt(enabled: Boolean) {
        context.dataStore.edit { it[Keys.UPLOAD_YOUTUBE_ART] = enabled }
    }

    suspend fun setThemeId(id: BloomThemeId) {
        context.dataStore.edit { it[Keys.THEME_ID] = id.name }
    }

    suspend fun setAppearanceMode(mode: AppearanceMode) {
        context.dataStore.edit { it[Keys.APPEARANCE_MODE] = mode.name }
    }

    suspend fun setAmoledBlack(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AMOLED_BLACK] = enabled }
    }

    suspend fun setCustomSeedArgb(argb: Long) {
        context.dataStore.edit {
            it[Keys.CUSTOM_SEED_ARGB] = argb
            it[Keys.THEME_ID] = BloomThemeId.CUSTOM.name
        }
    }

    suspend fun setContrastLevel(level: Float) {
        context.dataStore.edit { it[Keys.CONTRAST_LEVEL] = level.coerceIn(-0.5f, 1.0f) }
    }

    suspend fun setArtworkDynamicPalette(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ARTWORK_DYNAMIC_PALETTE] = enabled }
    }

    suspend fun setTransportMode(mode: TransportMode) {
        context.dataStore.edit { it[Keys.TRANSPORT_MODE] = mode.name }
    }

    suspend fun setPrivacyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRIVACY_MODE] = enabled }
    }

    suspend fun setInstantClear(enabled: Boolean) {
        context.dataStore.edit { it[Keys.INSTANT_CLEAR] = enabled }
    }

    suspend fun setSourcePriorityOrder(order: String) {
        context.dataStore.edit { it[Keys.SOURCE_PRIORITY_ORDER] = order }
    }

    suspend fun setRpcMode(mode: RpcMode) {
        context.dataStore.edit { it[Keys.RPC_MODE] = mode.name }
    }

    suspend fun setSpoofTarget(target: SpoofTarget) {
        context.dataStore.edit { it[Keys.SPOOF_TARGET] = target.name }
    }

    suspend fun setSpoofShowArtwork(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOOF_SHOW_ARTWORK] = enabled }
    }

    suspend fun setSpoofShowBrowsing(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOOF_SHOW_BROWSING] = enabled }
    }

    suspend fun setSpoofShowPaused(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOOF_SHOW_PAUSED] = enabled }
    }

    suspend fun setSpoofShowTimestamps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOOF_SHOW_TIMESTAMPS] = enabled }
    }

    suspend fun setSpoofPrivacyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOOF_PRIVACY_MODE] = enabled }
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

    suspend fun setUsagePollIntervalMs(ms: Long) {
        context.dataStore.edit { it[Keys.USAGE_POLL_MS] = ms.coerceIn(500L, 3_000L) }
    }

    suspend fun setLauncherGraceHoldMs(ms: Long) {
        context.dataStore.edit { it[Keys.LAUNCHER_GRACE_MS] = ms.coerceIn(1_000L, 5_000L) }
    }

    suspend fun setDefaultStatusDisplayMode(mode: StatusDisplayMode) {
        context.dataStore.edit { it[Keys.DEFAULT_STATUS_DISPLAY] = mode.sdkValue }
    }

    suspend fun setMediaTimestampMode(mode: TimestampMode) {
        context.dataStore.edit {
            it[Keys.MEDIA_TIMESTAMP_MODE] = mode.name
            it[Keys.SHOW_ELAPSED] = mode != TimestampMode.OFF
        }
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

    suspend fun setPauseOnScreenOff(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PAUSE_ON_SCREEN_OFF] = enabled }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        context.dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun savePkceSession(codeVerifier: String, state: String) {
        context.dataStore.edit {
            it[Keys.PKCE_CODE_VERIFIER] = codeVerifier
            it[Keys.PKCE_STATE] = state
        }
    }

    suspend fun readPkceSession(): Pair<String, String>? {
        val prefs = context.dataStore.data.first()
        val verifier = prefs[Keys.PKCE_CODE_VERIFIER]?.takeIf { it.isNotBlank() } ?: return null
        val state = prefs[Keys.PKCE_STATE]?.takeIf { it.isNotBlank() } ?: return null
        return verifier to state
    }

    suspend fun clearPkceSession() {
        context.dataStore.edit {
            it.remove(Keys.PKCE_CODE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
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
