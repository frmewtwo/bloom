package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

/**
 * Connected expressive 3-way Detection Mode selector (Media / Apps / Custom).
 * Uses stable equal-width slots (zero per-frame weight relayout) with smooth corner morphing,
 * GPU-composited scale, and critically damped tonal fill transitions.
 */
@Composable
fun ConnectedModeSelector(
    activeMode: RpcMode,
    onToggleMode: (RpcMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberBloomHaptics()
    val sem = LocalBloomSemanticColors.current

    val items = listOf(
        Triple(RpcMode.MEDIA, "Media", Icons.Rounded.GraphicEq),
        Triple(RpcMode.APPS, "Apps", Icons.Rounded.SportsEsports),
        Triple(RpcMode.CUSTOM, "Custom", Icons.Rounded.Edit),
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, (mode, label, icon) ->
            val selected = mode == activeMode
            val cornerStart by animateDpAsState(
                targetValue = when {
                    selected -> 26.dp
                    idx == 0 -> 20.dp
                    else -> 8.dp
                },
                animationSpec = BloomMotion.dpSpring(reducedMotion),
                label = "mode_cs_${mode.name}",
            )
            val cornerEnd by animateDpAsState(
                targetValue = when {
                    selected -> 26.dp
                    idx == items.lastIndex -> 20.dp
                    else -> 8.dp
                },
                animationSpec = BloomMotion.dpSpring(reducedMotion),
                label = "mode_ce_${mode.name}",
            )
            val selectedContainer = when (mode) {
                RpcMode.MEDIA -> sem.mediaContainer
                RpcMode.APPS -> sem.connectedContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            }
            val selectedContent = when (mode) {
                RpcMode.MEDIA -> sem.media
                RpcMode.APPS -> sem.connected
                else -> MaterialTheme.colorScheme.primary
            }
            val bg by animateColorAsState(
                targetValue = if (selected) selectedContainer else MaterialTheme.colorScheme.surfaceContainer,
                animationSpec = BloomMotion.colorSpec(reducedMotion),
                label = "mode_bg_${mode.name}",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) selectedContent else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = BloomMotion.colorSpec(reducedMotion),
                label = "mode_fg_${mode.name}",
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 0.96f,
                animationSpec = BloomMotion.standardSpatialSpring(reducedMotion),
                label = "mode_scale_${mode.name}",
            )
            val shape = RoundedCornerShape(
                topStart = cornerStart,
                bottomStart = cornerStart,
                topEnd = cornerEnd,
                bottomEnd = cornerEnd,
            )

            Surface(
                color = bg,
                contentColor = fg,
                shape = shape,
                border = BorderStroke(
                    width = if (selected) 1.dp else 0.5.dp,
                    color = if (selected) selectedContent.copy(alpha = 0.45f) else sem.subtleBorder,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(shape)
                    .clickable {
                        haptics.tick()
                        onToggleMode(mode)
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
