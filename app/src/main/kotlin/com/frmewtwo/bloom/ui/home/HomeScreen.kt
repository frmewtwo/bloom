package com.frmewtwo.bloom.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.data.db.RecentActivityEntity
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.engine.ActiveRpcState
import com.frmewtwo.bloom.ui.components.ActivityPreviewCard
import com.frmewtwo.bloom.ui.components.BloomHeader
import com.frmewtwo.bloom.ui.components.ConnectedModeSelector
import com.frmewtwo.bloom.ui.components.ExpressiveCard
import com.frmewtwo.bloom.ui.components.PresenceOverviewCard
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors

@Composable
fun HomeScreen(
    state: ActiveRpcState,
    usageGranted: Boolean,
    nlsConnected: Boolean,
    uploadYouTubeCoverArt: Boolean,
    artworkDynamicPalette: Boolean,
    recents: List<RecentActivityEntity>,
    onSelectMode: (RpcMode) -> Unit,
    onStopAll: () -> Unit,
    onSetUploadYouTubeCoverArt: (Boolean) -> Unit,
    onOpenCustomStudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onRecentClick: (RecentActivityEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sem = LocalBloomSemanticColors.current
    val hasRequiredPerm = when (state.mode) {
        RpcMode.MEDIA -> nlsConnected
        RpcMode.APPS -> usageGranted
        else -> true
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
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
                    text = "Current Activity",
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

        // Real backend health indicators (permissions only — never fabricated metrics)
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
                    ready = nlsConnected,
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

        // Real recent detected activities
        if (recents.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                        items(recents, key = { it.key }) { item ->
                            RecentItemCard(item = item, onClick = { onRecentClick(item) })
                        }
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
    val sem = LocalBloomSemanticColors.current
    Surface(
        color = if (ready) sem.connectedContainer.copy(alpha = 0.65f) else sem.warningContainer.copy(alpha = 0.55f),
        contentColor = if (ready) sem.connected else sem.warning,
        shape = CircleShape,
        border = BorderStroke(0.5.dp, if (ready) sem.connected.copy(alpha = 0.35f) else sem.warning.copy(alpha = 0.35f)),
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
