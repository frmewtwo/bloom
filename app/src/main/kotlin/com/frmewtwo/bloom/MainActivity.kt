package com.frmewtwo.bloom

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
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
import androidx.lifecycle.lifecycleScope
import com.discord.socialsdk.DiscordSocialSdkInit
import com.frmewtwo.bloom.data.prefs.AppearanceMode
import com.frmewtwo.bloom.data.prefs.BloomSettings
import com.frmewtwo.bloom.discord.DiscordBridge
import com.frmewtwo.bloom.ui.BloomRoot
import com.frmewtwo.bloom.ui.theme.BloomTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class MainActivity : ComponentActivity() {
    private val oauthHttpClient by lazy { OkHttpClient() }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (DiscordBridge.isLibraryLoaded) {
            DiscordSocialSdkInit.setEngineActivity(this)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val app = application as BloomApp
        handleOAuthIntent(intent, app)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            val prefs = getPreferences(MODE_PRIVATE)
            if (!prefs.getBoolean("asked_notifications", false)) {
                prefs.edit().putBoolean("asked_notifications", true).apply()
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent, application as BloomApp)
    }

    override fun onResume() {
        super.onResume()
        if (DiscordBridge.isLibraryLoaded) {
            DiscordSocialSdkInit.setEngineActivity(this)
        }
    }

    private fun handleOAuthIntent(intent: Intent?, app: BloomApp) {
        val data = intent?.data ?: return
        val scheme = data.scheme.orEmpty()
        if (!scheme.startsWith("discord-") || data.path != "/authorize/callback") return
        val code = data.getQueryParameter("code")?.takeIf { it.isNotBlank() }
        val oauthError = data.getQueryParameter("error")
        val state = data.getQueryParameter("state").orEmpty()
        lifecycleScope.launch {
            val appId = app.preferences.settings.first().discordAppId
            if (scheme != "discord-$appId") return@launch
            if (oauthError != null) {
                val saved = app.preferences.readPkceSession()
                if (saved == null || saved.second != state) return@launch
                app.preferences.clearPkceSession()
                Toast.makeText(this@MainActivity, "Discord sign-in failed ($oauthError)", Toast.LENGTH_LONG).show()
                return@launch
            }
            if (code == null) return@launch
            val result = app.discordTransport.fallback.handleOAuthCallback(
                appId = appId,
                code = code,
                returnedState = state,
                preferences = app.preferences,
                httpClient = oauthHttpClient,
            )
            result.onSuccess {
                Toast.makeText(this@MainActivity, "Discord sign-in complete", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    this@MainActivity,
                    "Discord OAuth2 failed: ${err.message ?: "unknown error"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}
