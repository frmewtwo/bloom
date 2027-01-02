package com.frmewtwo.bloom.ui.theme

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * M3 Expressive motion tokens tuned for 120 Hz OLED panels.
 * - Critically damped effects springs (`dampingRatio = 1.0f`) for color, alpha, and elevation.
 * - Calmer standard spatial springs (`dampingRatio = 0.9f`) for Settings & expandable rows.
 * - Strict `reducedMotion` support: returns `snap()` / `EnterTransition.None` / `ExitTransition.None`.
 */
object BloomMotion {
    fun <T> spatialSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 380f)

    fun <T> standardSpatialSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.9f, stiffness = 420f)

    fun <T> bouncySpatialSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.64f, stiffness = 340f)

    fun <T> fastSpatialSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.9f, stiffness = 520f)

    fun intSizeSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.9f, stiffness = 420f)

    fun intOffsetSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<IntOffset> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f)

    fun dpSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<Dp> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f)

    fun <T> effectsSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 1.0f, stiffness = 500f)

    fun colorSpec(reducedMotion: Boolean): FiniteAnimationSpec<Color> =
        effectsSpring(reducedMotion)

    fun alphaSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        effectsSpring(reducedMotion)

    val noEnter: EnterTransition = EnterTransition.None
    val noExit: ExitTransition = ExitTransition.None
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        scale == 0f
    }
}
