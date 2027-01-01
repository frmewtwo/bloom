package com.frmewtwo.bloom.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BloomApp
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.engine.AppDetector
import com.frmewtwo.bloom.engine.BloomService
import com.frmewtwo.bloom.engine.EngineBus
import com.frmewtwo.bloom.engine.RpcCoordinator
import com.frmewtwo.bloom.ui.apps.AppsScreen
import com.frmewtwo.bloom.ui.components.AtmosphericBackdrop
import com.frmewtwo.bloom.ui.components.FloatingNavigationCapsule
import com.frmewtwo.bloom.ui.custom.CustomRpcStudioScreen
import com.frmewtwo.bloom.ui.home.HomeScreen
import com.frmewtwo.bloom.ui.navigation.BloomNavItems
import com.frmewtwo.bloom.ui.navigation.BloomRoute
import com.frmewtwo.bloom.ui.navigation.BloomTab
import com.frmewtwo.bloom.ui.onboarding.OnboardingScreen
import com.frmewtwo.bloom.ui.screens.AppearanceScreen
import com.frmewtwo.bloom.ui.settings.SettingsScreen
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BloomRoot(
    app: BloomApp,
    settings: BloomSettings,
    settingsLoaded: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()

    var route by remember { mutableStateOf<BloomRoute>(BloomRoute.Tab(BloomTab.HOME)) }
    val activeTab = (route as? BloomRoute.Tab)?.tab ?: BloomTab.HOME
    var replayingOnboarding by remember { mutableStateOf(false) }

    var usageGranted by remember { mutableStateOf(AppDetector.hasUsageAccess(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            usageGranted = AppDetector.hasUsageAccess(context)
            delay(1_500L)
        }
    }

    val state by RpcCoordinator.state.collectAsState()
    val a11yConnected by EngineBus.a11yConnected.collectAsState()
    val nlsConnected by EngineBus.nlsConnected.collectAsState()
    val recents by app.database.recentActivityDao().observeRecent().collectAsState(initial = emptyList())
    val presets by app.database.customPresetDao().observeAll().collectAsState(initial = emptyList())
    val overridesList by app.database.appOverrideDao().observeAll().collectAsState(initial = emptyList())
    val overridesMap = remember(overridesList) { overridesList.associateBy { it.packageName } }

    val showOnboarding = settingsLoaded && (!settings.hasCompletedOnboarding || replayingOnboarding)

    BackHandler(enabled = !showOnboarding && (route !is BloomRoute.Tab || activeTab != BloomTab.HOME)) {
        route = when (route) {
            BloomRoute.Appearance -> BloomRoute.Tab(BloomTab.SETTINGS)
            BloomRoute.CustomStudio -> BloomRoute.Tab(BloomTab.HOME)
            is BloomRoute.Tab -> BloomRoute.Tab(BloomTab.HOME)
        }
    }

    AtmosphericBackdrop(modifier = Modifier.fillMaxSize()) {
        if (!settingsLoaded) {
            Box(modifier = Modifier.fillMaxSize())
        } else if (showOnboarding) {
            OnboardingScreen(
                usageGranted = usageGranted,
                nlsConnected = nlsConnected,
                a11yConnected = a11yConnected,
                onFinish = {
                    replayingOnboarding = false
                    scope.launch { app.preferences.setHasCompletedOnboarding(true) }
                },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = route,
                    transitionSpec = {
                        val isOverlayPush = targetState !is BloomRoute.Tab && initialState is BloomRoute.Tab
                        val isOverlayPop = targetState is BloomRoute.Tab && initialState !is BloomRoute.Tab
                        when {
                            reducedMotion -> fadeIn() togetherWith fadeOut()
                            isOverlayPush -> (fadeIn() + slideInHorizontally { it / 6 }) togetherWith fadeOut()
                            isOverlayPop -> fadeIn() togetherWith (fadeOut() + slideOutHorizontally { it / 6 })
                            else -> fadeIn() togetherWith fadeOut()
                        }
                    },
                    label = "bloom_route",
                ) { current ->
                    when (current) {
                        BloomRoute.CustomStudio -> CustomRpcStudioScreen(
                            initial = settings.customRpc,
                            presets = presets,
                            apiBaseUrl = settings.bloomApiUrl,
                            apiKey = settings.bloomApiKey,
                            apiClient = app.apiClient,
                            onBack = { route = BloomRoute.Tab(BloomTab.HOME) },
                            onSaveAndApply = { cfg ->
                                scope.launch {
                                    app.preferences.setCustomRpc(cfg)
                                    BloomService.setMode(context, RpcMode.CUSTOM)
                                    route = BloomRoute.Tab(BloomTab.HOME)
                                }
                            },
                            onSavePreset = { preset ->
                                scope.launch { app.database.customPresetDao().upsert(preset) }
                            },
                            onDeletePreset = { presetName ->
                                scope.launch { app.database.customPresetDao().delete(presetName) }
                            },
                        )

                        BloomRoute.Appearance -> AppearanceScreen(
                            settings = settings,
                            connectionState = state.connectionState,
                            onBack = { route = BloomRoute.Tab(BloomTab.SETTINGS) },
                            onSelectTheme = { scope.launch { app.preferences.setThemeId(it) } },
                            onSelectAppearanceMode = { scope.launch { app.preferences.setAppearanceMode(it) } },
                            onSetAmoledBlack = { scope.launch { app.preferences.setAmoledBlack(it) } },
                            onSetCustomSeed = { scope.launch { app.preferences.setCustomSeedArgb(it) } },
                            onSetContrastLevel = { scope.launch { app.preferences.setContrastLevel(it) } },
                            onSetArtworkPalette = { scope.launch { app.preferences.setArtworkDynamicPalette(it) } },
                        )

                        is BloomRoute.Tab -> when (current.tab) {
                            BloomTab.HOME -> HomeScreen(
                                state = state,
                                usageGranted = usageGranted,
                                nlsConnected = nlsConnected,
                                uploadYouTubeCoverArt = settings.uploadYouTubeCoverArt,
                                artworkDynamicPalette = settings.artworkDynamicPalette,
                                recents = recents,
                                onSelectMode = { mode -> BloomService.setMode(context, mode) },
                                onStopAll = { BloomService.pause(context) },
                                onSetUploadYouTubeCoverArt = { enabled ->
                                    scope.launch { app.preferences.setUploadYouTubeCoverArt(enabled) }
                                },
                                onOpenCustomStudio = { route = BloomRoute.CustomStudio },
                                onOpenSettings = { route = BloomRoute.Tab(BloomTab.SETTINGS) },
                                onRecentClick = { item ->
                                    scope.launch {
                                        app.preferences.setCustomRpc(
                                            settings.customRpc.copy(
                                                name = item.title,
                                                details = item.title,
                                                state = item.subtitle,
                                                verb = ActivityVerb.fromLabel(item.verb),
                                            ),
                                        )
                                        BloomService.setMode(context, RpcMode.CUSTOM)
                                    }
                                },
                            )

                            BloomTab.APPS -> AppsScreen(
                                connectionState = state.connectionState,
                                overrides = overridesMap,
                                onUpsertOverride = { ov ->
                                    scope.launch { app.database.appOverrideDao().upsert(ov) }
                                },
                            )

                            BloomTab.SETTINGS -> SettingsScreen(
                                connectionState = state.connectionState,
                                settings = settings,
                                usageGranted = usageGranted,
                                a11yConnected = a11yConnected,
                                nlsConnected = nlsConnected,
                                diagnostics = state.diagnostics,
                                apiClient = app.apiClient,
                                discordTransport = app.discordTransport,
                                onOpenAppearance = { route = BloomRoute.Appearance },
                                onReplayOnboarding = { replayingOnboarding = true },
                                onSetDiscordAppId = { scope.launch { app.preferences.setDiscordAppId(it) } },
                                onSetUsagePollMs = { scope.launch { app.preferences.setUsagePollIntervalMs(it) } },
                                onSetLauncherGraceMs = { scope.launch { app.preferences.setLauncherGraceHoldMs(it) } },
                                onSetDefaultStatusDisplay = { scope.launch { app.preferences.setDefaultStatusDisplayMode(it) } },
                                onSetShowElapsed = { scope.launch { app.preferences.setShowElapsedTimestamps(it) } },
                                onSetShowProgressBar = { scope.launch { app.preferences.setShowMediaProgressBar(it) } },
                                onSetShowAppBadgeOnMedia = { scope.launch { app.preferences.setShowAppBadgeOnMedia(it) } },
                                onSetShowPausedMedia = { scope.launch { app.preferences.setShowPausedMedia(it) } },
                                onSetPausedMediaTimeoutSec = { scope.launch { app.preferences.setPausedMediaTimeoutSec(it) } },
                                onSetPauseOnScreenOff = { scope.launch { app.preferences.setPauseOnScreenOff(it) } },
                                onSetUploadYouTubeCoverArt = { scope.launch { app.preferences.setUploadYouTubeCoverArt(it) } },
                                onSaveApiConfig = { url, key -> scope.launch { app.preferences.setBloomApiConfig(url, key) } },
                                onClearArtworkCache = { app.artworkPipeline.clearCaches() },
                            )
                        }
                    }
                }

                if (route is BloomRoute.Tab) {
                    FloatingNavigationCapsule(
                        items = BloomNavItems,
                        selected = activeTab,
                        onSelect = { route = BloomRoute.Tab(it) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}
