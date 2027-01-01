package com.frmewtwo.bloom.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frmewtwo.bloom.data.prefs.ThemeMode

// Neutral graphite + single muted slate-periwinkle accent. No loud neon/pink/purple tokens.
private val GraphiteDarkScheme = darkColorScheme(
    primary = Color(0xFFB4C6E4),
    onPrimary = Color(0xFF1A2A40),
    primaryContainer = Color(0xFF283548),
    onPrimaryContainer = Color(0xFFDCE6F7),
    secondary = Color(0xFFBDC3CE),
    onSecondary = Color(0xFF23272E),
    secondaryContainer = Color(0xFF2B2F37),
    onSecondaryContainer = Color(0xFFDDE2EB),
    tertiary = Color(0xFFA7C4B5),
    onTertiary = Color(0xFF183024),
    tertiaryContainer = Color(0xFF23362D),
    onTertiaryContainer = Color(0xFFD1E5DA),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF26292E),
    onSurfaceVariant = Color(0xFF9EA4AE),
    surfaceContainerLowest = Color(0xFF0C0D0F),
    surfaceContainerLow = Color(0xFF181A1D),
    surfaceContainer = Color(0xFF1E2024),
    surfaceContainerHigh = Color(0xFF26292E),
    surfaceContainerHighest = Color(0xFF30343B),
    outline = Color(0xFF5A606B),
    outlineVariant = Color(0xFF2E3239),
    error = Color(0xFFE5A4A4),
    onError = Color(0xFF421A1A),
)

private val AmoledDarkScheme = GraphiteDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0B0D),
    surfaceContainer = Color(0xFF0E0F11),
    surfaceContainerHigh = Color(0xFF16181C),
    surfaceContainerHighest = Color(0xFF1E2024),
    outlineVariant = Color(0xFF25282E),
)

private val AlabasterLightScheme = lightColorScheme(
    primary = Color(0xFF3B5A86),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6F7),
    onPrimaryContainer = Color(0xFF142742),
    secondary = Color(0xFF515864),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E8EE),
    onSecondaryContainer = Color(0xFF1D222A),
    tertiary = Color(0xFF3D6652),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8EBE1),
    onTertiaryContainer = Color(0xFF162B21),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF6F7F9),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE8EBF0),
    onSurfaceVariant = Color(0xFF5C626C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCFDFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECEFF3),
    surfaceContainerHighest = Color(0xFFE2E6EC),
    outline = Color(0xFF7B818C),
    outlineVariant = Color(0xFFDADEE5),
    error = Color(0xFFB44C4C),
    onError = Color(0xFFFFFFFF),
)

private val BloomShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

private val BloomTypography = Typography(
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
            scale == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun BloomTheme(
    themeMode: ThemeMode = ThemeMode.DYNAMIC,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val colorScheme = when (themeMode) {
        ThemeMode.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) GraphiteDarkScheme else AlabasterLightScheme
            }
        }
        ThemeMode.DARK -> GraphiteDarkScheme
        ThemeMode.AMOLED -> AmoledDarkScheme
        ThemeMode.LIGHT -> AlabasterLightScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = BloomShapes,
        typography = BloomTypography,
        content = content,
    )
}
