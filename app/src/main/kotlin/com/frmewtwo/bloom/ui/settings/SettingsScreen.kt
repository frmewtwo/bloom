package com.frmewtwo.bloom.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Code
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.BuildConfig
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.prefs.BloomPreferences
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.TransportMode
import com.frmewtwo.bloom.discord.RoutingPresenceTransport
import com.frmewtwo.bloom.discord.StatusDisplayMode
import com.frmewtwo.bloom.engine.ActivityFormatter
import com.frmewtwo.bloom.engine.LiveDiagnostics
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.components.SegmentedSettingRow
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion
import com.frmewtwo.bloom.util.DeviceInfo
import kotlinx.coroutines.launch

/**
 * Clean 4-section M3 Expressive Settings screen:
 *  1. Connection (equal peer method selector + permissions + Xiaomi/POCO HyperOS checklist)
 *  2. Presence & Appearance
 *  3. Advanced & Diagnostics (dedicated sub-screen)
 *  4. About
 */
@Composable
fun SettingsScreen(
    connectionState: BloomPresence,
    settings: BloomSettings,
    usageGranted: Boolean,
    nlsGranted: Boolean,
    nlsConnected: Boolean,
    diagnostics: LiveDiagnostics,
    preferences: BloomPreferences,
    discordTransport: RoutingPresenceTransport,
    onOpenAppearance: () -> Unit,
    onOpenStreamingIdentity: () -> Unit,
    onOpenAdvancedDiagnostics: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onSetTransportMode: (TransportMode) -> Unit,
    onSetPrivacyMode: (Boolean) -> Unit,
    onSetInstantClear: (Boolean) -> Unit,
    onSetSourcePriorityOrder: (String) -> Unit,
    onSetDefaultStatusDisplay: (StatusDisplayMode) -> Unit,
    onSetShowElapsed: (Boolean) -> Unit,
    onSetShowProgressBar: (Boolean) -> Unit,
    onSetShowAppBadgeOnMedia: (Boolean) -> Unit,
    onSetShowPausedMedia: (Boolean) -> Unit,
    onSetPauseOnScreenOff: (Boolean) -> Unit,
    onSetUploadYouTubeCoverArt: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updatesOpen by remember { mutableStateOf(false) }
    if (updatesOpen) ReleaseUpdateDialog(onDismiss = { updatesOpen = false })

    val haptics = rememberBloomHaptics()
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current
    val isOAuthSignedIn by discordTransport.fallback.isSignedInFlow.collectAsState()
    val oauthStateLabel by discordTransport.fallback.authStateLabelFlow.collectAsState()
    val isXiaomiDevice = remember { DeviceInfo.isXiaomiHyperOsOrMiui() }
    val connectionRowCount = if (isXiaomiDevice) 4 else 3

    var showConnectionMethods by remember { mutableStateOf(false) }
    var showHyperOsGuide by remember { mutableStateOf(false) }
    var showFormatting by remember { mutableStateOf(false) }
    var showPrivacyInfo by remember { mutableStateOf(false) }

    val priorityOrder = remember(settings.sourcePriorityOrder) {
        ActivityFormatter.parsePriorityOrder(settings.sourcePriorityOrder)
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
                subtitle = "Connection, presence, appearance & about",
            )
        }

        // 1. Connection (equal peer selector + required permissions + HyperOS checklist)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Connection")
                SegmentedSettingRow(
                    index = 0,
                    count = connectionRowCount,
                    title = "Connection method",
                    subtitle = "${settings.transportMode.label} • ${
                        if (diagnostics.connectedPackage != "-") diagnostics.connectedPackage
                        else oauthStateLabel
                    }",
                    icon = Icons.Rounded.Link,
                    iconTint = if (diagnostics.isTransportOpen) sem.connected else MaterialTheme.colorScheme.primary,
                    iconContainer = if (diagnostics.isTransportOpen) sem.connectedContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    trailing = {
                        Icon(
                            if (showConnectionMethods) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { showConnectionMethods = !showConnectionMethods },
                    expanded = showConnectionMethods,
                    expandedContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TransportMode.entries.forEach { mode ->
                                val selected = settings.transportMode == mode
                                Surface(
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .selectable(
                                            selected = selected,
                                            onClick = {
                                                haptics.tick()
                                                onSetTransportMode(mode)
                                            },
                                            role = Role.RadioButton,
                                        ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        RadioButton(selected = selected, onClick = null)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                mode.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Discord OAuth2 account", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "$oauthStateLabel • PKCE S256 (Keystore)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isOAuthSignedIn) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            discordTransport.fallback.signOut(settings.discordAppId)
                                            Toast.makeText(context, "Disconnected Discord OAuth2", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = CircleShape,
                                ) { Text("Disconnect") }
                            } else {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val ok = discordTransport.fallback.startOAuthWithPkce(
                                                appId = settings.discordAppId,
                                                preferences = preferences,
                                                launchUrl = { url ->
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                        )
                                                        true
                                                    }.getOrDefault(false)
                                                },
                                            )
                                            if (!ok) {
                                                Toast.makeText(
                                                    context,
                                                    discordTransport.fallback.lastError.ifBlank { "Unable to open browser" },
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    },
                                    shape = CircleShape,
                                ) { Text("Connect") }
                            }
                        }
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = connectionRowCount,
                    title = "Usage Access",
                    subtitle = if (usageGranted) "Granted — primary app detector" else "Required for Apps mode",
                    icon = if (usageGranted) Icons.Rounded.CheckCircle else Icons.Rounded.QueryStats,
                    iconTint = if (usageGranted) sem.connected else sem.warning,
                    iconContainer = if (usageGranted) sem.connectedContainer else sem.warningContainer,
                    onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                )
                SegmentedSettingRow(
                    index = 2,
                    count = connectionRowCount,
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
                if (isXiaomiDevice) {
                    SegmentedSettingRow(
                        index = 3,
                        count = connectionRowCount,
                        title = "HyperOS checklist",
                        subtitle = "Keep background detection alive on Xiaomi / Redmi / POCO",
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
                        expanded = showHyperOsGuide,
                        expandedContent = {
                            Text(
                                text = "• Background Autostart → ON\n• Battery Saver → No restrictions\n• Lock Bloom in Recents\n• Pause app activity if unused → OFF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
        }

        // 2. Presence & Appearance
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Presence & Appearance")
                SegmentedSettingRow(
                    index = 0,
                    count = 6,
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
                SegmentedSettingRow(
                    index = 1,
                    count = 6,
                    title = "Streaming Identity",
                    subtitle = settings.spoofTarget.label,
                    icon = Icons.Rounded.Tune,
                    onClick = onOpenStreamingIdentity,
                )
                SegmentedSettingRow(
                    index = 2,
                    count = 6,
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
                    index = 3,
                    count = 6,
                    title = "Instant clear",
                    subtitle = "Clear immediately on pause or app exit",
                    icon = Icons.Rounded.Schedule,
                    iconTint = sem.info,
                    iconContainer = sem.infoContainer,
                    trailing = {
                        Switch(
                            checked = settings.instantClear,
                            onCheckedChange = {
                                haptics.tick()
                                onSetInstantClear(it)
                            },
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 4,
                    count = 6,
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
                SegmentedSettingRow(
                    index = 5,
                    count = 6,
                    title = "Presence & Media options",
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
                    expanded = showFormatting,
                    expandedContent = {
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
                        Text("Media timestamps", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(
                                com.frmewtwo.bloom.data.prefs.TimestampMode.ELAPSED,
                                com.frmewtwo.bloom.data.prefs.TimestampMode.REMAINING,
                                com.frmewtwo.bloom.data.prefs.TimestampMode.OFF,
                            )) { mode ->
                                FilterChip(
                                    selected = (settings.mediaTimestampMode ?: when {
                                        !settings.showElapsedTimestamps -> com.frmewtwo.bloom.data.prefs.TimestampMode.OFF
                                        else -> com.frmewtwo.bloom.data.prefs.TimestampMode.ELAPSED
                                    }) == mode,
                                    onClick = { scope.launch { preferences.setMediaTimestampMode(mode) } },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                        ToggleRow("App badge on media", "Player icon as small_image", settings.showAppBadgeOnMedia, onSetShowAppBadgeOnMedia)
                        ToggleRow("Show paused media", "Keep visible briefly before clearing", settings.showPausedMedia, onSetShowPausedMedia)
                        ToggleRow("Pause on screen off", "Clears app presence while locked", settings.pauseOnScreenOff, onSetPauseOnScreenOff)
                        Text("Quick Settings Tile Default", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    },
                )
            }
        }

        // 3. Advanced & Diagnostics (dedicated sub-screen)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSettingRow(
                    index = 0,
                    count = 1,
                    title = "Advanced & Diagnostics",
                    subtitle = "App ID, RPC test, bloom-api, Accessibility, timing & logs",
                    icon = Icons.Rounded.BugReport,
                    iconTint = if (diagnostics.lastError.isNotBlank()) sem.mutedError else sem.info,
                    iconContainer = if (diagnostics.lastError.isNotBlank()) sem.mutedErrorContainer else sem.infoContainer,
                    onClick = onOpenAdvancedDiagnostics,
                )
            }
        }

        // 4. About
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("About")
                SegmentedSettingRow(
                    index = 0,
                    count = 5,
                    title = "Bloom v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    subtitle = "Direct AIDL & Discord OAuth2 • Material 3 Expressive",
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
                    count = 5,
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
                    count = 5,
                    title = "Check for updates",
                    subtitle = "Compare this version with the latest GitHub release",
                    icon = Icons.Rounded.NewReleases,
                    onClick = { updatesOpen = true },
                )
                SegmentedSettingRow(
                    index = 3,
                    count = 5,
                    title = "Privacy & license",
                    subtitle = "Local detection • GPL-3.0 • Zero analytics",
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
                    expanded = showPrivacyInfo,
                    expandedContent = {
                        Text(
                            text = "Privacy: App and media detection run locally on your device. Presence uses Direct AIDL IPC or PKCE OAuth2 stored with Android Keystore AES-256-GCM. No ads or analytics.\n\nLicense: GNU General Public License v3.0 (GPL-3.0).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 4,
                    count = 5,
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

private const val ReleasePage = "https://github.com/frmewtwo/bloom/releases"
private val releaseHttpClient by lazy { okhttp3.OkHttpClient() }

@Composable
private fun ReleaseUpdateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var request by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("Checking GitHub…") }
    var releaseUrl by remember { mutableStateOf(ReleasePage) }
    var apkUrl by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    androidx.compose.runtime.LaunchedEffect(request) {
        loading = true
        status = "Checking GitHub…"
        val cached = context.getSharedPreferences("release_check", android.content.Context.MODE_PRIVATE)
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val cacheAge = System.currentTimeMillis() - cached.getLong("checked", 0L)
                val stored = cached.getString("release", null)
                val raw = if (request == 0 && stored != null && cacheAge in 0 until 86_400_000L) stored else {
                    val query = okhttp3.Request.Builder()
                        .url("https://api.github.com/repos/frmewtwo/bloom/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    releaseHttpClient.newCall(query).execute().use { response ->
                        check(response.isSuccessful) { "GitHub returned HTTP ${response.code}" }
                        response.body?.string() ?: error("Empty release response")
                    }.also {
                        org.json.JSONObject(it)
                        cached.edit().putString("release", it).putLong("checked", System.currentTimeMillis()).apply()
                    }
                }
                org.json.JSONObject(raw)
            }
        }
        result.onSuccess { release ->
            val tag = release.optString("tag_name")
            val comparison = compareReleaseVersion(tag, BuildConfig.VERSION_NAME)
            val headline = when {
                comparison == null -> "Latest release $tag"
                comparison > 0 -> "Update available · $tag"
                else -> "You’re up to date · $tag"
            }
            val notes = release.optString("body").lineSequence().filter { it.isNotBlank() }
                .take(5).joinToString("\n").take(480)
            status = listOf(headline, notes).filter { it.isNotBlank() }.joinToString("\n\n")
            releaseUrl = release.optString("html_url").takeIf { it.startsWith("$ReleasePage/tag/") } ?: ReleasePage
            val assets = release.optJSONArray("assets")
            apkUrl = (0 until (assets?.length() ?: 0)).firstNotNullOfOrNull { index ->
                assets?.optJSONObject(index)?.optString("browser_download_url")
                    ?.takeIf { it.startsWith("$ReleasePage/download/") && it.endsWith(".apk", ignoreCase = true) }
            }
        }.onFailure { status = it.message ?: "Couldn’t check for updates" }
        loading = false
    }

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Unable to open browser", Toast.LENGTH_SHORT).show() }
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bloom updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status)
                androidx.compose.material3.TextButton(onClick = { request++ }, enabled = !loading) { Text("Refresh") }
                apkUrl?.let { url ->
                    androidx.compose.material3.TextButton(onClick = { open(url) }) { Text("Download APK") }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { open(releaseUrl) }) { Text("Open release") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun compareReleaseVersion(tag: String, installed: String): Int? {
    fun components(value: String): List<Int>? = value.trim().removePrefix("v")
        .substringBefore('+').substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }

    val latest = components(tag) ?: return null
    val current = components(installed) ?: return null
    repeat(maxOf(latest.size, current.size)) { index ->
        val order = (latest.getOrNull(index) ?: 0).compareTo(current.getOrNull(index) ?: 0)
        if (order != 0) return order
    }
    val latestPrerelease = tag.substringBefore('+').contains('-')
    val currentPrerelease = installed.substringBefore('+').contains('-')
    return currentPrerelease.compareTo(latestPrerelease)
}
