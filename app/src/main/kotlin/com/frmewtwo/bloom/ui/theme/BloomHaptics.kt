package com.frmewtwo.bloom.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Subtle haptics helper that respects the user's system haptic preference.
 */
class BloomHaptics(
    private val haptic: HapticFeedback,
    private val enabled: Boolean,
) {
    fun tick() {
        if (enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun confirm() {
        if (enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
}

@Composable
fun rememberBloomHaptics(): BloomHaptics {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val enabled = remember(context) {
        runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        }.getOrDefault(true)
    }
    return remember(haptic, enabled) { BloomHaptics(haptic, enabled) }
}
