package com.frmewtwo.bloom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.discord.socialsdk.DiscordSocialSdkInit
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.ui.BloomRoot
import com.frmewtwo.bloom.ui.theme.BloomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be called before super.onCreate() for the 630ms native vector morph on API 31+
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        runCatching { DiscordSocialSdkInit.setEngineActivity(this) }

        val app = application as BloomApp
        setContent {
            val settings by app.preferences.settings.collectAsState(initial = BloomSettings())
            BloomTheme(themeMode = settings.themeMode) {
                BloomRoot(app = app, settings = settings)
            }
        }
    }

    override fun onDestroy() {
        runCatching { DiscordSocialSdkInit.setEngineActivity(null) }
        super.onDestroy()
    }
}
