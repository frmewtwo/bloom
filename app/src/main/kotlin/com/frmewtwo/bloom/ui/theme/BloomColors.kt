package com.frmewtwo.bloom.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.frmewtwo.bloom.data.prefs.BloomThemeId

/**
 * Curated Soft Botanical Expressive colour anchors & semantic roles.
 * Large surfaces never use loud neon fills — only icons, labels, and subtle tonal containers are tinted.
 */
object BloomAnchors {
    // Orchid dark mode reference anchors
    val OrchidBackground = Color(0xFF17151D)
    val OrchidSurface = Color(0xFF211E29)
    val OrchidSurfaceHigh = Color(0xFF30283B)
    val OrchidSurfaceLowest = Color(0xFF121018)
    val OrchidPrimary = Color(0xFFD8C1F2)
    val OrchidOnPrimary = Color(0xFF362447)
    val OrchidSecondary = Color(0xFFE3B8C9)
    val OrchidOnSecondary = Color(0xFF422331)
    val OrchidTertiary = Color(0xFFB5D7C9)
    val OrchidOnTertiary = Color(0xFF1E3A30)

    // Orchid light mode companion anchors
    val OrchidLightBackground = Color(0xFFFAF6FC)
    val OrchidLightSurface = Color(0xFFF3ECF7)
    val OrchidLightSurfaceHigh = Color(0xFFE8DEF0)
    val OrchidLightPrimary = Color(0xFF6B4F8E)
    val OrchidLightSecondary = Color(0xFF8C4E69)
    val OrchidLightTertiary = Color(0xFF3E6E5D)

    // Semantic hues (dark / light tuned separately for comfortable contrast)
    val InfoDark = Color(0xFFAECBE8)
    val InfoContainerDark = Color(0xFF243447)
    val InfoLight = Color(0xFF3B6086)
    val InfoContainerLight = Color(0xFFDCEBFA)

    val WarningDark = Color(0xFFEDCA91)
    val WarningContainerDark = Color(0xFF3F311D)
    val WarningLight = Color(0xFF845A1B)
    val WarningContainerLight = Color(0xFFFAEBCC)

    val ErrorDark = Color(0xFFEAACA6)
    val ErrorContainerDark = Color(0xFF4A2524)
    val ErrorLight = Color(0xFF9C403A)
    val ErrorContainerLight = Color(0xFFFBE1DF)

    val ConnectedDark = Color(0xFFB5D7C9)
    val ConnectedContainerDark = Color(0xFF1F362E)
    val ConnectedLight = Color(0xFF356A57)
    val ConnectedContainerLight = Color(0xFFD8EFE6)

    val MediaDark = Color(0xFFE3B8C9)
    val MediaContainerDark = Color(0xFF3E2632)
    val MediaLight = Color(0xFF864863)
    val MediaContainerLight = Color(0xFFF6DFEA)

    val CustomSwatches = listOf(
        0xFFD8C1F2L, // Orchid lavender
        0xFFE8B7CBL, // Sakura dusty rose
        0xFF9ED1B5L, // Botanical sage
        0xFFB2BFEFL, // Dusk periwinkle
        0xFFEAD493L, // Honey warm gold
        0xFFA8D4E6L, // Mist blue
        0xFFF2C2A8L, // Soft peach
        0xFFC8D3A4L, // Soft olive
    )

    fun seedColorFor(themeId: BloomThemeId, customSeedArgb: Long): Color =
        if (themeId == BloomThemeId.CUSTOM) Color(customSeedArgb) else Color(themeId.seedArgb)
}

@Immutable
data class BloomSemanticColors(
    val connected: Color,
    val connectedContainer: Color,
    val media: Color,
    val mediaContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val mutedError: Color,
    val mutedErrorContainer: Color,
    val ambientGlow: Color,
    val subtleBorder: Color,
)

val LocalBloomSemanticColors = staticCompositionLocalOf {
    BloomSemanticColors(
        connected = BloomAnchors.ConnectedDark,
        connectedContainer = BloomAnchors.ConnectedContainerDark,
        media = BloomAnchors.MediaDark,
        mediaContainer = BloomAnchors.MediaContainerDark,
        info = BloomAnchors.InfoDark,
        infoContainer = BloomAnchors.InfoContainerDark,
        warning = BloomAnchors.WarningDark,
        warningContainer = BloomAnchors.WarningContainerDark,
        mutedError = BloomAnchors.ErrorDark,
        mutedErrorContainer = BloomAnchors.ErrorContainerDark,
        ambientGlow = BloomAnchors.OrchidPrimary.copy(alpha = 0.09f),
        subtleBorder = Color(0xFF474154).copy(alpha = 0.55f),
    )
}
