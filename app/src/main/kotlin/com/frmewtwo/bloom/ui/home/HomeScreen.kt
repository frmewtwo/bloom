package com.frmewtwo.bloom.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.data.db.RecentActivityEntity
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.engine.ActiveRpcState
import com.frmewtwo.bloom.engine.LocalActivityStats
import com.frmewtwo.bloom.ui.components.ActivityPreviewCard
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.ConnectedModeSelector
import com.frmewtwo.bloom.ui.components.ExpressiveCard
import com.frmewtwo.bloom.ui.components.PresenceOverviewCard
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

@Composable
fun HomeScreen(
    state: ActiveRpcState,
    usageGranted: Boolean,
    nlsGranted: Boolean,
    privacyMode: Boolean,
    uploadYouTubeCoverArt: Boolean,
    artworkDynamicPalette: Boolean,
    recents: List<RecentActivityEntity>,
    onSelectMode: (RpcMode) -> Unit,
    onStopAll: () -> Unit,
    onTogglePrivacyMode: (Boolean) -> Unit,
    onSetUploadYouTubeCoverArt: (Boolean) -> Unit,
    onOpenCustomStudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onRecentClick: (RecentActivityEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberBloomHaptics()
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current
    var showStatsSheet by remember { mutableStateOf(false) }

    val hasRequiredPerm = when (state.mode) {
        RpcMode.MEDIA -> nlsGranted
        RpcMode.APPS -> usageGranted
        else -> true
    }

    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val stats = remember(recents) {
        LocalActivityStats.compute(recents) { pkg ->
            if (pkg == "custom" || pkg == context.packageName) "Custom"
            else runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg.substringAfterLast('.'))
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .animateContentSize(animationSpec = if (reducedMotion) snap() else BloomMotion.bouncySpatialSpring()),
        contentPadding = PaddingValues(
            start = BloomSpacing.ScreenHorizontal,
            end = BloomSpacing.ScreenHorizontal,
            top = statusBarTop + BloomSpacing.sm,
            bottom = navBarBottom + BloomSpacing.NavBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.md),
    ) {
        // Header: lowercase `bloom.` wordmark + truthful status pill + profile control
        item {
            BloomHeader(
                connectionState = state.connectionState,
                onProfileClick = onOpenSettings,
            )
        }

        // Presence Overview card (living BloomMark + truthful state headings + morphing Pause/Resume)
        item {
            PresenceOverviewCard(
                state = state,
                onPrimaryAction = {
                    if (state.mode != RpcMode.NONE) onStopAll() else onSelectMode(RpcMode.MEDIA)
                },
            )
        }

        // Quick Profiles: one-tap switching across Media / Apps / Custom / Privacy / Paused
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Profiles",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = state.mode == RpcMode.MEDIA && !privacyMode,
                            onClick = {
                                haptics.tick()
                                onTogglePrivacyMode(false)
                                onSelectMode(RpcMode.MEDIA)
                            },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Media") },
                            shape = CircleShape,
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.mode == RpcMode.APPS && !privacyMode,
                            onClick = {
                                haptics.tick()
                                onTogglePrivacyMode(false)
                                onSelectMode(RpcMode.APPS)
                            },
                            leadingIcon = { Icon(Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Apps") },
                            shape = CircleShape,
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.mode == RpcMode.CUSTOM && !privacyMode,
                            onClick = {
                                haptics.tick()
                                onTogglePrivacyMode(false)
                                onSelectMode(RpcMode.CUSTOM)
                            },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Custom") },
                            shape = CircleShape,
                        )
                    }
                    item {
                        FilterChip(
                            selected = privacyMode,
                            onClick = {
                                haptics.tick()
                                onTogglePrivacyMode(!privacyMode)
                            },
                            leadingIcon = { Icon(Icons.Rounded.PrivacyTip, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Privacy") },
                            shape = CircleShape,
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.mode == RpcMode.NONE,
                            onClick = {
                                haptics.tick()
                                onStopAll()
                            },
                            leadingIcon = { Icon(Icons.Rounded.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Paused") },
                            shape = CircleShape,
                        )
                    }
                }
            }
        }

        // Detection Mode: Connected expressive 3-way selector (Media / Apps / Custom — NO Auto)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Detection Mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (state.mode == RpcMode.NONE) "Tap to start" else "${state.mode.label} active",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.mode == RpcMode.NONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    )
                }
                ConnectedModeSelector(
                    activeMode = state.mode,
                    onToggleMode = { target ->
                        if (state.mode == target) onStopAll() else onSelectMode(target)
                    },
                )
            }
        }

        // Dedicated Current Activity section (separate from connection card)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                Text(
                    text = if (privacyMode) "Current Activity · Privacy ON" else "Current Activity",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                ActivityPreviewCard(
                    state = state,
                    artworkDynamicPalette = artworkDynamicPalette,
                    hasRequiredPermission = hasRequiredPerm,
                )
            }
        }

        // Media cover art upload toggle surfaced directly when Media mode is active
        if (state.mode == RpcMode.MEDIA) {
            item {
                ExpressiveCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = BloomSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("Upload YouTube / local cover art", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Music uses iTunes & Deezer first. Video thumbnails upload to bloom-api (256px JPEG, 24h TTL).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uploadYouTubeCoverArt,
                            onCheckedChange = onSetUploadYouTubeCoverArt,
                        )
                    }
                }
            }
        }

        // Real backend health indicators (permissions only — driven by real OS grant state)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
            ) {
                HealthMiniChip(
                    label = "Usage Access",
                    ready = usageGranted,
                    icon = Icons.Rounded.QueryStats,
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                )
                HealthMiniChip(
                    label = "Notifications",
                    ready = nlsGranted,
                    icon = Icons.Rounded.NotificationsActive,
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Custom RPC Studio entry card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = BloomShapeTokens.StandardCard,
                border = BorderStroke(0.5.dp, sem.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(BloomShapeTokens.StandardCard)
                    .clickable(onClick = onOpenCustomStudio),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = BloomSpacing.md, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            shape = BloomShapeTokens.IconTile,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Custom RPC Studio", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Artwork, buttons, timestamps & presets",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Real recent detected activities + Local Activity Stats entry
        if (recents.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { showStatsSheet = true }) {
                            Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Stats", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                        items(recents.take(12), key = { it.key }) { item ->
                            RecentItemCard(item = item, onClick = { onRecentClick(item) })
                        }
                    }
                }
            }
        }
    }

    if (showStatsSheet) {
        LocalStatsBottomSheet(
            stats = stats,
            onDismiss = { showStatsSheet = false },
        )
    }
}

