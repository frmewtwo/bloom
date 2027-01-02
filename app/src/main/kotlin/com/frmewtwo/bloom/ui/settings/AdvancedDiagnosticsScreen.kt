package com.frmewtwo.bloom.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BuildConfig
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.api.IconFetchResult
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.discord.ActivityVerb
import com.frmewtwo.bloom.discord.PresencePayload
import com.frmewtwo.bloom.discord.RoutingPresenceTransport
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.engine.LiveDiagnostics
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.components.SegmentedSettingRow
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.util.DeviceInfo
import kotlinx.coroutines.launch

/**
 * Dedicated Advanced & Diagnostics sub-screen keeping raw JSON, developer IDs,
 * API credentials, Accessibility boost, labeled timing sliders, and logs out of the main Settings screen.
 */
@Composable
fun AdvancedDiagnosticsScreen(
    settings: BloomSettings,
    usageGranted: Boolean,
    a11yConnected: Boolean,
    nlsGranted: Boolean,
    nlsConnected: Boolean,
    diagnostics: LiveDiagnostics,
    apiClient: BloomApiClient,
    discordTransport: RoutingPresenceTransport,
    onBack: () -> Unit,
    onSetDiscordAppId: (Long) -> Unit,
    onSetUsagePollMs: (Long) -> Unit,
    onSetLauncherGraceMs: (Long) -> Unit,
    onSetPausedMediaTimeoutSec: (Int) -> Unit,
    onSaveApiConfig: (url: String, key: String) -> Unit,
    onClearArtworkCache: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sem = LocalBloomSemanticColors.current
    val deviceDiagnosticsLine = remember { DeviceInfo.diagnosticsLine() }

    var appIdText by remember(settings.discordAppId) { mutableStateOf(settings.discordAppId.toString()) }
    var testPresenceStatus by remember { mutableStateOf<String?>(null) }
    var apiUrl by remember(settings.bloomApiUrl) { mutableStateOf(settings.bloomApiUrl) }
    var apiKey by remember(settings.bloomApiKey) { mutableStateOf(settings.bloomApiKey) }
    var apiHealthStatus by remember { mutableStateOf<String?>(null) }

    var showAppIdCard by remember { mutableStateOf(false) }
    var showApiCard by remember { mutableStateOf(false) }
    var showA11yCard by remember { mutableStateOf(false) }
    var showTimingCard by remember { mutableStateOf(false) }
    var showDiagnosticsCard by remember { mutableStateOf(true) }

    var usagePollSlider by remember(settings.usagePollIntervalMs) {
        mutableFloatStateOf(settings.usagePollIntervalMs.toFloat())
    }
    var graceSlider by remember(settings.launcherGraceHoldMs) {
        mutableFloatStateOf(settings.launcherGraceHoldMs / 1000f)
    }
    var pauseTimeoutSlider by remember(settings.pausedMediaTimeoutSec) {
        mutableFloatStateOf(settings.pausedMediaTimeoutSec.toFloat())
    }

    val oauthStateLabel by discordTransport.fallback.authStateLabelFlow.collectAsState()

    val diagnosticsText = remember(
        diagnostics,
        usageGranted,
        a11yConnected,
        nlsGranted,
        nlsConnected,
        settings.transportMode,
        oauthStateLabel,
    ) {
        buildString {
            appendLine(deviceDiagnosticsLine)
            appendLine("app: Bloom v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("connectionMode: ${settings.transportMode.label}")
            appendLine("transport: ${diagnostics.transport}")
            appendLine("discordPkg: ${diagnostics.connectedPackage}")
            appendLine("oauthStatus: $oauthStateLabel")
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
            bottom = navBarBottom + BloomSpacing.xxl,
        ),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.md),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Advanced & Diagnostics", style = BloomTypeTokens.ScreenTitle)
                    Text(
                        "Developer controls, detection timing & logs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Developer Tools")
                SegmentedSettingRow(
                    index = 0,
                    count = 2,
                    title = "Discord App ID & RPC Test",
                    subtitle = "App ID ${settings.discordAppId}",
                    icon = Icons.Rounded.Link,
                    trailing = {
                        Icon(
                            if (showAppIdCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showAppIdCard = !showAppIdCard },
                    expanded = showAppIdCard,
                    expandedContent = {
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
                        testPresenceStatus?.let { DiagnosticCodeBox(it) }
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 2,
                    title = "bloom-api & Artwork cache",
                    subtitle = settings.bloomApiUrl.removePrefix("https://"),
                    icon = Icons.Rounded.CloudDone,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Icon(
                            if (showApiCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showApiCard = !showApiCard },
                    expanded = showApiCard,
                    expandedContent = {
                        OutlinedTextField(
                            value = apiUrl,
                            onValueChange = { apiUrl = it },
                            label = { Text("Base URL") },
                            singleLine = true,
                            shape = BloomShapeTokens.SmallControl,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("X-Bloom-Key (optional)") },
                            singleLine = true,
                            shape = BloomShapeTokens.SmallControl,
                            modifier = Modifier.fillMaxWidth(),
                        )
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
                            ) { Text("Clear Cache") }
                        }
                        apiHealthStatus?.let { DiagnosticCodeBox(it) }
                    },
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Detection Tuning")
                SegmentedSettingRow(
                    index = 0,
                    count = 2,
                    title = "Accessibility Service",
                    subtitle = if (a11yConnected) "Active • Instant Boost" else "Optional — <100 ms app switching",
                    icon = Icons.Rounded.Bolt,
                    iconTint = if (a11yConnected) sem.connected else sem.info,
                    iconContainer = if (a11yConnected) sem.connectedContainer else sem.infoContainer,
                    trailing = {
                        Icon(
                            if (showA11yCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showA11yCard = !showA11yCard },
                    expanded = showA11yCard,
                    expandedContent = {
                        Text(
                            text = "Optional boost for faster app switching:\n1. App Info → ⋮ → Allow restricted settings\n2. Return → Enable Bloom Foreground Detector",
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
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 2,
                    title = "Detection timing & pause timeout",
                    subtitle = "Poll ${usagePollSlider.toInt()} ms • Grace ${"%.1f".format(graceSlider)} s • Pause ${pauseTimeoutSlider.toInt()} s",
                    icon = Icons.Rounded.Tune,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Icon(
                            if (showTimingCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showTimingCard = !showTimingCard },
                    expanded = showTimingCard,
                    expandedContent = {
                        Text("Usage poll interval: ${usagePollSlider.toInt()} ms", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = usagePollSlider,
                            onValueChange = { usagePollSlider = it },
                            valueRange = 500f..3000f,
                            steps = 4,
                            onValueChangeFinished = { onSetUsagePollMs(usagePollSlider.toLong()) },
                        )
                        Text("Launcher grace hold: ${"%.1f".format(graceSlider)} s", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = graceSlider,
                            onValueChange = { graceSlider = it },
                            valueRange = 1f..5f,
                            steps = 3,
                            onValueChangeFinished = { onSetLauncherGraceMs((graceSlider * 1000).toLong()) },
                        )
                        Text("Paused media clear timeout: ${pauseTimeoutSlider.toInt()} s", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = pauseTimeoutSlider,
                            onValueChange = { pauseTimeoutSlider = it },
                            valueRange = 30f..300f,
                            onValueChangeFinished = { onSetPausedMediaTimeoutSec(pauseTimeoutSlider.toInt()) },
                        )
                    },
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Diagnostics & Device Info")
                SegmentedSettingRow(
                    index = 0,
                    count = 1,
                    title = "Connection Diagnostics",
                    subtitle = "${diagnostics.rpcLogEvents.size} buffered events • $deviceDiagnosticsLine",
                    icon = Icons.Rounded.BugReport,
                    iconTint = if (diagnostics.lastError.isNotBlank()) sem.mutedError else sem.connected,
                    iconContainer = if (diagnostics.lastError.isNotBlank()) sem.mutedErrorContainer else sem.connectedContainer,
                    trailing = {
                        Icon(
                            if (showDiagnosticsCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showDiagnosticsCard = !showDiagnosticsCard },
                    expanded = showDiagnosticsCard,
                    expandedContent = {
                        DiagnosticCodeBox(diagnosticsText)
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("Bloom Diagnostics", diagnosticsText))
                                Toast.makeText(context, "Copied diagnostics & device info", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Copy Diagnostics")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun DiagnosticCodeBox(text: String) {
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
