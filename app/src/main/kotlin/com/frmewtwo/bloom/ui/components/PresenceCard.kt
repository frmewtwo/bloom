package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.engine.ActiveRpcState
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

/**
 * Presence Overview card with living BloomMark, truthful state headings,
 * real Discord session metadata, and a shape-morphing Pause / Resume action.
 */
@Composable
fun PresenceOverviewCard(
    state: ActiveRpcState,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberBloomHaptics()
    val meta = rememberBloomStatusMeta(state.connectionState)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonRadius by animateDpAsState(
        targetValue = if (pressed && !reducedMotion) 12.dp else 24.dp,
        animationSpec = BloomMotion.dpSpring(),
        label = "presence_btn_radius",
    )
    val cardTint by animateColorAsState(
        targetValue = meta.container.copy(alpha = 0.24f),
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "presence_glow",
    )

    val supportingLine = when {
        state.connectionState == BloomPresence.Connecting -> "Binding to Discord RPC service…"
        state.mode != RpcMode.NONE && state.diagnostics.connectedPackage != "-" ->
            "${state.mode.label} mode • ${state.diagnostics.connectedPackage}"
        state.mode != RpcMode.NONE ->
            "${state.mode.label} mode • ${state.subtitle}"
        state.connectionState == BloomPresence.Paused -> "Presence cleared on Discord"
        state.connectionState == BloomPresence.Error -> state.diagnostics.lastError.ifBlank { "Tap to try reconnecting" }
        else -> "Pick Media, Apps, or Custom below"
    }

    ExpressiveCard(
        shape = BloomShapeTokens.FeatureCard,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ambientTint = cardTint,
        contentPadding = BloomSpacing.lg,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.md),
        ) {
            BloomMark(
                state = state.connectionState,
                pressed = pressed,
                reducedMotion = reducedMotion,
                color = meta.accent,
                modifier = Modifier.size(56.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AnimatedContent(
                    targetState = meta.headline,
                    transitionSpec = {
                        if (reducedMotion) fadeIn() togetherWith fadeOut()
                        else (fadeIn() + slideInVertically { it / 4 }) togetherWith
                            (fadeOut() + slideOutVertically { -it / 4 })
                    },
                    label = "presence_headline",
                ) { headline ->
                    Text(
                        text = headline,
                        style = BloomTypeTokens.Hero,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = supportingLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (state.connectionState == BloomPresence.Connecting) {
                LoadingIndicator(
                    color = meta.accent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        val isRunning = state.mode != RpcMode.NONE
        Button(
            onClick = {
                haptics.confirm()
                onPrimaryAction()
            },
            interactionSource = interactionSource,
            shape = RoundedCornerShape(buttonRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primary,
                contentColor = if (isRunning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isRunning) "Pause Presence" else "Resume Media",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
