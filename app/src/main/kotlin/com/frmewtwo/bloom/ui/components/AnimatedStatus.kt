package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

data class BloomStatusMeta(
    val label: String,
    val headline: String,
    val accent: Color,
    val container: Color,
)

@Composable
fun rememberBloomStatusMeta(state: BloomPresence): BloomStatusMeta {
    val cs = MaterialTheme.colorScheme
    val sem = LocalBloomSemanticColors.current
    return when (state) {
        BloomPresence.Connected -> BloomStatusMeta(
            label = "Connected",
            headline = "All connected.",
            accent = sem.connected,
            container = sem.connectedContainer,
        )
        BloomPresence.Connecting -> BloomStatusMeta(
            label = "Connecting",
            headline = "Finding your presence.",
            accent = cs.primary,
            container = cs.primaryContainer.copy(alpha = 0.72f),
        )
        BloomPresence.Paused -> BloomStatusMeta(
            label = "Paused",
            headline = "Taking a break.",
            accent = sem.warning,
            container = sem.warningContainer,
        )
        BloomPresence.Idle -> BloomStatusMeta(
            label = "Ready",
            headline = "Ready to connect.",
            accent = cs.primary,
            container = cs.surfaceContainerHigh,
        )
        BloomPresence.Disconnected -> BloomStatusMeta(
            label = "Disconnected",
            headline = "Connection interrupted.",
            accent = sem.warning,
            container = sem.warningContainer.copy(alpha = 0.85f),
        )
        BloomPresence.Error -> BloomStatusMeta(
            label = "Error",
            headline = "Connection interrupted.",
            accent = sem.mutedError,
            container = sem.mutedErrorContainer,
        )
    }
}

@Composable
fun AnimatedStatusPill(
    state: BloomPresence,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val meta = rememberBloomStatusMeta(state)
    val bg by animateColorAsState(meta.container, BloomMotion.colorSpec(reducedMotion), label = "status_bg")
    val fg by animateColorAsState(meta.accent, BloomMotion.colorSpec(reducedMotion), label = "status_fg")

    Surface(
        color = bg,
        contentColor = fg,
        shape = CircleShape,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BloomMark(
                state = state,
                reducedMotion = reducedMotion,
                color = fg,
                modifier = Modifier.size(13.dp),
            )
            AnimatedContent(
                targetState = meta.label,
                transitionSpec = {
                    if (reducedMotion) BloomMotion.noEnter togetherWith BloomMotion.noExit
                    else (fadeIn(BloomMotion.alphaSpec(false)) + slideInVertically(BloomMotion.intOffsetSpring(false)) { it / 3 }) togetherWith
                        (fadeOut(BloomMotion.alphaSpec(false)) + slideOutVertically(BloomMotion.intOffsetSpring(false)) { -it / 3 })
                },
                label = "status_label",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = fg,
                )
            }
        }
    }
}
