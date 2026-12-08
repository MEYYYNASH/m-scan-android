package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MScanAppViewModel
import com.example.ui.navigation.MScanRootApp
import com.example.ui.theme.MScanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MScanAppViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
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
