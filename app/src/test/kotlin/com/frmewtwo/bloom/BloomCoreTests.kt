package com.frmewtwo.bloom

import com.frmewtwo.bloom.artwork.MusicArtworkResolver
import com.frmewtwo.bloom.artwork.YouTubeThumbnailGuard
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.db.CustomPresetEntity
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.data.prefs.SpoofTarget
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.DiscordIpcProtocol
import com.frmewtwo.bloom.discord.PresenceButton
import com.frmewtwo.bloom.discord.PresenceDispatcher
import com.frmewtwo.bloom.discord.PresencePayload
import com.frmewtwo.bloom.discord.PresenceRateLimiter
import com.frmewtwo.bloom.discord.PresenceTransport
import com.frmewtwo.bloom.discord.PresenceValidator
import com.frmewtwo.bloom.discord.RpcFrameReply
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.discord.TemplateExpander
import com.frmewtwo.bloom.engine.AppDebounceMachine
import com.frmewtwo.bloom.engine.AppDetector
import com.frmewtwo.bloom.engine.DetectorMode
import com.frmewtwo.bloom.engine.MediaArbitrator
import com.frmewtwo.bloom.engine.MediaPlaybackStates
import com.frmewtwo.bloom.engine.MediaSessionCandidate
import com.frmewtwo.bloom.engine.RpcCoordinator
import com.frmewtwo.bloom.engine.UsageEventRecord
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BloomCoreTests {

    @Test
    fun presenceDispatcher_usesEachStreamingIdentityAndRestoresDefault() = runBlocking {
        val appIds = Channel<Long>(Channel.UNLIMITED)
        val transport = object : PresenceTransport {
            override val isOpen = true
            override val isConnecting = false
            override val hasPublishedActivity = false
            override val connectedPackage = ""
            override val lastAckJson = ""
            override val lastAction = ""
            override val lastError = ""

            override fun setStateListener(listener: (() -> Unit)?) = Unit
            override fun recentEvents() = emptyList<String>()
            override suspend fun clearActivity(reason: String, disconnectAfterClear: Boolean, appIdForReconnect: Long) = null
            override suspend fun close(reason: String) = Unit

            override suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcFrameReply {
                appIds.send(appId)
                return RpcFrameReply(nonce = "presence", cmd = "SET_ACTIVITY", evt = null, ok = true, rawJson = "")
            }
        }
        val dispatcher = PresenceDispatcher(this, transport)
        val defaultId = BuildConfig.DISCORD_APP_ID
        dispatcher.beginGeneration(nextGen = 1L, targetAppId = defaultId)
        val payload = PresencePayload(name = "Bloom", verb = ActivityVerb.WATCHING, details = "A show", state = "")
        for (appId in listOf(SpoofTarget.NETFLIX.appId, SpoofTarget.CRUNCHYROLL.appId, null)) {
            dispatcher.enqueue(1L, payload.copy(applicationIdOverride = appId))
            assertEquals(appId ?: defaultId, withTimeout(5_000L) { appIds.receive() })
        }
    }

    @Test
    fun discordIpc_serializesSetActivityAndClearNullAndOmitsInvalidAssets() {
        val payload = PresencePayload(
            name = "Spotify",
            verb = ActivityVerb.LISTENING,
            statusDisplayMode = StatusDisplayMode.DETAILS,
            details = "Nightfall",
            state = "Nova",
            largeImageUrl = "unregistered_key",
            largeText = "Should not emit assets",
            startEpochSec = 1_700_000_000L,
            endEpochSec = 1_700_000_180L,
            button1 = PresenceButton("Open", "https://example.com"),
        )
        val raw = DiscordIpcProtocol.buildSetActivityFrame(pid = 1234, payload = payload, nonce = "n-1")
        val obj = Json.parseToJsonElement(raw).jsonObject
        assertEquals("SET_ACTIVITY", obj["cmd"]?.jsonPrimitive?.content)
        assertEquals("n-1", obj["nonce"]?.jsonPrimitive?.content)

        val act = obj["args"]!!.jsonObject["activity"]!!.jsonObject
        assertEquals("Spotify", act["name"]?.jsonPrimitive?.content)
        assertEquals("2", act["type"]?.jsonPrimitive?.content)
        assertNull("Unregistered image key must omit assets block", act["assets"])
        assertNotNull(act["timestamps"])
        assertNotNull(act["buttons"])

        val clearRaw = DiscordIpcProtocol.buildClearActivityFrame(pid = 1234, nonce = "n-clear")
        val clearObj = Json.parseToJsonElement(clearRaw).jsonObject
        assertEquals("SET_ACTIVITY", clearObj["cmd"]?.jsonPrimitive?.content)
        assertEquals("n-clear", clearObj["nonce"]?.jsonPrimitive?.content)
        val clearArgs = clearObj["args"]!!.jsonObject
        assertEquals("1234", clearArgs["pid"]?.jsonPrimitive?.content)
        assertFalse("Primary clear frame must omit activity key", clearArgs.containsKey("activity"))

        val fallbackRaw = DiscordIpcProtocol.buildClearActivityNullFallbackFrame(pid = 1234, nonce = "n-fb")
        val fallbackObj = Json.parseToJsonElement(fallbackRaw).jsonObject
        assertEquals(JsonNull, fallbackObj["args"]!!.jsonObject["activity"])
    }

    @Test
    fun discordIpc_parsesOkAndErrorAckFramesByNonce() {
        val okAck = DiscordIpcProtocol.parseAckFrame(
            """{"cmd":"SET_ACTIVITY","data":{"name":"Bloom"},"evt":null,"nonce":"abc-123"}""",
        )
        assertNotNull(okAck)
        assertTrue(okAck!!.ok)
        assertEquals("abc-123", okAck.nonce)
        assertEquals("SET_ACTIVITY", okAck.cmd)

        val errAck = DiscordIpcProtocol.parseAckFrame(
            """{"cmd":"SET_ACTIVITY","evt":"ERROR","data":{"code":4000,"message":"Invalid payload"},"nonce":"xyz-999"}""",
        )
        assertNotNull(errAck)
        assertFalse(errAck!!.ok)
        assertEquals("xyz-999", errAck.nonce)
        assertEquals(4000, errAck.errorCode)
        assertEquals("Invalid payload", errAck.errorMessage)
    }

    @Test
    fun clearExecutor_awaitsAck_andOmitsNullFallbackWhenPrimaryOk() = runTest {
        val sentFrames = ArrayList<String>()
        var reconnected = false
        val (cleared, reply) = com.frmewtwo.bloom.discord.ClearActivityExecutor.execute(
            pid = 999,
            isOpen = true,
            hasPublishedActivity = true,
            reconnectOnce = {
                reconnected = true
                true
            },
            sendAndAwait = { nonce, frame ->
                sentFrames.add(frame)
                com.frmewtwo.bloom.discord.RpcFrameReply(
                    nonce = nonce,
                    cmd = "SET_ACTIVITY",
                    evt = null,
                    ok = true,
                    rawJson = """{"cmd":"SET_ACTIVITY","evt":null,"nonce":"$nonce"}""",
                )
            },
            log = {},
        )
        assertTrue(cleared)
        assertNotNull(reply)
        assertFalse(reconnected)
        assertEquals(1, sentFrames.size)
        assertFalse(Json.parseToJsonElement(sentFrames[0]).jsonObject["args"]!!.jsonObject.containsKey("activity"))
    }

    @Test
    fun clearExecutor_fallsBackToActivityNullOnlyOnError() = runTest {
        val sentFrames = ArrayList<String>()
        val (cleared, reply) = com.frmewtwo.bloom.discord.ClearActivityExecutor.execute(
            pid = 999,
            isOpen = true,
            hasPublishedActivity = true,
            reconnectOnce = { false },
            sendAndAwait = { nonce, frame ->
                sentFrames.add(frame)
                if (sentFrames.size == 1) {
                    com.frmewtwo.bloom.discord.RpcFrameReply(
                        nonce = nonce,
                        cmd = "SET_ACTIVITY",
                        evt = "ERROR",
                        ok = false,
                        errorCode = 4000,
                        errorMessage = "activity required",
                        rawJson = """{"cmd":"SET_ACTIVITY","evt":"ERROR","data":{"code":4000},"nonce":"$nonce"}""",
                    )
                } else {
                    com.frmewtwo.bloom.discord.RpcFrameReply(
                        nonce = nonce,
                        cmd = "SET_ACTIVITY",
                        evt = null,
                        ok = true,
                        rawJson = """{"cmd":"SET_ACTIVITY","evt":null,"nonce":"$nonce"}""",
                    )
                }
            },
            log = {},
        )
        assertTrue(cleared)
        assertTrue(reply!!.ok)
        assertEquals(2, sentFrames.size)
        assertFalse(Json.parseToJsonElement(sentFrames[0]).jsonObject["args"]!!.jsonObject.containsKey("activity"))
        assertEquals(JsonNull, Json.parseToJsonElement(sentFrames[1]).jsonObject["args"]!!.jsonObject["activity"])
    }

    @Test
    fun clearExecutor_reconnectsOnceWhenClosedWithPublishedActivity() = runTest {
        var reconnectCalls = 0
        var sentCount = 0
        val (cleared, _) = com.frmewtwo.bloom.discord.ClearActivityExecutor.execute(
            pid = 123,
            isOpen = false,
            hasPublishedActivity = true,
            reconnectOnce = {
                reconnectCalls += 1
                true
            },
            sendAndAwait = { nonce, _ ->
                sentCount += 1
                com.frmewtwo.bloom.discord.RpcFrameReply(
                    nonce = nonce,
                    cmd = "SET_ACTIVITY",
                    evt = null,
                    ok = true,
                    rawJson = "{}",
                )
            },
            log = {},
        )
        assertTrue(cleared)
        assertEquals(1, reconnectCalls)
        assertEquals(1, sentCount)
    }

    @Test
    fun clearExecutor_skipsReconnectWhenNothingPublished() = runTest {
        var reconnectCalls = 0
        val (cleared, reply) = com.frmewtwo.bloom.discord.ClearActivityExecutor.execute(
            pid = 123,
            isOpen = false,
            hasPublishedActivity = false,
            reconnectOnce = {
                reconnectCalls += 1
                true
            },
            sendAndAwait = { _, _ -> error("must not send when nothing published") },
            log = {},
        )
        assertTrue(cleared)
        assertNull(reply)
        assertEquals(0, reconnectCalls)
    }

    @Test
    fun rpcEventRingBuffer_capsAt30Entries() {
        val ring = com.frmewtwo.bloom.discord.RpcEventRingBuffer(capacity = 30)
        for (i in 1..45) {
            ring.add("evt-$i")
        }
        val snap = ring.snapshot()
        assertEquals(30, snap.size)
        assertEquals("evt-16", snap.first())
        assertEquals("evt-45", snap.last())
    }

    @Test
    fun discordTransport_handleRemoteClosed_setsClosedAndNotOpen() {
        val transport = com.frmewtwo.bloom.discord.DiscordIpcTransport(
            android.content.ContextWrapper(null),
        )
        var notified = false
        transport.setStateListener { notified = true }
        transport.handleRemoteClosed(code = 1006, message = "remote_reset", source = "onClose")
        assertTrue(transport.closed)
        assertFalse(transport.isOpen)
        assertFalse(transport.isConnecting)
        assertTrue(notified)
        assertTrue(transport.lastError.contains("1006"))
        assertTrue(transport.recentEvents().any { it.contains("onClose code=1006") })
    }

    @Test
    fun musicArtwork_normalizesAndParsesItunesAndDeezer() {
        assertEquals("nightfall", MusicArtworkResolver.normalizePart("Nightfall (Official Video) [Lyrics]"))
        assertEquals("nova", MusicArtworkResolver.normalizePart("Nova - Topic"))
        assertEquals("t:cafe|nova", MusicArtworkResolver.cacheKey("Café (feat. X)", "NovaVEVO"))

        val itunesJson = """
            {
              "results": [
                {
                  "trackName": "Nightfall",
                  "artistName": "Nova",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music123/v4/aa/bb/source/100x100bb.jpg"
                }
              ]
            }
        """.trimIndent()
        val itunesUrl = MusicArtworkResolver.parseItunesArtworkUrl(itunesJson, "Nightfall", "Nova")
        assertNotNull(itunesUrl)
        assertTrue(itunesUrl!!.contains("600x600bb.jpg"))
        assertTrue(itunesUrl.length <= 128)

        val deezerJson = """
            {
              "data": [
                {
                  "title": "Nightfall",
                  "artist": { "name": "Nova" },
                  "album": {
                    "cover_big": "https://cdn-images.dzcdn.net/images/cover/abc/500x500.jpg",
                    "cover_xl": "https://cdn-images.dzcdn.net/images/cover/abc/1000x1000.jpg"
                  }
                }
              ]
            }
        """.trimIndent()
        val deezerUrl = MusicArtworkResolver.parseDeezerArtworkUrl(deezerJson, "Nightfall", "Nova")
        assertEquals("https://cdn-images.dzcdn.net/images/cover/abc/1000x1000.jpg", deezerUrl)
    }

    @Test
    fun youtubePackageAndStaleThumbnailGuard_workAsExpected() {
        assertTrue(MusicArtworkResolver.isYouTubeVideoPackage("com.google.android.youtube"))
        assertTrue(MusicArtworkResolver.isYouTubeVideoPackage("app.revanced.android.youtube"))
        assertFalse(MusicArtworkResolver.isYouTubeVideoPackage("com.google.android.apps.youtube.music"))
        assertTrue(MusicArtworkResolver.isMusicPackage("com.google.android.apps.youtube.music"))

        val guard = YouTubeThumbnailGuard()
        assertFalse(guard.isStaleOnTitleChange("Video 1", "hashA"))
        guard.commit("Video 1", "hashA")
        // Title changed while bitmap hash stayed identical -> stale!
        assertTrue(guard.isStaleOnTitleChange("Video 2", "hashA"))
        // Once bitmap updates to hashB -> fresh!
        assertFalse(guard.isStaleOnTitleChange("Video 2", "hashB"))
    }

    @Test
    fun debounce_appSwitchIs100ms_launcherGraceIs2000ms_noiseIgnored() {
        val m = AppDebounceMachine(appSwitchDebounceMs = 100L, launcherGraceHoldMs = 2_000L)
        val ignored = setOf("com.android.systemui", "com.google.android.inputmethod.latin")
        val launchers = setOf("com.mi.android.globallauncher")

        m.onCandidate("com.spotify.music", nowMs = 1_000L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(1_099L))
        assertTrue(m.tick(1_100L))
        assertEquals("com.spotify.music", m.committedPackage)

        m.onCandidate("com.android.systemui", nowMs = 1_200L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(5_000L))
        assertEquals("com.spotify.music", m.committedPackage)

        m.onCandidate("com.mi.android.globallauncher", nowMs = 6_000L, ignoredPackages = ignored, launcherPackages = launchers)
        assertFalse(m.tick(7_999L))
        assertEquals("com.spotify.music", m.committedPackage)
        assertTrue(m.tick(8_000L))
        assertNull(m.committedPackage)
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
                "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.jpg",
                "",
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
            largeImageUrl = "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.jpg",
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
    fun urlGuard_enforcesHttpsAnd300CharLimit() {
        val valid = "https://bloom-api.goutam978112.workers.dev/i/0123456789ab.jpg"
        assertEquals(valid, PresenceValidator.sanitizeImageUrl(valid))
        assertEquals("", PresenceValidator.sanitizeImageUrl("http://example.com/icon.png"))

        val exact300 = "https://a.com/" + "x".repeat(300 - "https://a.com/".length)
        assertEquals(300, exact300.length)
        assertEquals(exact300, PresenceValidator.sanitizeImageUrl(exact300))

        assertEquals("mp:external/example", PresenceValidator.sanitizeImageUrl("mp:external/example"))

        val tooLong301 = exact300 + "x"
        assertEquals("", PresenceValidator.sanitizeImageUrl(tooLong301))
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
            """{"url":"https://bloom-api.goutam978112.workers.dev/i/abcdef012345.jpg","id":"abcdef012345.jpg","cached":false}""",
        )
        assertNotNull(upload)
        assertEquals("https://bloom-api.goutam978112.workers.dev/i/abcdef012345.jpg", upload!!.url)
        assertEquals("abcdef012345.jpg", upload.id)
        assertFalse(upload.cached)
    }

    @Test
    fun deviceInfo_gatesHyperOsAndMiuiProperly() {
        val info = com.frmewtwo.bloom.util.DeviceInfo
        assertTrue(info.isXiaomiHyperOsOrMiui(manufacturer = "Xiaomi", brand = "POCO", hyperOsVersion = null, miuiVersion = null))
        assertTrue(info.isXiaomiHyperOsOrMiui(manufacturer = "xiaomi", brand = "redmi", hyperOsVersion = null, miuiVersion = null))
        assertTrue(info.isXiaomiHyperOsOrMiui(manufacturer = "Other", brand = "Other", hyperOsVersion = "OS2.0.1", miuiVersion = null))
        assertTrue(info.isXiaomiHyperOsOrMiui(manufacturer = "Other", brand = "Other", hyperOsVersion = null, miuiVersion = "V816"))
        assertFalse(info.isXiaomiHyperOsOrMiui(manufacturer = "Google", brand = "google", hyperOsVersion = null, miuiVersion = null))
        assertFalse(info.isXiaomiHyperOsOrMiui(manufacturer = "Samsung", brand = "samsung", hyperOsVersion = "", miuiVersion = ""))
        assertEquals("HyperOS OS2.0.1", info.hyperOsOrMiuiLabel(hyperOsVersion = "OS2.0.1", miuiVersion = "V816"))
        assertEquals("MIUI V14", info.hyperOsOrMiuiLabel(hyperOsVersion = "", miuiVersion = "V14"))
        assertNull(info.hyperOsOrMiuiLabel(hyperOsVersion = null, miuiVersion = null))
    }

    @Test
    fun roomMigration2To3_usesSafeAlterTableStatementsAndMatchesEntityDefaults() {
        val stmts = com.frmewtwo.bloom.data.db.BloomDatabase.MIGRATION_2_3_STATEMENTS
        assertEquals(4, stmts.size)
        assertTrue(stmts.all { it.startsWith("ALTER TABLE app_overrides ADD COLUMN ") })

        val expectedDefaults = mapOf(
            "privacyMode" to "0",
            "showArtwork" to "1",
            "showTimestamps" to "1",
            "priority" to "0",
        )
        for ((fieldName, expectedDefault) in expectedDefaults) {
            assertTrue(
                "Missing MIGRATION_2_3 default for $fieldName",
                stmts.any { it.contains("ADD COLUMN $fieldName INTEGER NOT NULL DEFAULT $expectedDefault") },
            )
        }

        // Verify KSP-generated Room TableInfo matches SQL DEFAULT values exactly (avoids Room 2.7 validation crash)
        val generatedImpl = listOf(
            java.io.File("build/generated/ksp/debug/kotlin/com/frmewtwo/bloom/data/db/BloomDatabase_Impl.kt"),
            java.io.File("build/generated/ksp/minified/kotlin/com/frmewtwo/bloom/data/db/BloomDatabase_Impl.kt"),
            java.io.File("app/build/generated/ksp/debug/kotlin/com/frmewtwo/bloom/data/db/BloomDatabase_Impl.kt"),
        ).firstOrNull { it.exists() }
        assertNotNull("Expected KSP-generated BloomDatabase_Impl.kt to exist", generatedImpl)
        val collapsed = generatedImpl!!.readText().replace(Regex("""\s+"""), " ")
        for ((fieldName, expectedDefault) in expectedDefaults) {
            val expectedSnippet = "TableInfo.Column(\"$fieldName\", \"INTEGER\", true, 0, \"$expectedDefault\", TableInfo.CREATED_FROM_ENTITY)"
            assertTrue(
                "KSP TableInfo for $fieldName did not match default \"$expectedDefault\" in ${generatedImpl.path}",
                collapsed.contains(expectedSnippet),
            )
        }

        val ov = com.frmewtwo.bloom.data.db.AppOverrideEntity(packageName = "com.spotify.music")
        assertFalse(ov.privacyMode)
        assertTrue(ov.showArtwork)
        assertTrue(ov.showTimestamps)
        assertEquals(0, ov.priority)
    }

    @Test
    fun activityFormatter_formatsAnimeAndTvEpisodes() {
        val fmt = com.frmewtwo.bloom.engine.ActivityFormatter
        assertEquals("S1:E4 Frieren", fmt.formatEpisodeTitle("S01E04 - Frieren"))
        assertEquals("S2:E12 finale", fmt.formatEpisodeTitle("Season 2 Episode 12: finale"))
        assertEquals("S3:E7 Show Name", fmt.formatEpisodeTitle("Show Name 3x07"))
        assertEquals("E15 Opening Arc", fmt.formatEpisodeTitle("Ep. 15 - Opening Arc"))
        assertEquals("Normal Song Title", fmt.formatEpisodeTitle("Normal Song Title"))
    }

    @Test
    fun activityFormatter_detectsLiveStreamsAndStatusLabels() {
        val fmt = com.frmewtwo.bloom.engine.ActivityFormatter
        assertTrue(fmt.isLiveStream(durationMs = 0L, title = "Lofi Girl [LIVE]"))
        assertTrue(fmt.isLiveStream(durationMs = 25L * 3600L * 1000L, title = "24/7 Stream"))
        assertFalse(fmt.isLiveStream(durationMs = 180_000L, title = "Live Forever"))
        assertEquals("Live", fmt.resolvePlaybackStatusLabel(isLive = true, isPlaying = true))
        assertEquals("Paused", fmt.resolvePlaybackStatusLabel(isLive = true, isPlaying = false))
        assertEquals("Playing", fmt.resolvePlaybackStatusLabel(isLive = false, isPlaying = true))
        assertEquals("Paused", fmt.resolvePlaybackStatusLabel(isLive = false, isPlaying = false))
    }

    @Test
    fun activityFormatter_privacyModeStripsDetailsButtonsTimestampsAndArtwork() {
        val raw = PresencePayload(
            name = "YouTube",
            verb = ActivityVerb.WATCHING,
            details = "Secret Video Title",
            state = "Secret Channel",
            largeImageUrl = "https://example.com/thumb.jpg",
            largeText = "Secret Thumb",
            smallImageUrl = "https://example.com/icon.png",
            smallText = "YouTube · Live",
            startEpochSec = 1_700_000_000L,
            endEpochSec = 1_700_000_500L,
            button1 = PresenceButton("Watch", "https://example.com"),
        )
        val masked = com.frmewtwo.bloom.engine.ActivityFormatter.applyPrivacyMode(raw)
        assertEquals("Watching YouTube", masked.details)
        assertEquals("Privacy mode", masked.state)
        assertEquals("", masked.largeImageUrl)
        assertEquals("", masked.smallImageUrl)
        assertEquals(0L, masked.startEpochSec)
        assertEquals(0L, masked.endEpochSec)
        assertNull(masked.button1)
        assertNull(masked.button2)
    }

    @Test
    fun activityFormatter_priorityOrderingAndLocalStatsWork() {
        val fmt = com.frmewtwo.bloom.engine.ActivityFormatter
        assertEquals(listOf(RpcMode.MEDIA, RpcMode.APPS, RpcMode.CUSTOM), fmt.parsePriorityOrder("MEDIA,APPS,CUSTOM"))
        val moved = fmt.movePriority("MEDIA,APPS,CUSTOM", RpcMode.CUSTOM, -1)
        assertEquals("MEDIA,CUSTOM,APPS", moved)

        val recents = listOf(
            com.frmewtwo.bloom.data.db.RecentActivityEntity("1", "Song A", "Art", "Listening", "com.spotify.music", 10L),
            com.frmewtwo.bloom.data.db.RecentActivityEntity("2", "Song B", "Art", "Listening", "com.spotify.music", 20L),
            com.frmewtwo.bloom.data.db.RecentActivityEntity("3", "Video", "Chan", "Watching", "com.google.android.youtube", 30L),
        )
        val stats = com.frmewtwo.bloom.engine.LocalActivityStats.compute(recents)
        assertEquals(3, stats.totalSessions)
        assertEquals(2, stats.uniqueApps)
        assertEquals("com.spotify.music", stats.topApps.first().packageName)
        assertEquals(2, stats.topApps.first().count)
        assertEquals(2, stats.verbCounts["Listening"])
        assertEquals(1, stats.verbCounts["Watching"])
    }

    @Test
    fun arbitrator_respectsPackagePriorityRanking() {
        val arb = MediaArbitrator()
        val now = 100_000L
        val normalRecent = MediaSessionCandidate(
            key = "yt:1",
            packageName = "com.google.android.youtube",
            title = "Video",
            artist = "Chan",
            playbackState = MediaPlaybackStates.STATE_PLAYING,
            positionMs = 1_000L,
            durationMs = 60_000L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = now,
            activeListIndex = 0,
            lastSeenElapsedMs = now,
        )
        val pinnedOlder = MediaSessionCandidate(
            key = "spotify:1",
            packageName = "com.spotify.music",
            title = "Song",
            artist = "Artist",
            playbackState = MediaPlaybackStates.STATE_PLAYING,
            positionMs = 5_000L,
            durationMs = 180_000L,
            playbackSpeed = 1f,
            lastPositionUpdateElapsedMs = now - 5_000L,
            activeListIndex = 1,
            lastSeenElapsedMs = now,
        )
        val winner = arb.selectWinner(
            candidates = listOf(normalRecent, pinnedOlder),
            nowElapsedMs = now,
            packagePriorities = mapOf("com.spotify.music" to 2),
        )
        assertNotNull(winner)
        assertEquals("spotify:1", winner!!.key)
    }

    @Test
    fun discordOAuthPkce_generatesS256ChallengeAndFormUrlEncodedPayload() {
        val pkce = com.frmewtwo.bloom.discord.DiscordOAuthPkce
        val session = pkce.generateSession()
        assertTrue(session.codeVerifier.length >= 43)
        assertEquals(pkce.codeChallengeS256(session.codeVerifier), session.codeChallenge)
        assertTrue(session.state.isNotBlank())

        val redirect = pkce.redirectUriForAppId(1588226588334620813L)
        assertEquals("discord-1588226588334620813:/authorize/callback", redirect)

        val authUrl = pkce.buildAuthorizeUrl(appId = 1588226588334620813L, session = session)
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("state=${session.state}"))
        assertTrue(authUrl.contains("response_type=code"))

        val form = pkce.buildTokenExchangeForm(
            appId = 1588226588334620813L,
            code = "test-code",
            codeVerifier = session.codeVerifier,
        )
        assertEquals("application/x-www-form-urlencoded", form.contentType().toString())
        val map = (0 until form.size).associate { form.name(it) to form.value(it) }
        assertEquals("authorization_code", map["grant_type"])
        assertEquals("test-code", map["code"])
        assertEquals(session.codeVerifier, map["code_verifier"])
        assertEquals(redirect, map["redirect_uri"])

        val parsed = pkce.parseTokenResponse(
            """{"access_token":"tok_abc","refresh_token":"ref_xyz","expires_in":604800}""",
            nowEpochSec = 1_700_000_000L,
        )
        assertNotNull(parsed)
        assertEquals("tok_abc", parsed!!.accessToken)
        assertEquals("ref_xyz", parsed.refreshToken)
        assertEquals(1_700_604_800L, parsed.expiresAtEpochSec)
    }

    @Test
    fun transportMode_usesEqualPeerLabelsWithoutFallbackWording() {
        for (mode in com.frmewtwo.bloom.data.prefs.TransportMode.entries) {
            assertFalse("Label must not contain Fallback: ${mode.label}", mode.label.contains("fallback", ignoreCase = true))
            assertFalse("Subtitle must not contain Fallback: ${mode.subtitle}", mode.subtitle.contains("fallback", ignoreCase = true))
        }
    }
}
