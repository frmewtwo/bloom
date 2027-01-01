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

/**
 * Single vibrant signature seed hue: Iris Indigo (#5E5CE6).
 * Every color role, container, and surface tone is derived cohesively from this one hue
 * — expressive and colorful without dull flat grey or clashing multi-hue accents.
 */
private val IrisDarkScheme = darkColorScheme(
    primary = Color(0xFFBFC2FF),
    onPrimary = Color(0xFF1F1D8C),
    primaryContainer = Color(0xFF3A39B5),
    onPrimaryContainer = Color(0xFFE3E4FF),
    secondary = Color(0xFFC5C4DD),
    onSecondary = Color(0xFF2E2F42),
    secondaryContainer = Color(0xFF3E3F5C),
    onSecondaryContainer = Color(0xFFE2E2F8),
    tertiary = Color(0xFFB1B8FA),
    onTertiary = Color(0xFF1B2369),
    tertiaryContainer = Color(0xFF2E357D),
    onTertiaryContainer = Color(0xFFDFE2FF),
    background = Color(0xFF0F0F15),
    onBackground = Color(0xFFE5E4EE),
    surface = Color(0xFF0F0F15),
    onSurface = Color(0xFFE5E4EE),
    surfaceVariant = Color(0xFF232331),
    onSurfaceVariant = Color(0xFFABA9BF),
    surfaceContainerLowest = Color(0xFF0A0A0F),
    surfaceContainerLow = Color(0xFF16161F),
    surfaceContainer = Color(0xFF1C1C27),
    surfaceContainerHigh = Color(0xFF242432),
    surfaceContainerHighest = Color(0xFF2E2E3F),
    outline = Color(0xFF5D5B72),
    outlineVariant = Color(0xFF323144),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val IrisAmoledScheme = IrisDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0B11),
    surfaceContainer = Color(0xFF12121A),
    surfaceContainerHigh = Color(0xFF1A1A25),
    surfaceContainerHighest = Color(0xFF232331),
    outlineVariant = Color(0xFF2A293B),
)

private val IrisLightScheme = lightColorScheme(
    primary = Color(0xFF4F4CD4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E1FF),
    onPrimaryContainer = Color(0xFF131066),
    secondary = Color(0xFF585978),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFDFF7),
    onSecondaryContainer = Color(0xFF171832),
    tertiary = Color(0xFF4252B0),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDE2FF),
    onTertiaryContainer = Color(0xFF0F1B61),
    background = Color(0xFFF6F6FC),
    onBackground = Color(0xFF181822),
    surface = Color(0xFFF6F6FC),
    onSurface = Color(0xFF181822),
    surfaceVariant = Color(0xFFE4E4F2),
    onSurfaceVariant = Color(0xFF57566D),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFF),
    surfaceContainer = Color(0xFFEFEEF9),
    surfaceContainerHigh = Color(0xFFE7E6F4),
    surfaceContainerHighest = Color(0xFFDFDEF0),
    outline = Color(0xFF797791),
    outlineVariant = Color(0xFFCFCDE3),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

private val BloomShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val BloomTypography = Typography(
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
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
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val colorScheme = when (themeMode) {
        ThemeMode.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) IrisDarkScheme else IrisLightScheme
            }
        }
        ThemeMode.DARK -> IrisDarkScheme
        ThemeMode.AMOLED -> IrisAmoledScheme
        ThemeMode.LIGHT -> IrisLightScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = BloomShapes,
        typography = BloomTypography,
        content = content,
    )
}
