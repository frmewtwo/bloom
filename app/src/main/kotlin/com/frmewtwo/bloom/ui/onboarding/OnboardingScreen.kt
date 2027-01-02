package com.frmewtwo.bloom.ui.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.ui.components.ExpressiveCard
import com.frmewtwo.bloom.ui.theme.BloomMotion
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors
import com.frmewtwo.bloom.ui.theme.rememberBloomHaptics
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion
import com.frmewtwo.bloom.util.DeviceInfo

@Composable
fun OnboardingScreen(
    usageGranted: Boolean,
    nlsConnected: Boolean,
    a11yConnected: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberBloomHaptics()
    val reducedMotion = rememberReducedMotion()
    val isXiaomiDevice = remember { DeviceInfo.isXiaomiHyperOsOrMiui() }
    var step by remember { mutableIntStateOf(0) }
    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = BloomSpacing.ScreenHorizontal,
                end = BloomSpacing.ScreenHorizontal,
                top = statusBarTop + BloomSpacing.sm,
                bottom = navBarBottom + BloomSpacing.sm,
            ),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top bar: step indicator + Skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { idx ->
                    val width by animateDpAsState(
                        targetValue = if (idx == step) 22.dp else 8.dp,
                        animationSpec = BloomMotion.spatialSpring(),
                        label = "onb_dot_w_$idx",
                    )
                    val color by animateColorAsState(
                        targetValue = if (idx == step) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        animationSpec = BloomMotion.colorSpec(reducedMotion),
                        label = "onb_dot_c_$idx",
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }

            if (step < 2) {
                TextButton(
                    onClick = {
                        haptics.tick()
                        onFinish()
                    },
                ) {
                    Text("Skip")
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }

        // Main step body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    when {
                        reducedMotion -> fadeIn() togetherWith fadeOut()
                        targetState > initialState -> {
                            (fadeIn() + slideInHorizontally { it / 5 }) togetherWith
                                (fadeOut() + slideOutHorizontally { -it / 5 })
                        }
                        else -> {
                            (fadeIn() + slideInHorizontally { -it / 5 }) togetherWith
                                (fadeOut() + slideOutHorizontally { it / 5 })
                        }
                    }
                },
                label = "onboarding_step",
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = BloomSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(BloomSpacing.md, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (currentStep) {
                        0 -> WelcomeStep(reducedMotion = reducedMotion)
                        1 -> SetupStep(
                            usageGranted = usageGranted,
                            nlsConnected = nlsConnected,
                            a11yConnected = a11yConnected,
                            isXiaomiDevice = isXiaomiDevice,
                            onOpenUsageAccess = {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            },
                            onOpenNotificationAccess = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            },
                            onOpenAccessibility = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                        )
                        else -> ReadyStep(
                            usageGranted = usageGranted,
                            nlsConnected = nlsConnected,
                            reducedMotion = reducedMotion,
                        )
                    }
                }
            }
        }

        // Bottom navigation actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = BloomSpacing.xs, bottom = BloomSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                OutlinedButton(
                    onClick = {
                        haptics.tick()
                        step -= 1
                    },
                    shape = CircleShape,
                    modifier = Modifier.height(52.dp),
                ) {
                    Text("Back")
                }
            }
            Button(
                onClick = {
                    haptics.tick()
                    if (step < 2) {
                        step += 1
                    } else {
                        onFinish()
                    }
                },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
            ) {
                Text(
                    text = when (step) {
                        0 -> "Get Started"
                        1 -> "Continue"
                        else -> "Open Bloom"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun WelcomeStep(reducedMotion: Boolean) {
    val sem = LocalBloomSemanticColors.current

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = BloomShapeTokens.FeatureCard,
        border = BorderStroke(0.5.dp, sem.subtleBorder),
        modifier = Modifier.size(120.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            BloomMark(
                state = BloomPresence.Connected,
                reducedMotion = reducedMotion,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
    ) {
        Text(
            text = buildAnnotatedString {
                append("bloom")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                    append(".")
                }
            },
            style = BloomTypeTokens.Wordmark,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Discord Rich Presence, natively on Android",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Share what you're listening to, watching, or playing directly through Discord's official AIDL interface — no user tokens, ads, or analytics.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = BloomSpacing.sm),
        )
    }

    ExpressiveCard(
        ambientTint = sem.ambientGlow,
        contentPadding = BloomSpacing.md,
    ) {
        FeatureBullet(
            title = "Media & Apps modes",
            subtitle = "Automatic detection with per-app overrides and Custom RPC presets.",
        )
        FeatureBullet(
            title = "Private by default",
            subtitle = "Detection stays on your device. Cover art uses iTunes/Deezer or optional bloom-api relay.",
        )
        FeatureBullet(
            title = "Material 3 Expressive",
            subtitle = "Curated botanical themes, Dynamic Material You, and AMOLED dark mode.",
        )
    }
}

@Composable
private fun FeatureBullet(title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
    ) {
        Icon(
            imageVector = Icons.Rounded.Spa,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetupStep(
    usageGranted: Boolean,
    nlsConnected: Boolean,
    a11yConnected: Boolean,
    isXiaomiDevice: Boolean,
    onOpenUsageAccess: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    val sem = LocalBloomSemanticColors.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
    ) {
        Text(
            text = "Quick setup",
            style = BloomTypeTokens.ScreenTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Grant what you need now, or finish later in Settings.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
    ) {
        PermissionRow(
            title = "Notification Access",
            subtitle = if (nlsConnected) "Connected — ready for Media mode" else "Required for Media mode",
            granted = nlsConnected,
            icon = Icons.Rounded.NotificationsActive,
            accent = sem.media,
            accentContainer = sem.mediaContainer,
            onClick = onOpenNotificationAccess,
        )
        PermissionRow(
            title = "Usage Access",
            subtitle = if (usageGranted) "Granted — ready for Apps mode" else "Required for Apps mode",
            granted = usageGranted,
            icon = Icons.Rounded.QueryStats,
            accent = sem.connected,
            accentContainer = sem.connectedContainer,
            onClick = onOpenUsageAccess,
        )
        PermissionRow(
            title = "Accessibility Service",
            subtitle = if (a11yConnected) "Active — instant switching" else "Optional — faster app switching",
            granted = a11yConnected,
            icon = Icons.Rounded.AccessibilityNew,
            accent = sem.info,
            accentContainer = sem.infoContainer,
            onClick = onOpenAccessibility,
        )

        if (isXiaomiDevice) {
            ExpressiveCard(
                containerColor = sem.warningContainer.copy(alpha = 0.45f),
                borderColor = sem.warning.copy(alpha = 0.35f),
                contentPadding = BloomSpacing.md,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = sem.warning,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "HyperOS / MIUI background note",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "• Background Autostart → ON\n• Battery Saver → No restrictions\n• Lock Bloom in Recents\n• Pause app activity if unused → OFF",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    icon: ImageVector,
    accent: Color,
    accentContainer: Color,
    onClick: () -> Unit,
) {
    val sem = LocalBloomSemanticColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = BloomShapeTokens.StandardCard,
        border = BorderStroke(0.5.dp, if (granted) sem.connected.copy(alpha = 0.4f) else sem.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(BloomShapeTokens.StandardCard)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = BloomSpacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
        ) {
            Surface(
                color = if (granted) sem.connectedContainer else accentContainer,
                contentColor = if (granted) sem.connected else accent,
                shape = BloomShapeTokens.IconTile,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (granted) sem.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ReadyStep(
    usageGranted: Boolean,
    nlsConnected: Boolean,
    reducedMotion: Boolean,
) {
    val sem = LocalBloomSemanticColors.current
    Surface(
        color = sem.connectedContainer.copy(alpha = 0.65f),
        shape = CircleShape,
        border = BorderStroke(0.5.dp, sem.connected.copy(alpha = 0.35f)),
        modifier = Modifier.size(104.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            BloomMark(
                state = BloomPresence.Connected,
                reducedMotion = reducedMotion,
                color = sem.connected,
                modifier = Modifier.size(56.dp),
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
    ) {
        Text(
            text = "You're all set",
            style = BloomTypeTokens.ScreenTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Pick Media, Apps, or Custom mode from the home screen whenever you want to share your status.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = BloomSpacing.sm),
        )
    }

    ExpressiveCard(contentPadding = BloomSpacing.md) {
        ReadinessLine("Notification Access (Media)", nlsConnected)
        ReadinessLine("Usage Access (Apps)", usageGranted)
    }
}

@Composable
private fun ReadinessLine(label: String, ready: Boolean) {
    val sem = LocalBloomSemanticColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
    ) {
        Icon(
            imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (ready) sem.connected else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (ready) "Ready" else "Later",
            style = MaterialTheme.typography.labelSmall,
            color = if (ready) sem.connected else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
