package com.frmewtwo.bloom.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frmewtwo.bloom.data.prefs.BloomPreferences
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.RpcMode
import com.frmewtwo.bloom.data.prefs.SpoofTarget
import com.frmewtwo.bloom.data.prefs.TransportMode
import com.frmewtwo.bloom.engine.ActiveRpcState
import com.frmewtwo.bloom.ui.components.ExpressiveCard
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.components.SegmentedSettingRow
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StreamingIdentityScreen(
    settings: BloomSettings,
    state: ActiveRpcState,
    preferences: BloomPreferences,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val identity = settings.spoofTarget
    val enabled = identity != SpoofTarget.NONE
    var lastIdentity by rememberSaveable { mutableStateOf(if (enabled) identity else SpoofTarget.NETFLIX) }
    LaunchedEffect(identity) {
        if (identity != SpoofTarget.NONE) lastIdentity = identity
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BloomSpacing.lg,
            end = BloomSpacing.lg,
            top = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding() + BloomSpacing.sm,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BloomSpacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.md),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Streaming Identity", style = BloomTypeTokens.ScreenTitle)
            }
        }
        item {
            SegmentedSettingRow(
                index = 0,
                count = 1,
                title = identity.label,
                subtitle = when {
                    settings.transportMode == TransportMode.FALLBACK_ONLY ->
                        "Choose Auto or Direct AIDL in Connection to publish a streaming identity"
                    enabled -> "Used in Media mode"
                    else -> "Default identity"
                },
                trailing = {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            scope.launch { preferences.setSpoofTarget(if (checked) lastIdentity else SpoofTarget.NONE) }
                        },
                        modifier = Modifier.semantics { contentDescription = "Enable streaming identity" },
                    )
                },
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
            ) {
                listOf(SpoofTarget.NETFLIX, SpoofTarget.CRUNCHYROLL).forEach { target ->
                    val selected = identity == target
                    val accent = if (target == SpoofTarget.NETFLIX) Color(0xFFE50914) else Color(0xFFF47521)
                    val scheme = MaterialTheme.colorScheme
                    val shape = BloomShapeTokens.StandardCard
                    Surface(
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 84.dp)
                            .clip(shape)
                            .selectable(selected, role = Role.RadioButton) {
                                scope.launch { preferences.setSpoofTarget(target) }
                            },
                        shape = shape,
                        color = if (selected) lerp(scheme.surfaceContainerHigh, accent, 0.23f)
                            else scheme.surfaceContainer,
                        contentColor = scheme.onSurface,
                    ) {
                        Column(
                            modifier = Modifier.padding(BloomSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
                        ) {
                            Text(target.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "App ID ${target.appId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Options")
                val options: List<Triple<String, Boolean, suspend (Boolean) -> Unit>> = listOf(
                    Triple("Show cover artwork", settings.spoofShowArtwork, preferences::setSpoofShowArtwork),
                    Triple("Show browsing status", settings.spoofShowBrowsing, preferences::setSpoofShowBrowsing),
                    Triple("Show when paused", settings.spoofShowPaused, preferences::setSpoofShowPaused),
                    Triple("Show timestamps", settings.spoofShowTimestamps, preferences::setSpoofShowTimestamps),
                    Triple("Privacy mode", settings.spoofPrivacyMode, preferences::setSpoofPrivacyMode),
                )
                options.forEachIndexed { index, (label, checked, update) ->
                    SegmentedSettingRow(
                        index = index,
                        count = options.size,
                        title = label,
                        trailing = {
                            Switch(
                                checked = checked,
                                onCheckedChange = { scope.launch { update(it) } },
                                modifier = Modifier.semantics { contentDescription = label },
                            )
                        },
                    )
                }
            }
        }
        item {
            StreamingPreview(settings, state)
        }
    }
}

@Composable
private fun StreamingPreview(settings: BloomSettings, state: ActiveRpcState) {
    val identity = settings.spoofTarget
    val privacy = settings.spoofPrivacyMode || settings.privacyMode ||
        (state.streamingIdentity == identity && state.subtitle == "Privacy mode")
    val live = identity != SpoofTarget.NONE && state.streamingIdentity == identity &&
        state.mode == RpcMode.MEDIA && state.hasLiveActivity &&
        (settings.spoofShowPaused || state.subtitle != "Paused") &&
        (settings.spoofShowBrowsing || state.subtitle != "Browsing catalog")
    val previewText = when {
        privacy -> "Privacy mode"
        live -> state.title
        identity == SpoofTarget.NONE -> "Streaming identity is off"
        settings.spoofShowBrowsing -> "Browsing catalog"
        else -> "Waiting for playback"
    }
    val start = state.startEpochSec.takeIf { live && !privacy && settings.spoofShowTimestamps && settings.showElapsedTimestamps }
        ?: 0L
    var elapsed by remember(start) { mutableLongStateOf(0L) }
    LaunchedEffect(start) {
        while (start > 0L) {
            elapsed = (System.currentTimeMillis() / 1000L - start).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(containerColor = scheme.surfaceContainerHigh) {
        Text("Preview", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Row(
            modifier = Modifier.padding(top = BloomSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.md),
        ) {
            if (settings.spoofShowArtwork && !privacy && identity != SpoofTarget.NONE) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                    shape = BloomShapeTokens.StandardCard,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        if (live && state.largeImageUrl.isNotBlank()) {
                            AsyncImage(
                                model = state.largeImageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Watching ${identity.label}", style = MaterialTheme.typography.titleMedium)
                Text(
                    previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (live && !privacy && state.subtitle != previewText) {
                    Text(
                        state.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (start > 0L) {
                    val seconds = (elapsed % 60L).toString().padStart(2, '0')
                    Text(
                        "${elapsed / 60L}:$seconds elapsed",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
