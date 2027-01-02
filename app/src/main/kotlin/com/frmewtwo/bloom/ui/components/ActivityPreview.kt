package com.frmewtwo.bloom.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.data.prefs.SpoofTarget
import com.frmewtwo.bloom.engine.ActiveRpcState
import com.frmewtwo.bloom.ui.animation.rememberArtworkAccentColor
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/**
 * Dedicated Current Activity showcase separate from the Presence Overview card.
 * Harmonizes a subtle container glow from artwork off-thread via AndroidX Palette,
 * renders LinearWavyProgressIndicator for timed media, and displays a purpose-built
 * botanical empty state when idle (NEVER "Playing — Idle").
 */
@Composable
fun ActivityPreviewCard(
    state: ActiveRpcState,
    artworkDynamicPalette: Boolean,
    hasRequiredPermission: Boolean,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current
    val fallbackAccent = if (state.mode == RpcMode.MEDIA) sem.media else MaterialTheme.colorScheme.primary
    val extractedAccent = rememberArtworkAccentColor(
        imageUrl = if (state.hasLiveActivity) state.largeImageUrl else "",
        enabled = artworkDynamicPalette,
        fallback = fallbackAccent,
    )
    val accent by animateColorAsState(
        targetValue = extractedAccent,
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "activity_accent",
    )
    val ambientGlow by animateColorAsState(
        targetValue = if (state.hasLiveActivity) accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "activity_glow",
    )

    var nowEpochSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(state.hasLiveActivity, state.startEpochSec, state.endEpochSec, state.isPlaybackActive) {
        while (state.hasLiveActivity && state.startEpochSec > 0L && state.isPlaybackActive) {
            nowEpochSec = System.currentTimeMillis() / 1000L
            delay(1_000L)
        }
    }

    ExpressiveCard(
        shape = BloomShapeTokens.FeatureCard,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ambientTint = ambientGlow,
        contentPadding = BloomSpacing.lg,
        modifier = modifier,
    ) {
        if (!state.hasLiveActivity) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = BloomSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
            ) {
                BloomEmptyIllustration(state = state.connectionState)
                Text(
                    text = when {
                        state.mode == RpcMode.MEDIA && !hasRequiredPermission -> "Notification Access needed"
                        state.mode == RpcMode.APPS && !hasRequiredPermission -> "Usage Access needed"
                        state.mode == RpcMode.MEDIA -> "Waiting for playback"
                        state.mode == RpcMode.APPS -> "Open any app to share"
                        state.mode == RpcMode.CUSTOM -> "Preparing custom status"
                        else -> "Nothing playing right now"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        !hasRequiredPermission && state.mode != RpcMode.NONE ->
                            "Grant permission in Settings to start detecting activity."
                        state.mode == RpcMode.MEDIA ->
                            "Play music or video and Bloom will pick it up automatically."
                        state.mode == RpcMode.APPS ->
                            "Switch to a game or app and it will appear here."
                        else ->
                            "Choose a mode below to share what you're up to."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = accent.copy(alpha = 0.16f),
                    contentColor = accent,
                    shape = CircleShape,
                ) {
                    Text(
                        text = when {
                            state.streamingIdentity != SpoofTarget.NONE && state.subtitle == "Browsing catalog" -> "Browsing"
                            state.streamingIdentity != SpoofTarget.NONE && state.subtitle == "Buffering" -> "Buffering"
                            state.streamingIdentity != SpoofTarget.NONE && state.subtitle == "Privacy mode" -> state.verb.label
                            !state.isPlaybackActive && state.mode == RpcMode.MEDIA -> "Paused"
                            else -> state.verb.label
                        },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (state.sourceLabel.isNotBlank()) {
                    Text(
                        text = state.sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.md),
            ) {
                Box(modifier = Modifier.size(72.dp)) {
                    AnimatedContent(
                        targetState = state.largeImageUrl,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "artwork_fade",
                    ) { imgUrl ->
                        if (imgUrl.isNotBlank()) {
                            AsyncImage(
                                model = imgUrl,
                                contentDescription = state.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(BloomShapeTokens.Artwork),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(BloomShapeTokens.Artwork)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                BloomEmptyIllustration(
                                    state = state.connectionState,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        }
                    }

                    if (state.smallImageUrl.isNotBlank()) {
                        AsyncImage(
                            model = state.smallImageUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    AnimatedContent(
                        targetState = state.title,
                        transitionSpec = {
                            if (reducedMotion) fadeIn() togetherWith fadeOut()
                            else (fadeIn() + slideInVertically { it / 3 }) togetherWith
                                (fadeOut() + slideOutVertically { -it / 3 })
                        },
                        label = "activity_title",
                    ) { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AnimatedContent(
                        targetState = state.subtitle,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "activity_subtitle",
                    ) { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (state.startEpochSec > 0L) {
                val hasDuration = state.endEpochSec > state.startEpochSec
                val elapsed = (nowEpochSec - state.startEpochSec).coerceAtLeast(0L)
                if (hasDuration) {
                    val total = (state.endEpochSec - state.startEpochSec).coerceAtLeast(1L)
                    val progress = (elapsed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearWavyProgressIndicator(
                            progress = { progress },
                            color = accent,
                            trackColor = accent.copy(alpha = 0.20f),
                            amplitude = { if (state.isPlaybackActive && !reducedMotion) 1f else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = formatClock(elapsed.coerceAtMost(total)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatClock(total),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "${formatClock(elapsed)} elapsed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatClock(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val rem = s % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, rem) else "%d:%02d".format(m, rem)
}
