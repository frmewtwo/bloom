package com.frmewtwo.bloom.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import android.provider.Settings

/**
 * Motion tokens tuned for 120 Hz OLED panels (8.33 ms budget).
 * Springs for spatial/shape/size; smooth restrained transitions for colour/opacity.
 */
object BloomMotion {
    fun <T> spatialSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.78f, stiffness = 380f)

    fun <T> bouncySpatialSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.64f, stiffness = 340f)

    fun <T> fastSpatialSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.82f, stiffness = 520f)

    fun dpSpring(): FiniteAnimationSpec<Dp> =
        spring(dampingRatio = 0.78f, stiffness = 400f)

    fun colorSpec(reducedMotion: Boolean): FiniteAnimationSpec<Color> =
        if (reducedMotion) tween(0) else tween(durationMillis = 360)

    fun alphaSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        if (reducedMotion) tween(0) else tween(durationMillis = 220)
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