@Composable
private fun LocalStatsBottomSheet(
    stats: LocalActivityStats,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BloomSpacing.lg)
                .navigationBarsPadding()
                .padding(bottom = BloomSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
        ) {
            Text("Local Activity Stats", style = MaterialTheme.typography.headlineSmall)
            Text(
                "100% on-device from Room history · Zero cloud analytics",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = BloomShapeTokens.StandardCard,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(BloomSpacing.md)) {
                        Text("${stats.totalSessions}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Recent entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = BloomShapeTokens.StandardCard,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(BloomSpacing.md)) {
                        Text("${stats.uniqueApps}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Unique apps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (stats.verbCounts.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(stats.verbCounts.entries.toList(), key = { it.key }) { (verb, count) ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                        ) {
                            Text(
                                text = "$verb · $count",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Text("Top Apps", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            stats.topApps.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(row.lastVerb, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = "${row.count}×",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthMiniChip(
    label: String,
    ready: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current
    val bgColor by animateColorAsState(
        targetValue = if (ready) sem.connectedContainer.copy(alpha = 0.65f) else sem.warningContainer.copy(alpha = 0.55f),
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "health_bg_$label",
    )
    val fgColor by animateColorAsState(
        targetValue = if (ready) sem.connected else sem.warning,
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "health_fg_$label",
    )
    Surface(
        color = bgColor,
        contentColor = fgColor,
        shape = CircleShape,
        border = BorderStroke(0.5.dp, fgColor.copy(alpha = 0.35f)),
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentItemCard(
    item: RecentActivityEntity,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = BloomShapeTokens.StandardCard,
        border = BorderStroke(0.5.dp, LocalBloomSemanticColors.current.subtleBorder),
        modifier = Modifier
            .width(156.dp)
            .clip(BloomShapeTokens.StandardCard)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(BloomSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.verb,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

