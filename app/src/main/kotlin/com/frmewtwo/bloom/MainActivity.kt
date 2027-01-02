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
import androidx.core.view.WindowInsetsControllerCompat
import com.discord.socialsdk.DiscordSocialSdkInit
import com.frmewtwo.bloom.data.prefs.AppearanceMode
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.ui.BloomRoot
import com.frmewtwo.bloom.ui.theme.BloomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        runCatching { DiscordSocialSdkInit.setEngineActivity(this) }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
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
                val controller = WindowInsetsControllerCompat(window, window.decorView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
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

    override fun onResume() {
        super.onResume()
        runCatching { DiscordSocialSdkInit.setEngineActivity(this) }
    }
}
