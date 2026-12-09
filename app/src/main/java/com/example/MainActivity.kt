package com.example

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.scanner.processor.OpenCvRuntime
import com.example.ui.MScanAppViewModel
import com.example.ui.navigation.MScanRootApp
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.MScanTheme
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighRefreshRate()
        // Warm up OpenCV native library off the main thread so cold-start frame pacing stays crisp
        lifecycleScope.launch(Dispatchers.Default) {
            OpenCvRuntime.ensureInitialized()
        }
        enableEdgeToEdge()
        setContent {
            val viewModel: MScanAppViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val appLanguage = AppLanguage.fromCode(prefs.appLanguage)

            // Keep Android status & navigation bar icons crisp and readable for the active in-app theme
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            CompositionLocalProvider(LocalAppLanguage provides appLanguage) {
                MScanTheme(
                    themeMode = prefs.themeMode,
                    themePreset = prefs.themePreset,
                    customActionHex = prefs.customActionHex,
                    customSelectedHex = prefs.customSelectedHex
                ) {
                    MScanRootApp(viewModel = viewModel)
                }
            }
        }
    }

    /**
     * Opts the window into the display's highest native refresh rate (60Hz–120Hz+)
     * while preserving exact current display resolution.
     */
    private fun requestHighRefreshRate() {
        runCatching {
            val activeDisplay: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: return
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay ?: return
            }
            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight &&
                        it.refreshRate <= 120.5f
                }
                .maxByOrNull { it.refreshRate }
                ?: currentMode

            val lp = window.attributes
            if (bestMode.refreshRate > currentMode.refreshRate) {
                lp.preferredDisplayModeId = bestMode.modeId
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lp.preferredRefreshRate = bestMode.refreshRate.coerceIn(60f, 120f)
            }
            window.attributes = lp
        }
    }
}
