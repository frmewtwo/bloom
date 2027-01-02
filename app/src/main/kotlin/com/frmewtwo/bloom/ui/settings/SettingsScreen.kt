package com.frmewtwo.bloom.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BuildConfig
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.api.IconFetchResult
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.TransportMode
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.PresencePayload
import com.frmewtwo.bloom.discord.RoutingPresenceTransport
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.engine.ActivityFormatter
import com.frmewtwo.bloom.engine.LiveDiagnostics
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.components.SegmentedSettingRow
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion
import com.frmewtwo.bloom.util.DeviceInfo
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    connectionState: BloomPresence,
    settings: BloomSettings,
    usageGranted: Boolean,
    a11yConnected: Boolean,
    nlsGranted: Boolean,
    nlsConnected: Boolean,
    diagnostics: LiveDiagnostics,
    apiClient: BloomApiClient,
    discordTransport: RoutingPresenceTransport,
    onOpenAppearance: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onSetDiscordAppId: (Long) -> Unit,
    onSetTransportMode: (TransportMode) -> Unit,
    onSetPrivacyMode: (Boolean) -> Unit,
    onSetInstantClear: (Boolean) -> Unit,
    onSetSourcePriorityOrder: (String) -> Unit,
    onSetUsagePollMs: (Long) -> Unit,
    onSetLauncherGraceMs: (Long) -> Unit,
    onSetDefaultStatusDisplay: (StatusDisplayMode) -> Unit,
    onSetShowElapsed: (Boolean) -> Unit,
    onSetShowProgressBar: (Boolean) -> Unit,
    onSetShowAppBadgeOnMedia: (Boolean) -> Unit,
    onSetShowPausedMedia: (Boolean) -> Unit,
    onSetPausedMediaTimeoutSec: (Int) -> Unit,
    onSetPauseOnScreenOff: (Boolean) -> Unit,
    onSetUploadYouTubeCoverArt: (Boolean) -> Unit,
    onSaveApiConfig: (url: String, key: String) -> Unit,
    onClearArtworkCache: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberBloomHaptics()
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current
    val isXiaomiDevice = remember { DeviceInfo.isXiaomiHyperOsOrMiui() }
    val bgRowCount = if (isXiaomiDevice) 6 else 5
    val deviceDiagnosticsLine = remember { DeviceInfo.diagnosticsLine() }

    var appIdText by remember(settings.discordAppId) { mutableStateOf(settings.discordAppId.toString()) }
    var testPresenceStatus by remember { mutableStateOf<String?>(null) }
    var apiUrl by remember(settings.bloomApiUrl) { mutableStateOf(settings.bloomApiUrl) }
    var apiKey by remember(settings.bloomApiKey) { mutableStateOf(settings.bloomApiKey) }
    var apiHealthStatus by remember { mutableStateOf<String?>(null) }

    var showDiscordControls by remember { mutableStateOf(false) }
    var showOptionalA11y by remember { mutableStateOf(false) }
    var showHyperOsGuide by remember { mutableStateOf(false) }
    var showApiConfig by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showFormatting by remember { mutableStateOf(false) }
    var showPrivacyInfo by remember { mutableStateOf(false) }

    var usagePollSlider by remember(settings.usagePollIntervalMs) {
        mutableFloatStateOf(settings.usagePollIntervalMs.toFloat())
    }
    var graceSlider by remember(settings.launcherGraceHoldMs) {
        mutableFloatStateOf(settings.launcherGraceHoldMs / 1000f)
    }
    var pauseTimeoutSlider by remember(settings.pausedMediaTimeoutSec) {
        mutableFloatStateOf(settings.pausedMediaTimeoutSec.toFloat())
    }

    val priorityOrder = remember(settings.sourcePriorityOrder) {
        ActivityFormatter.parsePriorityOrder(settings.sourcePriorityOrder)
    }

    val diagnosticsText = remember(diagnostics, usageGranted, a11yConnected, nlsGranted, nlsConnected, settings.transportMode) {
        buildString {
            appendLine(deviceDiagnosticsLine)
            appendLine("transportMode: ${settings.transportMode.name}")
            appendLine("transport: ${diagnostics.transport}")
            appendLine("discordPkg: ${diagnostics.connectedPackage}")
            appendLine("oauthFallback: ${discordTransport.fallback.authStateLabel}")
            appendLine("isOpen: ${diagnostics.isTransportOpen} | connecting: ${diagnostics.isConnectingAttempt} | published: ${diagnostics.hasPublishedActivity}")
            appendLine("lastAction: ${diagnostics.lastRpcAction}")
            appendLine("lastAck: ${diagnostics.lastAckJson}")
            appendLine("detector: ${diagnostics.activeDetectorSource}")
            appendLine("mediaSessions: ${diagnostics.activeMediaSessionCount}")
            appendLine("perms: usage=$usageGranted nlsGranted=$nlsGranted nlsBound=$nlsConnected a11y=$a11yConnected")
            appendLine("bloom-api: ${diagnostics.lastApiStatus}")
            appendLine("lg (${diagnostics.lastLargeImage.length}): ${diagnostics.lastLargeImage.ifEmpty { "-" }}")
            appendLine("sm (${diagnostics.lastSmallImage.length}): ${diagnostics.lastSmallImage.ifEmpty { "-" }}")
            if (diagnostics.lastError.isNotBlank()) {
                appendLine("error: ${diagnostics.lastError}")
            }
            if (diagnostics.rpcLogEvents.isNotEmpty()) {
                appendLine("--- last ${diagnostics.rpcLogEvents.size} rpc events ---")
                diagnostics.rpcLogEvents.forEach { appendLine(it) }
            }
        }.trimEnd()
    }

    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BloomSpacing.ScreenHorizontal,
            end = BloomSpacing.ScreenHorizontal,
            top = statusBarTop + BloomSpacing.sm,
            bottom = navBarBottom + BloomSpacing.NavBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.md),
    ) {
        item {
            BloomHeader(
                connectionState = connectionState,
                subtitle = "Account, appearance, background & diagnostics",
            )
        }

        // 1. Account (Discord AIDL Primary + Social SDK OAuth2 Fallback)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Account")
                SegmentedSettingRow(
                    index = 0,
                    count = 1,
                    title = "Discord Connection",
                    subtitle = buildString {
                        append(settings.transportMode.label)
                        append(" • ")
                        append(
                            if (diagnostics.connectedPackage != "-") diagnostics.connectedPackage
                            else discordTransport.fallback.authStateLabel,
                        )
                    },
                    icon = Icons.Rounded.Link,
                    iconTint = if (diagnostics.isTransportOpen) sem.connected else MaterialTheme.colorScheme.primary,
                    iconContainer = if (diagnostics.isTransportOpen) sem.connectedContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    trailing = {
                        Icon(
                            if (showDiscordControls) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showDiscordControls = !showDiscordControls },
                    expandedContent = if (showDiscordControls) {
                        {
                            Text(
                                text = "Transport Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(TransportMode.entries) { mode ->
                                    FilterChip(
                                        selected = settings.transportMode == mode,
                                        onClick = {
                                            haptics.tick()
                                            onSetTransportMode(mode)
                                        },
                                        label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                                        shape = CircleShape,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Fallback (Social SDK OAuth2)", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${discordTransport.fallback.authStateLabel} · Encrypted in Keystore",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (discordTransport.fallback.isSignedIn) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                discordTransport.fallback.signOut(settings.discordAppId)
                                                Toast.makeText(context, "Disconnected OAuth2 fallback", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        shape = CircleShape,
                                    ) { Text("Disconnect") }
                                } else {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val ok = discordTransport.fallback.startOAuth(settings.discordAppId)
                                                if (!ok) {
                                                    Toast.makeText(
                                                        context,
                                                        discordTransport.fallback.lastError.ifBlank { "OAuth2 unavailable" },
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
                                        },
                                        shape = CircleShape,
                                    ) { Text("Connect") }
                                }
                            }
                            OutlinedTextField(
                                value = appIdText,
                                onValueChange = { appIdText = it.filter(Char::isDigit) },
                                label = { Text("Discord Application ID") },
                                singleLine = true,
                                shape = BloomShapeTokens.SmallControl,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                                OutlinedButton(
                                    onClick = {
                                        onSetDiscordAppId(appIdText.toLongOrNull() ?: BuildConfig.DISCORD_APP_ID)
                                        Toast.makeText(context, "App ID saved", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = CircleShape,
                                ) { Text("Save ID") }
                                Button(
                                    onClick = {
                                        testPresenceStatus = "Sending test activity…"
                                        scope.launch {
                                            val iconUrl = when (val r = apiClient.fetchAppIcon(settings.bloomApiUrl, "com.discord")) {
                                                is IconFetchResult.Found -> r.url
                                                else -> ""
                                            }
                                            val ack = discordTransport.sendActivity(
                                                appId = settings.discordAppId,
                                                payload = PresencePayload(
                                                    name = "Bloom",
                                                    verb = ActivityVerb.PLAYING,
                                                    statusDisplayMode = StatusDisplayMode.DETAILS,
                                                    details = "Testing RPC (${settings.transportMode.label})",
                                                    state = "Bloom v${BuildConfig.VERSION_NAME}",
                                                    largeImageUrl = iconUrl,
                                                    largeText = "Bloom",
                                                    startEpochSec = System.currentTimeMillis() / 1000L,
                                                ),
                                            )
                                            testPresenceStatus = if (ack != null) {
                                                "${if (ack.ok) "ACK OK" else "ACK ERROR"}: ${ack.rawJson.take(260)}"
                                            } else {
                                                "Failed: ${discordTransport.lastError.ifEmpty { "no ACK" }}"
                                            }
                                        }
                                    },
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Test")
                                }
                                OutlinedButton(
                                    onClick = {
                                        testPresenceStatus = "Sending CLEAR…"
                                        scope.launch {
                                            val ack = discordTransport.clearActivity(
                                                reason = "manual_test_clear",
                                                disconnectAfterClear = false,
                                                appIdForReconnect = settings.discordAppId,
                                            )
                                            testPresenceStatus = if (ack != null) {
                                                "CLEAR ${if (ack.ok) "ACK OK" else "ERROR"}: ${ack.rawJson.take(260)}"
                                            } else {
                                                "Clear: ${discordTransport.lastError.ifEmpty { "skipped / timeout" }}"
                                            }
                                        }
                                    },
                                    shape = CircleShape,
                                ) { Text("Clear") }
                            }
                            testPresenceStatus?.let { MonospaceInfoBox(it) }
                        }
                    } else null,
                )
            }
        }

        // 2. Personalization
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Personalization")
                SegmentedSettingRow(
                    index = 0,
                    count = 1,
                    title = "Appearance",
                    subtitle = "${settings.themeId.label} • ${settings.appearanceMode.label}${if (settings.amoledBlack) " • AMOLED" else ""}",
                    icon = Icons.Rounded.Palette,
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                            Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
                            Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
                        }
                    },
                    onClick = onOpenAppearance,
                )
            }
        }

        // 3. Rich Presence
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Rich Presence")
                SegmentedSettingRow(
                    index = 0,
                    count = 3,
                    title = "Privacy mode",
                    subtitle = "Hide exact song/video titles, buttons & timestamps",
                    icon = Icons.Rounded.PrivacyTip,
                    iconTint = if (settings.privacyMode) sem.warning else sem.media,
                    iconContainer = if (settings.privacyMode) sem.warningContainer else sem.mediaContainer,
                    trailing = {
                        Switch(
                            checked = settings.privacyMode,
                            onCheckedChange = {
                                haptics.tick()
                                onSetPrivacyMode(it)
                            },
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 3,
                    title = "Presence formatting & priorities",
                    subtitle = "Display: ${settings.defaultStatusDisplayMode.label} • ${priorityOrder.joinToString(" › ") { it.label }}",
                    icon = Icons.Rounded.Tune,
                    iconTint = sem.media,
                    iconContainer = sem.mediaContainer,
                    trailing = {
                        Icon(
                            if (showFormatting) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showFormatting = !showFormatting },
                    expandedContent = if (showFormatting) {
                        {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(StatusDisplayMode.entries) { mode ->
                                    FilterChip(
                                        selected = settings.defaultStatusDisplayMode == mode,
                                        onClick = { onSetDefaultStatusDisplay(mode) },
                                        label = { Text(mode.label) },
                                        shape = CircleShape,
                                    )
                                }
                            }
                            ToggleRow("Instant clear", "Clear immediately on pause or app exit", settings.instantClear, onSetInstantClear)
                            ToggleRow("Elapsed timestamps", "Shows active session timer", settings.showElapsedTimestamps, onSetShowElapsed)
                            ToggleRow("Media progress bar", "Sends end timestamp (live streams stay start-only)", settings.showMediaProgressBar, onSetShowProgressBar)
                            ToggleRow("App badge on media", "Player icon as small_image", settings.showAppBadgeOnMedia, onSetShowAppBadgeOnMedia)
                            ToggleRow("Show paused media", "Keep visible briefly before clearing", settings.showPausedMedia, onSetShowPausedMedia)
                            if (settings.showPausedMedia && !settings.instantClear) {
                                Text("Pause clear timeout: ${pauseTimeoutSlider.toInt()} s", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = pauseTimeoutSlider,
                                    onValueChange = { pauseTimeoutSlider = it },
                                    valueRange = 30f..300f,
                                    onValueChangeFinished = { onSetPausedMediaTimeoutSec(pauseTimeoutSlider.toInt()) },
                                )
                            }
                            Text("Activity Priority (used by Quick Settings tile)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            priorityOrder.forEachIndexed { idx, mode ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("${idx + 1}. ${mode.label}", style = MaterialTheme.typography.bodyMedium)
                                    Row {
                                        IconButton(
                                            enabled = idx > 0,
                                            onClick = {
                                                haptics.tick()
                                                onSetSourcePriorityOrder(
                                                    ActivityFormatter.movePriority(settings.sourcePriorityOrder, mode, -1),
                                                )
                                            },
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            enabled = idx < priorityOrder.lastIndex,
                                            onClick = {
                                                haptics.tick()
                                                onSetSourcePriorityOrder(
                                                    ActivityFormatter.movePriority(settings.sourcePriorityOrder, mode, +1),
                                                )
                                            },
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    } else null,
                )
                SegmentedSettingRow(
                    index = 2,
                    count = 3,
                    title = "Upload YouTube / local cover art",
                    subtitle = "Music uses iTunes/Deezer first. Video thumbnails upload (24h TTL).",
                    icon = Icons.Rounded.CloudDone,
                    iconTint = sem.media,
                    iconContainer = sem.mediaContainer,
                    trailing = {
                        Switch(
                            checked = settings.uploadYouTubeCoverArt,
                            onCheckedChange = {
                                haptics.tick()
                                onSetUploadYouTubeCoverArt(it)
                            },
                        )
                    },
                )
            }
        }

        // 4. Background Operation
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Background Operation")
                SegmentedSettingRow(
                    index = 0,
                    count = bgRowCount,
                    title = "Usage Access",
                    subtitle = if (usageGranted) "Granted — primary app detector" else "Required for Apps mode",
                    icon = if (usageGranted) Icons.Rounded.CheckCircle else Icons.Rounded.QueryStats,
                    iconTint = if (usageGranted) sem.connected else sem.warning,
                    iconContainer = if (usageGranted) sem.connectedContainer else sem.warningContainer,
                    onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = bgRowCount,
                    title = "Notification Access",
                    subtitle = when {
                        nlsConnected -> "Connected — media session listener active"
                        nlsGranted -> "Granted — rebinding media listener"
                        else -> "Required for Media mode"
                    },
                    icon = if (nlsGranted) Icons.Rounded.CheckCircle else Icons.Rounded.NotificationsActive,
                    iconTint = if (nlsGranted) sem.connected else sem.warning,
                    iconContainer = if (nlsGranted) sem.connectedContainer else sem.warningContainer,
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                )
                SegmentedSettingRow(
                    index = 2,
                    count = bgRowCount,
                    title = "Accessibility Service",
                    subtitle = if (a11yConnected) "Active • Instant Boost" else "Optional — <100 ms app switching",
                    icon = Icons.Rounded.Bolt,
                    iconTint = if (a11yConnected) sem.connected else sem.info,
                    iconContainer = if (a11yConnected) sem.connectedContainer else sem.infoContainer,
                    trailing = {
                        Icon(
                            if (showOptionalA11y) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showOptionalA11y = !showOptionalA11y },
                    expandedContent = if (showOptionalA11y) {
                        {
                            Text(
                                text = "Not required — Usage Access is primary. Enable only for <100 ms switches.\n1. App Info → ⋮ → Allow restricted settings\n2. Return → Enable Bloom Foreground Detector",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                                Button(
                                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Enable")
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            },
                                        )
                                    },
                                    shape = CircleShape,
                                ) { Text("App Info") }
                            }
                        }
                    } else null,
                )
                SegmentedSettingRow(
                    index = 3,
                    count = bgRowCount,
                    title = "Pause on screen off",
                    subtitle = "Clears app presence while locked",
                    icon = Icons.Rounded.Schedule,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Switch(
                            checked = settings.pauseOnScreenOff,
                            onCheckedChange = {
                                haptics.tick()
                                onSetPauseOnScreenOff(it)
                            },
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 4,
                    count = bgRowCount,
                    title = "Detection timing",
                    subtitle = "Polling ${usagePollSlider.toInt()} ms • Launcher grace ${"%.1f".format(graceSlider)} s",
                    icon = Icons.Rounded.Tune,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = null,
                    expandedContent = {
                        Slider(
                            value = usagePollSlider,
                            onValueChange = { usagePollSlider = it },
                            valueRange = 500f..3000f,
                            steps = 4,
                            onValueChangeFinished = { onSetUsagePollMs(usagePollSlider.toLong()) },
                        )
                        Slider(
                            value = graceSlider,
                            onValueChange = { graceSlider = it },
                            valueRange = 1f..5f,
                            steps = 3,
                            onValueChangeFinished = { onSetLauncherGraceMs((graceSlider * 1000).toLong()) },
                        )
                    },
                )
                if (isXiaomiDevice) {
                    SegmentedSettingRow(
                        index = 5,
                        count = bgRowCount,
                        title = "HyperOS 3 checklist",
                        subtitle = "Keep background service alive on Xiaomi / Redmi / POCO",
                        icon = Icons.Rounded.BatteryChargingFull,
                        iconTint = sem.warning,
                        iconContainer = sem.warningContainer,
                        trailing = {
                            Icon(
                                if (showHyperOsGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = { showHyperOsGuide = !showHyperOsGuide },
                        expandedContent = if (showHyperOsGuide) {
                            {
                                Text(
                                    text = "• Background Autostart → ON\n• Battery Saver → No restrictions\n• Lock Bloom in Recents\n• Pause app activity if unused → OFF",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else null,
                    )
                }
            }
        }

        // 5. Advanced (bloom-api + Connection Diagnostics 30-event ring buffer)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Advanced")
                SegmentedSettingRow(
                    index = 0,
                    count = 2,
                    title = "bloom-api & Artwork cache",
                    subtitle = settings.bloomApiUrl.removePrefix("https://"),
                    icon = Icons.Rounded.CloudDone,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Icon(
                            if (showApiConfig) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showApiConfig = !showApiConfig },
                    expandedContent = if (showApiConfig) {
                        {
                            OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text("Base URL") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("X-Bloom-Key (optional)") }, singleLine = true, shape = BloomShapeTokens.SmallControl, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                                Button(
                                    onClick = {
                                        onSaveApiConfig(apiUrl, apiKey)
                                        Toast.makeText(context, "Saved API config", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = CircleShape,
                                ) { Text("Save") }
                                OutlinedButton(
                                    onClick = {
                                        apiHealthStatus = "Checking /health…"
                                        scope.launch { apiHealthStatus = apiClient.checkHealth(apiUrl) }
                                    },
                                    shape = CircleShape,
                                ) { Text("Test API") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            onClearArtworkCache()
                                            Toast.makeText(context, "Artwork cache cleared", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = CircleShape,
                                ) { Text("Clear") }
                            }
                            apiHealthStatus?.let { MonospaceInfoBox(it) }
                        }
                    } else null,
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 2,
                    title = "Connection Diagnostics",
                    subtitle = "${diagnostics.rpcLogEvents.size} buffered RPC events • ${diagnostics.lastRpcAction}",
                    icon = Icons.Rounded.BugReport,
                    iconTint = if (diagnostics.lastError.isNotBlank()) sem.mutedError else sem.connected,
                    iconContainer = if (diagnostics.lastError.isNotBlank()) sem.mutedErrorContainer else sem.connectedContainer,
                    trailing = {
                        Icon(
                            if (showDiagnostics) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showDiagnostics = !showDiagnostics },
                    expandedContent = if (showDiagnostics) {
                        {
                            MonospaceInfoBox(diagnosticsText)
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("Bloom Diagnostics", diagnosticsText))
                                    Toast.makeText(context, "Copied diagnostics", Toast.LENGTH_SHORT).show()
                                },
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Copy Diagnostics")
                            }
                        }
                    } else null,
                )
            }
        }

        // 6. About
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("About")
                SegmentedSettingRow(
                    index = 0,
                    count = 6,
                    title = "Bloom v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    subtitle = "Pure Kotlin AIDL • Soft Botanical Expressive",
                    icon = Icons.Rounded.Info,
                    trailing = {
                        BloomMark(
                            state = connectionState,
                            reducedMotion = reducedMotion,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 6,
                    title = "Source code",
                    subtitle = "github.com/frmewtwo/bloom",
                    icon = Icons.Rounded.Code,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open source repository",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/frmewtwo/bloom")))
                        }.onFailure {
                            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                SegmentedSettingRow(
                    index = 2,
                    count = 6,
                    title = "Releases & updates",
                    subtitle = "Check for newer APKs on GitHub",
                    icon = Icons.Rounded.NewReleases,
                    iconTint = sem.connected,
                    iconContainer = sem.connectedContainer,
                    trailing = {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open releases page",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/frmewtwo/bloom/releases")))
                        }.onFailure {
                            Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                SegmentedSettingRow(
                    index = 3,
                    count = 6,
                    title = "Privacy & license",
                    subtitle = "Local detection • No analytics or ads",
                    icon = Icons.Rounded.PrivacyTip,
                    iconTint = sem.media,
                    iconContainer = sem.mediaContainer,
                    trailing = {
                        Icon(
                            if (showPrivacyInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showPrivacyInfo = !showPrivacyInfo },
                    expandedContent = if (showPrivacyInfo) {
                        {
                            Text(
                                text = "Privacy: App and media detection run locally on your device. Presence is sent directly to Discord over official AIDL IPC with no user tokens, ads, or analytics. Cover art uses iTunes/Deezer lookups and optional bloom-api relay (24 h TTL).\n\nLicense: Licensed under the GNU General Public License v3.0 (GPL-3.0). See LICENSE in the repository.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else null,
                )
                SegmentedSettingRow(
                    index = 4,
                    count = 6,
                    title = "Device & version info",
                    subtitle = deviceDiagnosticsLine,
                    icon = Icons.Rounded.ContentCopy,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Bloom Device Info", deviceDiagnosticsLine))
                        Toast.makeText(context, "Copied device info", Toast.LENGTH_SHORT).show()
                    },
                )
                SegmentedSettingRow(
                    index = 5,
                    count = 6,
                    title = "Replay onboarding",
                    subtitle = "Walk through setup steps again",
                    icon = Icons.Rounded.Replay,
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    onClick = onReplayOnboarding,
                )
            }
        }
    }
}

@Composable
private fun MonospaceInfoBox(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.5.dp, LocalBloomSemanticColors.current.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
