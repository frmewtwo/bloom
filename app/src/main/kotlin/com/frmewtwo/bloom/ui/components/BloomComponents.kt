package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

/**
 * Refined Pixel-native header: animated BloomMark (26dp) + lowercase "bloom." wordmark
 * with muted accent period + compact tonal status pill on the trailing edge.
 */
@Composable
fun BloomHeader(
    connectionState: BloomPresence,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val reducedMotion = rememberReducedMotion()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BloomMark(
                state = connectionState,
                reducedMotion = reducedMotion,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                letterSpacing = (-0.5).sp,
                            ),
                        ) {
                            append("bloom")
                        }
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            append(".")
                        }
                    },
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        TonalStatusPill(state = connectionState)
    }
}

@Composable
fun TonalStatusPill(state: BloomPresence) {
    val targetBg = when (state) {
        BloomPresence.Connected -> MaterialTheme.colorScheme.primaryContainer
        BloomPresence.Connecting -> MaterialTheme.colorScheme.secondaryContainer
        BloomPresence.Paused -> MaterialTheme.colorScheme.surfaceContainerHigh
        BloomPresence.Idle -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetFg = when (state) {
        BloomPresence.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
        BloomPresence.Connecting -> MaterialTheme.colorScheme.onSecondaryContainer
        BloomPresence.Paused -> MaterialTheme.colorScheme.onSurfaceVariant
        BloomPresence.Idle -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
        label = "status_pill_bg",
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
        label = "status_pill_fg",
    )
    val label = when (state) {
        BloomPresence.Connected -> "Live"
        BloomPresence.Connecting -> "Connecting"
        BloomPresence.Paused -> "Paused"
        BloomPresence.Idle -> "Idle"
    }
    Surface(
        color = bg,
        contentColor = fg,
        shape = CircleShape,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

/**
 * Neutral surfaceContainer card with restrained 18dp corners and 16dp inner padding.
 */
@Composable
fun BloomSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
