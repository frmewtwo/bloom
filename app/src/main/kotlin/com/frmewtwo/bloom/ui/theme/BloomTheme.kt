package com.frmewtwo.bloom.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.frmewtwo.bloom.data.prefs.AppearanceMode
import com.frmewtwo.bloom.data.prefs.BloomThemeId
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

@Composable
fun rememberBloomColorScheme(
    themeId: BloomThemeId,
    isDark: Boolean,
    amoledBlack: Boolean,
    customSeedArgb: Long,
    contrastLevel: Float,
): ColorScheme {
    val context = LocalContext.current
    val baseScheme = if (themeId == BloomThemeId.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (isDark && amoledBlack) {
            dyn.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0D),
                surfaceContainer = Color(0xFF121216),
                surfaceContainerHigh = Color(0xFF1A1A20),
                surfaceContainerHighest = Color(0xFF23232A),
            )
        } else {
            dyn
        }
    } else {
        val seed = BloomAnchors.seedColorFor(themeId, customSeedArgb)
        val secondary = if (themeId == BloomThemeId.CUSTOM) null else Color(themeId.secondarySwatchArgb)
        val tertiary = if (themeId == BloomThemeId.CUSTOM) null else Color(themeId.tertiarySwatchArgb)
        val generated = rememberDynamicColorScheme(
            seedColor = seed,
            isDark = isDark,
            isAmoled = isDark && amoledBlack,
            secondary = secondary,
            tertiary = tertiary,
            style = PaletteStyle.TonalSpot,
            contrastLevel = contrastLevel.toDouble(),
        )
        // Pin exact Orchid Dark reference anchors when contrast is neutral and AMOLED is off
        if (themeId == BloomThemeId.ORCHID && isDark && !amoledBlack && contrastLevel == 0f) {
            generated.copy(
                background = BloomAnchors.OrchidBackground,
                surface = BloomAnchors.OrchidBackground,
                surfaceContainerLowest = BloomAnchors.OrchidSurfaceLowest,
                surfaceContainerLow = Color(0xFF1C1924),
                surfaceContainer = BloomAnchors.OrchidSurface,
                surfaceContainerHigh = BloomAnchors.OrchidSurfaceHigh,
                surfaceContainerHighest = Color(0xFF393046),
                primary = BloomAnchors.OrchidPrimary,
                onPrimary = BloomAnchors.OrchidOnPrimary,
                secondary = BloomAnchors.OrchidSecondary,
                onSecondary = BloomAnchors.OrchidOnSecondary,
                tertiary = BloomAnchors.OrchidTertiary,
                onTertiary = BloomAnchors.OrchidOnTertiary,
            )
        } else if (themeId == BloomThemeId.ORCHID && !isDark && contrastLevel == 0f) {
            generated.copy(
                background = BloomAnchors.OrchidLightBackground,
                surface = BloomAnchors.OrchidLightBackground,
                surfaceContainer = BloomAnchors.OrchidLightSurface,
                surfaceContainerHigh = BloomAnchors.OrchidLightSurfaceHigh,
                primary = BloomAnchors.OrchidLightPrimary,
                secondary = BloomAnchors.OrchidLightSecondary,
                tertiary = BloomAnchors.OrchidLightTertiary,
            )
        } else {
            generated
        }
    }
    return baseScheme
}

@Composable
private fun animateBloomColorScheme(target: ColorScheme, reducedMotion: Boolean): ColorScheme {
    val spec = BloomMotion.colorSpec(reducedMotion)
    val bg by animateColorAsState(target.background, spec, label = "cs_bg")
    val surface by animateColorAsState(target.surface, spec, label = "cs_surface")
    val surfaceLow by animateColorAsState(target.surfaceContainerLow, spec, label = "cs_sclow")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "cs_sc")
    val surfaceHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "cs_schigh")
    val primary by animateColorAsState(target.primary, spec, label = "cs_primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "cs_onprimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "cs_pc")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "cs_onpc")
    val secondary by animateColorAsState(target.secondary, spec, label = "cs_secondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "cs_secc")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "cs_tertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "cs_tertc")
    return target.copy(
        background = bg,
        surface = surface,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceHigh,
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
    )
}

@Composable
fun BloomTheme(
    themeId: BloomThemeId = BloomThemeId.ORCHID,
    appearanceMode: AppearanceMode = AppearanceMode.DARK,
    amoledBlack: Boolean = false,
    customSeedArgb: Long = 0xFFD8C1F2L,
    contrastLevel: Float = 0f,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearanceMode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val reducedMotion = rememberReducedMotion()
    val rawScheme = rememberBloomColorScheme(
        themeId = themeId,
        isDark = isDark,
        amoledBlack = amoledBlack,
        customSeedArgb = customSeedArgb,
        contrastLevel = contrastLevel,
    )
    val animatedScheme = animateBloomColorScheme(rawScheme, reducedMotion)

    val semanticColors = if (isDark) {
        BloomSemanticColors(
            connected = BloomAnchors.ConnectedDark,
            connectedContainer = BloomAnchors.ConnectedContainerDark,
            media = animatedScheme.secondary,
            mediaContainer = animatedScheme.secondaryContainer.copy(alpha = 0.65f),
            info = BloomAnchors.InfoDark,
            infoContainer = BloomAnchors.InfoContainerDark,
            warning = BloomAnchors.WarningDark,
            warningContainer = BloomAnchors.WarningContainerDark,
            mutedError = BloomAnchors.ErrorDark,
            mutedErrorContainer = BloomAnchors.ErrorContainerDark,
            ambientGlow = animatedScheme.primary.copy(alpha = 0.085f),
            subtleBorder = animatedScheme.outlineVariant.copy(alpha = if (amoledBlack) 0.45f else 0.55f),
        )
    } else {
        BloomSemanticColors(
            connected = BloomAnchors.ConnectedLight,
            connectedContainer = BloomAnchors.ConnectedContainerLight,
            media = animatedScheme.secondary,
            mediaContainer = animatedScheme.secondaryContainer.copy(alpha = 0.72f),
            info = BloomAnchors.InfoLight,
            infoContainer = BloomAnchors.InfoContainerLight,
            warning = BloomAnchors.WarningLight,
            warningContainer = BloomAnchors.WarningContainerLight,
            mutedError = BloomAnchors.ErrorLight,
            mutedErrorContainer = BloomAnchors.ErrorContainerLight,
            ambientGlow = animatedScheme.primary.copy(alpha = 0.075f),
            subtleBorder = animatedScheme.outlineVariant.copy(alpha = 0.48f),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            val ctrl = WindowCompat.getInsetsController(window, view)
            ctrl.isAppearanceLightStatusBars = !isDark
            ctrl.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(LocalBloomSemanticColors provides semanticColors) {
        MaterialExpressiveTheme(
            colorScheme = animatedScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = BloomShapes,
            typography = BloomTypography,
            content = content,
        )
    }
}
