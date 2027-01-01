package com.frmewtwo.bloom.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BuildConfig
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.api.IconFetchResult
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.ThemeMode
import com.frmewtwo.bloom.discord.ConnectionMode
import com.frmewtwo.bloom.discord.DiscordBridge
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.engine.AppDetector
import com.frmewtwo.bloom.engine.LiveDiagnostics
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.BloomSectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    connectionState: BloomPresence,
    settings: BloomSettings,
    a11yConnected: Boolean,
    nlsConnected: Boolean,
    diagnostics: LiveDiagnostics,
    apiClient: BloomApiClient,
    onSetConnectionMode: (ConnectionMode) -> Unit,
    onSetDiscordAppId: (Long) -> Unit,
    onClearOAuthTokens: () -> Unit,
    onSetUsagePollMs: (Long) -> Unit,
    onSetLauncherGraceMs: (Long) -> Unit,
    onSetDefaultStatusDisplay: (StatusDisplayMode) -> Unit,
    onSetShowElapsed: (Boolean) -> Unit,
    onSetShowProgressBar: (Boolean) -> Unit,
    onSetShowAppBadgeOnMedia: (Boolean) -> Unit,
    onSetShowPausedMedia: (Boolean) -> Unit,
    onSetPausedMediaTimeoutSec: (Int) -> Unit,
    onSetMediaOverridesApps: (Boolean) -> Unit,
    onSetPauseOnScreenOff: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetUploadLocalBitmaps: (Boolean) -> Unit,
    onSaveApiConfig: (url: String, key: String) -> Unit,
    onClearArtworkCache: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var usageGranted by remember { mutableStateOf(AppDetector.hasUsageAccess(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            usageGranted = AppDetector.hasUsageAccess(context)
            delay(1_500L)
        }
    }

    var appIdText by remember(settings.discordAppId) { mutableStateOf(settings.discordAppId.toString()) }
    var testPresenceStatus by remember { mutableStateOf<String?>(null) }
    var apiUrl by remember(settings.bloomApiUrl) { mutableStateOf(settings.bloomApiUrl) }
    var apiKey by remember(settings.bloomApiKey) { mutableStateOf(settings.bloomApiKey) }
    var apiHealthStatus by remember { mutableStateOf<String?>(null) }

    var showOptionalA11y by remember { mutableStateOf(false) }
    var showHyperOsGuide by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    var usagePollSlider by remember(settings.usagePollIntervalMs) {
        mutableFloatStateOf(settings.usagePollIntervalMs.toFloat())
    }
    var graceSlider by remember(settings.launcherGraceHoldMs) {
        mutableFloatStateOf(settings.launcherGraceHoldMs / 1000f)
    }
    var pauseTimeoutSlider by remember(settings.pausedMediaTimeoutSec) {
        mutableFloatStateOf(settings.pausedMediaTimeoutSec.toFloat())
    }

    val diagnosticsText = remember(diagnostics, usageGranted, a11yConnected, nlsConnected) {
        buildString {
            appendLine("sdkMode: ${diagnostics.sdkMode}")
            appendLine("connectionStatus: ${diagnostics.connectionStatus}")
            appendLine("authState: ${diagnostics.authState}")
            appendLine("lastClientResult: ${diagnostics.lastClientResult}")
            appendLine("detector: ${diagnostics.activeDetectorSource}")
            appendLine("mediaSessions: ${diagnostics.activeMediaSessionCount}")
            appendLine("perms: usage=$usageGranted nls=$nlsConnected a11y=$a11yConnected")
            appendLine("bloom-api: ${diagnostics.lastApiStatus}")
            appendLine("teardown: ${diagnostics.lastTeardownEvent}")
            appendLine("lg (${diagnostics.lastLargeImage.length}): ${diagnostics.lastLargeImage.ifEmpty { "-" }}")
            appendLine("sm (${diagnostics.lastSmallImage.length}): ${diagnostics.lastSmallImage.ifEmpty { "-" }}")
            if (diagnostics.lastNativeError.isNotBlank()) {
                append("error: ${diagnostics.lastNativeError}")
            }
        }.trimEnd()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BloomHeader(connectionState = connectionState, subtitle = "Connection, detection & appearance")
        }

        // 1. Appearance (Dynamic Material You / Dark Graphite / AMOLED / Light)
        item {
            BloomSectionCard {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ThemeMode.entries) { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                            shape = CircleShape,
                        )
                    }
                }
            }
        }

        // 2. Discord Connection
        item {
            BloomSectionCard {
                Text("Discord Connection", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.connectionMode == mode,
                            onClick = { onSetConnectionMode(mode) },
                            label = { Text(mode.label) },
                            shape = CircleShape,
                        )
                    }
                }

                if (settings.connectionMode == ConnectionMode.DIRECT_RPC) {
                    Text(
                        text = "Direct RPC needs no login — sends directly through Discord Social SDK.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val signedIn = settings.oauthAccessToken.isNotBlank() || diagnostics.authState == "signed_in"
                    Text(
                        text = "OAuth2 status: ${if (signedIn) "Signed in" else diagnostics.authState}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (signedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (!DiscordBridge.isLibraryLoaded) {
                                    Toast.makeText(context, "Native SDK not loaded", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                scope.launch(Dispatchers.IO) {
                                    DiscordBridge.nativeStartOAuth(settings.discordAppId)
                                }
                                Toast.makeText(context, "Opening Discord OAuth2…", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                        ) {
                            Text(if (signedIn) "Re-authorize" else "Sign in")
                        }
                        if (signedIn) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        if (DiscordBridge.isLibraryLoaded) {
                                            DiscordBridge.nativeSignOut(settings.discordAppId, settings.oauthAccessToken)
                                        }
                                        onClearOAuthTokens()
                                    }
                                },
                                shape = CircleShape,
                            ) {
                                Text("Sign out")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = appIdText,
                    onValueChange = { appIdText = it.filter(Char::isDigit) },
                    label = { Text("Discord Application ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                val resultText = withContext(Dispatchers.IO) {
                                    if (!DiscordBridge.isLibraryLoaded) {
                                        "Error: native library not loaded"
                                    } else {
                                        DiscordBridge.nativeForceTestPresence(
                                            appId = settings.discordAppId,
                                            name = "Bloom",
                                            details = "Testing Rich Presence",
                                            state = "Direct RPC OK",
                                            largeImage = iconUrl,
                                        )
                                        DiscordBridge.nativeGetLastResultText()
                                    }
                                }
                                testPresenceStatus = resultText
                            }
                        },
                        shape = CircleShape,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Send Test")
                    }
                }
                testPresenceStatus?.let { MonospaceInfoBox(it) }
            }
        }

        // 3. Readiness & Detection
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Readiness",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReadinessTile(
                        label = "Usage Access",
                        ready = usageGranted,
                        icon = Icons.Rounded.QueryStats,
                        modifier = Modifier.weight(1f),
                        onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    )
                    ReadinessTile(
                        label = "Notifications",
                        ready = nlsConnected,
                        icon = Icons.Rounded.NotificationsActive,
                        modifier = Modifier.weight(1f),
                        onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    )
                }

                // Optional Accessibility Boost
                BloomSectionCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showOptionalA11y = !showOptionalA11y },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Accessibility Service", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (a11yConnected) "Active • Instant Boost" else "Optional — Instant Boost (<100 ms)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(if (showOptionalA11y) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(visible = showOptionalA11y) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Not required — Usage Access is primary. Enable only for <100 ms switches.\n1. App Info → ⋮ → Allow restricted settings\n2. Return → Enable Bloom Foreground Detector",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    }
                }

                // Detection Tuning
                BloomSectionCard {
                    Text("Usage polling: ${usagePollSlider.toInt()} ms", style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = usagePollSlider,
                        onValueChange = { usagePollSlider = it },
                        valueRange = 500f..3000f,
                        steps = 4,
                        onValueChangeFinished = { onSetUsagePollMs(usagePollSlider.toLong()) },
                    )
                    Text("Launcher grace hold: ${"%.1f".format(graceSlider)} s", style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = graceSlider,
                        onValueChange = { graceSlider = it },
                        valueRange = 1f..5f,
                        steps = 3,
                        onValueChangeFinished = { onSetLauncherGraceMs((graceSlider * 1000).toLong()) },
                    )
                }

                // HyperOS 3 Checklist
                BloomSectionCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showHyperOsGuide = !showHyperOsGuide },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text("HyperOS 3 Checklist", style = MaterialTheme.typography.bodyLarge)
                        }
                        Icon(if (showHyperOsGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(visible = showHyperOsGuide) {
                        Text(
                            text = "• Background Autostart → ON\n• Battery Saver → No restrictions\n• Lock Bloom in Recents\n• Pause app activity if unused → OFF",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 4. Presence Formatting
        item {
            BloomSectionCard {
                Text("Presence Formatting", style = MaterialTheme.typography.titleMedium)
                Text("Default Status Display Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                ToggleRow("Elapsed timestamps", "Shows active session timer", settings.showElapsedTimestamps, onSetShowElapsed)
                ToggleRow("Media progress bar", "Sends end timestamp when available", settings.showMediaProgressBar, onSetShowProgressBar)
                ToggleRow("App badge on media", "Player icon as small_image", settings.showAppBadgeOnMedia, onSetShowAppBadgeOnMedia)
                ToggleRow("Show paused media", "Keep visible briefly before clearing", settings.showPausedMedia, onSetShowPausedMedia)
                if (settings.showPausedMedia) {
                    Text("Pause clear timeout: ${pauseTimeoutSlider.toInt()} s", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = pauseTimeoutSlider,
                        onValueChange = { pauseTimeoutSlider = it },
                        valueRange = 30f..300f,
                        onValueChangeFinished = { onSetPausedMediaTimeoutSec(pauseTimeoutSlider.toInt()) },
                    )
                }
                ToggleRow("Media overrides Apps", "Active playback wins in Auto mode", settings.mediaOverridesApps, onSetMediaOverridesApps)
                ToggleRow("Pause on screen off", "Clears app presence when locked", settings.pauseOnScreenOff, onSetPauseOnScreenOff)
            }
        }

        // 5. bloom-api & Artwork
        item {
            BloomSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("bloom-api & Artwork", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text("Base URL") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("X-Bloom-Key (optional)") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                ToggleRow("Upload local bitmaps", "256px WebP upload for YouTube/local cover art", settings.uploadLocalBitmaps, onSetUploadLocalBitmaps)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        }

        // 6. About -> Diagnostics
        item {
            BloomSectionCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showDiagnostics = !showDiagnostics },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Column {
                            Text("About & Diagnostics", style = MaterialTheme.typography.bodyLarge)
                            Text("Bloom v${BuildConfig.VERSION_NAME} • arm64-v8a", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(if (showDiagnostics) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(visible = showDiagnostics) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }
        }
    }
}

@Composable
private fun MonospaceInfoBox(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
private fun ReadinessTile(
    label: String,
    ready: Boolean,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (ready) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (ready) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = if (ready) "Ready" else "Enable",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ready) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
