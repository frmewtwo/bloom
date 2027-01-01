package com.frmewtwo.bloom.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BloomApp
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.PresenceMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.engine.BloomService
import com.frmewtwo.bloom.engine.EngineBus
import com.frmewtwo.bloom.ui.apps.AppsScreen
import com.frmewtwo.bloom.ui.custom.CustomRpcStudioScreen
import com.frmewtwo.bloom.ui.home.HomeScreen
import com.frmewtwo.bloom.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

private enum class BloomTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    APPS("Apps", Icons.Rounded.Apps),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun BloomRoot(app: BloomApp, settings: BloomSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(BloomTab.HOME) }
    var showCustomStudio by remember { mutableStateOf(false) }

    val snapshot by EngineBus.snapshot.collectAsState()
    val a11yConnected by EngineBus.a11yConnected.collectAsState()
    val nlsConnected by EngineBus.nlsConnected.collectAsState()
    val recents by app.database.recentActivityDao().observeRecent().collectAsState(initial = emptyList())
    val presets by app.database.customPresetDao().observeAll().collectAsState(initial = emptyList())
    val overridesList by app.database.appOverrideDao().observeAll().collectAsState(initial = emptyList())
    val overridesMap = remember(overridesList) { overridesList.associateBy { it.packageName } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            AnimatedContent(
                targetState = showCustomStudio to activeTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "root_content",
            ) { (studioOpen, tab) ->
                if (studioOpen) {
                    CustomRpcStudioScreen(
                        initial = settings.customRpc,
                        presets = presets,
                        apiBaseUrl = settings.bloomApiUrl,
                        apiKey = settings.bloomApiKey,
                        apiClient = app.apiClient,
                        onBack = { showCustomStudio = false },
                        onSaveAndApply = { cfg ->
                            scope.launch {
                                app.preferences.setCustomRpc(cfg)
                                app.preferences.setPresenceMode(PresenceMode.CUSTOM)
                                showCustomStudio = false
                            }
                        },
                        onSavePreset = { preset ->
                            scope.launch { app.database.customPresetDao().upsert(preset) }
                        },
                        onDeletePreset = { presetName ->
                            scope.launch { app.database.customPresetDao().delete(presetName) }
                        },
                    )
                } else {
                    when (tab) {
                        BloomTab.HOME -> HomeScreen(
                            snapshot = snapshot,
                            currentMode = settings.presenceMode,
                            recents = recents,
                            onToggleBroadcast = {
                                if (snapshot.isBroadcasting) {
                                    BloomService.pause(context)
                                } else {
                                    BloomService.start(context)
                                }
                            },
                            onSelectMode = { mode ->
                                scope.launch { app.preferences.setPresenceMode(mode) }
                            },
                            onOpenCustomStudio = { showCustomStudio = true },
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
                                    app.preferences.setPresenceMode(PresenceMode.CUSTOM)
                                }
                            },
                        )
                        BloomTab.APPS -> AppsScreen(
                            connectionState = snapshot.connectionState,
                            overrides = overridesMap,
                            onUpsertOverride = { ov ->
                                scope.launch { app.database.appOverrideDao().upsert(ov) }
                            },
                        )
                        BloomTab.SETTINGS -> SettingsScreen(
                            connectionState = snapshot.connectionState,
                            settings = settings,
                            a11yConnected = a11yConnected,
                            nlsConnected = nlsConnected,
                            diagnostics = snapshot.diagnostics,
                            apiClient = app.apiClient,
                            onSetConnectionMode = { scope.launch { app.preferences.setConnectionMode(it) } },
                            onSetDiscordAppId = { scope.launch { app.preferences.setDiscordAppId(it) } },
                            onClearOAuthTokens = { scope.launch { app.preferences.clearOAuthTokens() } },
                            onSetUsagePollMs = { scope.launch { app.preferences.setUsagePollIntervalMs(it) } },
                            onSetLauncherGraceMs = { scope.launch { app.preferences.setLauncherGraceHoldMs(it) } },
                            onSetDefaultStatusDisplay = { scope.launch { app.preferences.setDefaultStatusDisplayMode(it) } },
                            onSetShowElapsed = { scope.launch { app.preferences.setShowElapsedTimestamps(it) } },
                            onSetShowProgressBar = { scope.launch { app.preferences.setShowMediaProgressBar(it) } },
                            onSetShowAppBadgeOnMedia = { scope.launch { app.preferences.setShowAppBadgeOnMedia(it) } },
                            onSetShowPausedMedia = { scope.launch { app.preferences.setShowPausedMedia(it) } },
                            onSetPausedMediaTimeoutSec = { scope.launch { app.preferences.setPausedMediaTimeoutSec(it) } },
                            onSetMediaOverridesApps = { scope.launch { app.preferences.setMediaOverridesApps(it) } },
                            onSetPauseOnScreenOff = { scope.launch { app.preferences.setPauseOnScreenOff(it) } },
                            onSetThemeMode = { scope.launch { app.preferences.setThemeMode(it) } },
                            onSetUploadLocalBitmaps = { scope.launch { app.preferences.setUploadLocalBitmaps(it) } },
                            onSaveApiConfig = { url, key -> scope.launch { app.preferences.setBloomApiConfig(url, key) } },
                            onClearArtworkCache = { app.artworkPipeline.clearCaches() },
                        )
                    }
                }
            }

            if (!showCustomStudio) {
                SlimFloatingNavBar(
                    selectedTab = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun SlimFloatingNavBar(
    selectedTab: BloomTab,
    onSelect: (BloomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = CircleShape,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BloomTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val bg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                    label = "nav_bg_${tab.name}",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "nav_fg_${tab.name}",
                )
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelect(tab) },
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(18.dp))
                        if (selected) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
