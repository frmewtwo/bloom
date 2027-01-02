package com.frmewtwo.bloom.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.prefs.AppearanceMode
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.data.prefs.BloomThemeId
import com.frmewtwo.bloom.ui.components.ExpressiveCard
import com.frmewtwo.bloom.ui.components.SegmentedSectionLabel
import com.frmewtwo.bloom.ui.components.SegmentedSettingRow
import com.frmewtwo.bloom.ui.theme.BloomAnchors
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

@Composable
fun AppearanceScreen(
    settings: BloomSettings,
    connectionState: BloomPresence,
    onBack: () -> Unit,
    onSelectTheme: (BloomThemeId) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSetAmoledBlack: (Boolean) -> Unit,
    onSetCustomSeed: (Long) -> Unit,
    onSetContrastLevel: (Float) -> Unit,
    onSetArtworkPalette: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberBloomHaptics()
    val reducedMotion = rememberReducedMotion()
    var contrastSlider by remember(settings.contrastLevel) { mutableFloatStateOf(settings.contrastLevel) }

    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BloomSpacing.ScreenHorizontal,
            end = BloomSpacing.ScreenHorizontal,
            top = statusBarTop + BloomSpacing.sm,
            bottom = navBarBottom + BloomSpacing.xxl,
        ),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.md),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Appearance", style = BloomTypeTokens.ScreenTitle)
                    Text(
                        "Soft Botanical Expressive palette & depth",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Live multi-element preview
        item {
            LiveThemePreviewCard(connectionState = connectionState, themeId = settings.themeId)
        }

        // Multi-tone curated theme cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs)) {
                SegmentedSectionLabel("Palette")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm)) {
                    items(BloomThemeId.entries) { id ->
                        ThemePreviewTile(
                            themeId = id,
                            customSeedArgb = settings.customSeedArgb,
                            selected = settings.themeId == id,
                            reducedMotion = reducedMotion,
                            onClick = {
                                haptics.tick()
                                onSelectTheme(id)
                            },
                        )
                    }
                }
            }
        }

        // Custom seed picker
        item {
            ExpressiveCard {
                Text("Custom seed colour", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BloomAnchors.CustomSwatches.forEach { argb ->
                        val selected = settings.themeId == BloomThemeId.CUSTOM && settings.customSeedArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.dp else 0.5.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.16f),
                                    shape = CircleShape,
                                )
                                .clickable {
                                    haptics.tick()
                                    onSetCustomSeed(argb)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected seed",
                                    tint = Color(0xFF1F1A24),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Brightness / Mode / AMOLED / Artwork Palette
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BloomSpacing.SegmentedGap)) {
                SegmentedSectionLabel("Display")
                SegmentedSettingRow(
                    index = 0,
                    count = 4,
                    title = "Theme mode",
                    subtitle = settings.appearanceMode.label,
                    icon = Icons.Rounded.DarkMode,
                    trailing = null,
                    expandedContent = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AppearanceMode.entries.forEach { mode ->
                                val selected = settings.appearanceMode == mode
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            haptics.tick()
                                            onSelectAppearanceMode(mode)
                                        },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(mode.label, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    },
                )
                SegmentedSettingRow(
                    index = 1,
                    count = 4,
                    title = "Pure AMOLED black",
                    subtitle = "True #000000 background in dark mode",
                    icon = Icons.Rounded.Contrast,
                    trailing = {
                        Switch(
                            checked = settings.amoledBlack,
                            onCheckedChange = {
                                haptics.tick()
                                onSetAmoledBlack(it)
                            },
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 2,
                    count = 4,
                    title = "Artwork-derived media tint",
                    subtitle = "Subtle off-thread Palette glow while media plays",
                    icon = Icons.Rounded.Palette,
                    trailing = {
                        Switch(
                            checked = settings.artworkDynamicPalette,
                            onCheckedChange = {
                                haptics.tick()
                                onSetArtworkPalette(it)
                            },
                        )
                    },
                )
                SegmentedSettingRow(
                    index = 3,
                    count = 4,
                    title = "Contrast intensity",
                    subtitle = when {
                        contrastSlider < -0.1f -> "Softer"
                        contrastSlider > 0.25f -> "Sharper"
                        else -> "Balanced"
                    },
                    trailing = null,
                    expandedContent = {
                        Slider(
                            value = contrastSlider,
                            onValueChange = { contrastSlider = it },
                            valueRange = -0.3f..0.8f,
                            onValueChangeFinished = { onSetContrastLevel(contrastSlider) },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun LiveThemePreviewCard(
    connectionState: BloomPresence,
    themeId: BloomThemeId,
) {
    val reducedMotion = rememberReducedMotion()
    val sem = LocalBloomSemanticColors.current

    ExpressiveCard(
        shape = BloomShapeTokens.FeatureCard,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ambientTint = sem.ambientGlow,
        contentPadding = BloomSpacing.md,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
            ) {
                BloomMark(
                    state = connectionState,
                    reducedMotion = reducedMotion,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
                Column {
                    Text(
                        text = themeId.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Live preview",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
                Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
        ) {
            Surface(
                color = sem.connectedContainer,
                contentColor = sem.connected,
                shape = CircleShape,
            ) {
                Text(
                    "Connected",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Surface(
                color = sem.mediaContainer,
                contentColor = sem.media,
                shape = CircleShape,
            ) {
                Text(
                    "Media",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {},
                enabled = false,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Text("Action", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Mini floating nav pill preview
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(26.dp),
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                )
            }
        }
    }
}

@Composable
private fun ThemePreviewTile(
    themeId: BloomThemeId,
    customSeedArgb: Long,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val border by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else LocalBloomSemanticColors.current.subtleBorder,
        animationSpec = BloomMotion.colorSpec(reducedMotion),
        label = "theme_border_${themeId.name}",
    )
    val c1 = if (themeId == BloomThemeId.CUSTOM) Color(customSeedArgb) else Color(themeId.seedArgb)
    val c2 = Color(themeId.secondarySwatchArgb)
    val c3 = Color(themeId.tertiarySwatchArgb)

    Surface(
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(if (selected) 1.5.dp else 0.5.dp, border),
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy((-6).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(c1))
                Box(Modifier.size(24.dp).clip(CircleShape).background(c2))
                Box(Modifier.size(22.dp).clip(CircleShape).background(c3))
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = themeId.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = themeId.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
