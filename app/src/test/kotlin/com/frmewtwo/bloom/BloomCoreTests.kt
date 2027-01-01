package com.frmewtwo.bloom

import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.db.CustomPresetEntity
import com.frmewtwo.bloom.discord.ConnectionMode
import com.frmewtwo.bloom.discord.ConnectionStateMapper
import com.frmewtwo.bloom.discord.PresenceButton
import com.frmewtwo.bloom.discord.PresenceRateLimiter
import com.frmewtwo.bloom.discord.PresenceValidator
import com.frmewtwo.bloom.discord.TemplateExpander
import com.frmewtwo.bloom.engine.AppDebounceMachine
import com.frmewtwo.bloom.engine.AppDetector
import com.frmewtwo.bloom.engine.DetectorMode
import com.frmewtwo.bloom.engine.MediaArbitrator
import com.frmewtwo.bloom.engine.MediaPlaybackStates
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.engine.MediaSessionCandidate
import com.frmewtwo.bloom.engine.RpcCoordinator
import com.frmewtwo.bloom.engine.UsageEventRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BloomCoreTests {

    @Test
    fun debounce_appSwitchIs100ms_launcherGraceIs2000ms_noiseIgnored() {
        val m = AppDebounceMachine(appSwitchDebounceMs = 100L, launcherGraceHoldMs = 2_000L)
        val ignored = setOf("com.android.systemui", "com.google.android.inputmethod.latin")
        val launchers = setOf("com.mi.android.globallauncher")

        m.onCandidate("com.spotify.music", nowMs = 1_000L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(1_099L))
        assertTrue(m.tick(1_100L))
        assertEquals("com.spotify.music", m.committedPackage)

        // SystemUI overlay must not cancel or replace committed app
        m.onCandidate("com.android.systemui", nowMs = 1_200L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(5_000L))
        assertEquals("com.spotify.music", m.committedPackage)

        // Launcher triggers 2000ms grace hold
        m.onCandidate("com.mi.android.globallauncher", nowMs = 6_000L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(7_999L))
        assertEquals("com.spotify.music", m.committedPackage)
        assertTrue(m.tick(8_000L))
        assertNull(m.committedPackage)
    }

    @Test
    fun directRpc_doesNotBlockOnOAuthReadyStatus() {
        // Even with nativeStatus=0 (no OAuth Ready callback), Direct RPC reports connected when active
        assertEquals(
            "connected",
            ConnectionStateMapper.resolve(
                isBroadcasting = true,
                connectionMode = ConnectionMode.DIRECT_RPC,
                directRpcActive = true,
                nativeStatus = 0,
                lastResultErrorType = 0,
            ),
        )
        // OAuth2 mode waits for Connected (2) or Ready (3)
        assertEquals(
            "connecting",
            ConnectionStateMapper.resolve(
                isBroadcasting = true,
                connectionMode = ConnectionMode.OAUTH2,
                directRpcActive = false,
                nativeStatus = 1,
                lastResultErrorType = 0,
            ),
        )
        assertEquals(
            "connected",
            ConnectionStateMapper.resolve(
                isBroadcasting = true,
                connectionMode = ConnectionMode.OAUTH2,
                directRpcActive = false,
                nativeStatus = 3,
                lastResultErrorType = 0,
            ),
        )
    }

    @Test
    fun usageStats_isDefaultPrimaryDetector_accessibilityOptionalBoost() {
        assertEquals(DetectorMode.USAGE_STATS, AppDetector.selectActiveMode(a11yConnected = false, usageAccessGranted = true))
        assertEquals(DetectorMode.ACCESSIBILITY, AppDetector.selectActiveMode(a11yConnected = true, usageAccessGranted = true))
        assertEquals(DetectorMode.ACCESSIBILITY, AppDetector.selectActiveMode(a11yConnected = true, usageAccessGranted = false))
        assertEquals(DetectorMode.NONE, AppDetector.selectActiveMode(a11yConnected = false, usageAccessGranted = false))
    }

    @Test
    fun usageStats_picksLatestNonIgnoredResumedPackage() {
        val ignored = setOf("com.frmewtwo.bloom", "com.android.systemui", "com.mi.android.globallauncher")
        val events = listOf(
            UsageEventRecord("com.instagram.android", AppDetector.EVENT_ACTIVITY_RESUMED, 10_000L),
            UsageEventRecord("com.reddit.frontpage", AppDetector.EVENT_ACTIVITY_RESUMED, 45_000L),
            UsageEventRecord("com.frmewtwo.bloom", AppDetector.EVENT_ACTIVITY_RESUMED, 50_000L),
            UsageEventRecord("com.android.systemui", AppDetector.EVENT_ACTIVITY_RESUMED, 55_000L),
        )
        assertEquals("com.reddit.frontpage", AppDetector.pickLatestResumedPackage(events, ignored))
    }

    @Test
    fun assetsGuard_omitsAssetsWhenNoValidHttpsUrl() {
        assertFalse(PresenceValidator.shouldIncludeAssets("", ""))
        assertFalse(PresenceValidator.shouldIncludeAssets("bloom", "unregistered_key"))
        assertFalse(PresenceValidator.shouldIncludeAssets("http://insecure.example/a.png", null))
        assertTrue(
            PresenceValidator.shouldIncludeAssets(
                "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.webp",
                "",
            ),
        )
    }

    @Test
    fun pauseState_returnsIdleWhenNotBroadcastingEvenIfDirectRpcActive() {
        assertEquals(
            "idle",
            ConnectionStateMapper.resolve(
                isBroadcasting = false,
                connectionMode = ConnectionMode.DIRECT_RPC,
                directRpcActive = true,
                nativeStatus = 2,
                lastResultErrorType = 0,
            ),
        )
    }

    @Test
    fun rpcCoordinator_switchesModesAtomicallyAndClearsFirst() = runTest {
        val log = ArrayList<String>()
        var gen = 0L

        RpcCoordinator.switchMode(
            target = RpcMode.APPS,
            scope = this,
            onClearPresence = { log.add("clear:$it") },
            onBeginGeneration = { (++gen).also { log.add("begin:$it") } },
            onStartSource = { mode, g ->
                log.add("start:${mode.name}:$g")
                launch { delay(60_000L) }
            },
        )
        assertEquals(RpcMode.APPS, RpcCoordinator.state.value.mode)
        assertTrue(RpcCoordinator.state.value.isBroadcasting)

        RpcCoordinator.switchMode(
            target = RpcMode.MEDIA,
            scope = this,
            onClearPresence = { log.add("clear:$it") },
            onBeginGeneration = { (++gen).also { log.add("begin:$it") } },
            onStartSource = { mode, g ->
                log.add("start:${mode.name}:$g")
                launch { delay(60_000L) }
            },
        )
        assertEquals(RpcMode.MEDIA, RpcCoordinator.state.value.mode)

        RpcCoordinator.switchMode(
            target = RpcMode.NONE,
            scope = this,
            onClearPresence = { log.add("clear:$it") },
            onBeginGeneration = { (++gen).also { log.add("begin:$it") } },
            onStartSource = { _, _ -> error("NONE must not start a source") },
        )
        assertEquals(RpcMode.NONE, RpcCoordinator.state.value.mode)
        assertFalse(RpcCoordinator.state.value.isBroadcasting)

        assertEquals(
            listOf(
                "clear:mode_switch_apps",
                "begin:1",
                "start:APPS:1",
                "clear:mode_switch_media",
                "begin:2",
                "start:MEDIA:2",
                "clear:mode_none",
            ),
            log,
        )
    }

    @Test
    fun templateExpander_replacesAllVariables() {
        val result = TemplateExpander.expand(
            template = "{title} by {artist} • {album} [{app}]",
            app = "Spotify",
            title = "Nightfall",
            artist = "Nova",
            album = "Echoes",
        )
        assertEquals("Nightfall by Nova • Echoes [Spotify]", result)
    }

    @Test
    fun customPreset_serializationRoundTrip() {
        val preset = CustomPresetEntity(
            name = "Late Night",
            verb = "Competing",
            statusDisplayValue = 2,
            activityName = "Bloom",
            details = "Coding in Kotlin",
            state = "POCO X6 Pro",
            largeImageUrl = "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.webp",
            largeText = "Bloom Logo",
            smallImageUrl = "",
            smallText = "",
            timestampMode = "ELAPSED",
            customStartEpochSec = 0L,
            customEndEpochSec = 0L,
            button1Label = "GitHub",
            button1Url = "https://github.com/frmewtwo",
            button2Label = "API",
            button2Url = "https://bloom-api.goutam978112.workers.dev/health",
            updatedAtMs = 1_700_000_000_000L,
        )
        val encoded = Json.encodeToString(preset)
        val decoded = Json.decodeFromString<CustomPresetEntity>(encoded)
        assertEquals(preset, decoded)
    }

    @Test
    fun buttonSanitizer_enforces32CharsAndValidScheme() {
        val valid = PresenceValidator.sanitizeButton(
            PresenceButton("A".repeat(40), "https://example.com"),
        )
        assertNotNull(valid)
        assertEquals(32, valid!!.label.length)

        assertNull(PresenceValidator.sanitizeButton(PresenceButton("Bad", "ftp://example.com")))
        assertNull(PresenceValidator.sanitizeButton(PresenceButton("   ", "https://example.com")))
    }

    @Test
    fun arbitrator_prefersPlayingOverBufferingAndDropsZombies() {
        val arb = MediaArbitrator(bufferingHysteresisMs = 1_500L, zombieTimeoutMs = 45_000L)
        val now = 100_000L

        val playing = MediaSessionCandidate(
            key = "spotify:1",
            packageName = "com.spotify.music",
            title = "Track A",
            artist = "Artist A",
            playbackState = MediaPlaybackStates.STATE_PLAYING,
            positionMs = 10_000L,
            durationMs = 180_000L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = now - 2_000L,
            activeListIndex = 1,
            lastSeenElapsedMs = now,
        )
        val buffering = MediaSessionCandidate(
            key = "yt:2",
            packageName = "com.google.android.youtube",
            title = "Video B",
            artist = "Channel B",
            playbackState = MediaPlaybackStates.STATE_BUFFERING,
            positionMs = 0L,
            durationMs = 600_000L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = now - 500L,
            activeListIndex = 0,
            lastSeenElapsedMs = now,
        )
        val zombiePaused = MediaSessionCandidate(
            key = "old:3",
            packageName = "com.old.player",
            title = "Stale",
            artist = "Nobody",
            playbackState = MediaPlaybackStates.STATE_PAUSED,
            positionMs = 5_000L,
            durationMs = 100_000L,
            playbackSpeed = 0f,
            lastPositionUpdateElapsedMs = now - 50_000L,
            activeListIndex = 0,
            lastSeenElapsedMs = now - 50_000L,
        )

        val winner = arb.selectWinner(listOf(zombiePaused, buffering, playing), now)
        assertNotNull(winner)
        assertEquals("spotify:1", winner!!.key)

        assertNull(arb.selectWinner(listOf(zombiePaused), now))
    }

    @Test
    fun timestamps_extrapolateOnlyWhilePlaying_andGateSeekDrift() {
        val arb = MediaArbitrator(seekDriftThresholdMs = 3_000L, seekDebounceMs = 500L)
        val nowWallMs = 1_700_000_000_000L
        val nowElapsed = 50_000L

        val paused = MediaSessionCandidate(
            key = "s:1",
            packageName = "com.spotify.music",
            title = "Song",
            artist = "Artist",
            playbackState = MediaPlaybackStates.STATE_PAUSED,
            positionMs = 10_000L,
            durationMs = 120_000L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = nowElapsed,
            activeListIndex = 0,
        )
        assertNull(arb.computeTimestamps(paused, nowWallMs, nowElapsed))

        val playing = paused.copy(
            playbackState = MediaPlaybackStates.STATE_PLAYING,
            positionMs = 10_000L,
            lastPositionUpdateElapsedMs = nowElapsed - 5_000L,
            playbackSpeed = 1f,
        )
        val ts1 = arb.computeTimestamps(playing, nowWallMs, nowElapsed)
        assertNotNull(ts1)
        assertEquals(1_699_999_985L, ts1!!.startEpochSec)
        assertEquals(1_700_000_105L, ts1.endEpochSec)

        val smallDrift = playing.copy(positionMs = 11_000L)
        val ts2 = arb.computeTimestamps(smallDrift, nowWallMs, nowElapsed + 1_000L)
        assertEquals(ts1.startEpochSec, ts2!!.startEpochSec)

        val bigSeek = playing.copy(positionMs = 30_000L, lastPositionUpdateElapsedMs = nowElapsed + 1_000L)
        val ts3 = arb.computeTimestamps(bigSeek, nowWallMs + 1_000L, nowElapsed + 1_000L)
        assertTrue(ts3!!.startEpochSec != ts1.startEpochSec)
    }

    @Test
    fun rateLimiter_capsAt4Per20Seconds() {
        var clock = 1_000L
        val limiter = PresenceRateLimiter(maxUpdatesPerWindow = 4, windowMs = 20_000L, clockMs = { clock })

        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())

        clock += 19_999L
        assertFalse(limiter.tryAcquire())

        clock += 2L
        assertTrue(limiter.tryAcquire())
    }

    @Test
    fun urlGuard_enforcesHttpsAnd128CharLimit() {
        val valid = "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.webp"
        assertEquals(valid, PresenceValidator.sanitizeImageUrl(valid))
        assertEquals("", PresenceValidator.sanitizeImageUrl("http://example.com/icon.png"))

        val exact128 = "https://a.com/" + "x".repeat(128 - "https://a.com/".length)
        assertEquals(128, exact128.length)
        assertEquals(exact128, PresenceValidator.sanitizeImageUrl(exact128))

        val tooLong129 = exact128 + "x"
        assertEquals("", PresenceValidator.sanitizeImageUrl(tooLong129))
    }

    @Test
    fun bloomApiClient_parsesIconAndUploadJson() {
        val client = BloomApiClient()

        val icon = client.parseIconJson(
            """{"url":"https://play-lh.googleusercontent.com/abc","pkg":"com.spotify.music","cached":true}""",
        )
        assertNotNull(icon)
        assertEquals("https://play-lh.googleusercontent.com/abc", icon!!.url)
        assertEquals("com.spotify.music", icon.pkg)
        assertTrue(icon.cached)

        val upload = client.parseUploadJson(
            """{"url":"https://bloom-api.goutam978112.workers.dev/i/abcdef012345.webp","id":"abcdef012345.webp","cached":false}""",
        )
        assertNotNull(upload)
        assertEquals("https://bloom-api.goutam978112.workers.dev/i/abcdef012345.webp", upload!!.url)
        assertEquals("abcdef012345.webp", upload.id)
        assertFalse(upload.cached)
    }
}
