package com.frmewtwo.bloom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.ui.BloomRoot
import com.frmewtwo.bloom.ui.theme.BloomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as BloomApp
        setContent {
            val settings by app.preferences.settings.collectAsState(initial = BloomSettings())
            BloomTheme(
                themeId = settings.themeId,
                appearanceMode = settings.appearanceMode,
                amoledBlack = settings.amoledBlack,
                customSeedArgb = settings.customSeedArgb,
                contrastLevel = settings.contrastLevel,
            ) {
                BloomRoot(app = app, settings = settings)
            }
        }
    }
}
