package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

@Composable
fun SegmentedSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun SegmentedSettingRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    iconContainer: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    trailing: (@Composable () -> Unit)? = {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    },
    onClick: (() -> Unit)? = null,
    expanded: Boolean = false,
    expandedContent: (@Composable () -> Unit)? = null,
) {
    val reducedMotion = rememberReducedMotion()
    val shape = BloomShapeTokens.segmentedItemShape(index, count)
    val showExpanded = expandedContent != null && (expanded || onClick == null)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape,
        border = BorderStroke(0.5.dp, LocalBloomSemanticColors.current.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = BloomMotion.standardSpatialSpring(reducedMotion)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BloomSpacing.md, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
            ) {
                if (icon != null) {
                    Surface(
                        color = iconContainer,
                        contentColor = iconTint,
                        shape = BloomShapeTokens.IconTile,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                }
            }
            AnimatedVisibility(
                visible = showExpanded,
                enter = if (reducedMotion) BloomMotion.noEnter else {
                    expandVertically(
                        animationSpec = BloomMotion.intSizeSpring(false),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(animationSpec = BloomMotion.alphaSpec(false))
                },
                exit = if (reducedMotion) BloomMotion.noExit else {
                    shrinkVertically(
                        animationSpec = BloomMotion.intSizeSpring(false),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(animationSpec = BloomMotion.alphaSpec(false))
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = BloomSpacing.md, end = BloomSpacing.md, bottom = BloomSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
                ) {
                    expandedContent?.invoke()
                }
            }
        }
    }
}
