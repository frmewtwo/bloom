package com.frmewtwo.bloom

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.frmewtwo.bloom.data.prefs.AppearanceMode
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.ui.BloomRoot
import com.frmewtwo.bloom.ui.theme.BloomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val app = application as BloomApp
        setContent {
            val loadedSettings by app.preferences.settings.collectAsState(initial = null)
            val settings = loadedSettings ?: BloomSettings()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (settings.appearanceMode) {
                AppearanceMode.SYSTEM -> systemDark
                AppearanceMode.LIGHT -> false
                AppearanceMode.DARK -> true
            }

            DisposableEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose {}
            }

            BloomTheme(
                themeId = settings.themeId,
                appearanceMode = settings.appearanceMode,
                amoledBlack = settings.amoledBlack,
                customSeedArgb = settings.customSeedArgb,
                contrastLevel = settings.contrastLevel,
            ) {
                BloomRoot(
                    app = app,
                    settings = settings,
                    settingsLoaded = loadedSettings != null,
                )
            }
        }
    }
}
