package com.example.aste

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.aste.ui.screens.MainScreen
import com.example.aste.ui.theme.AsteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var isLightTheme by rememberSaveable { mutableStateOf(false) }
            AsteTheme(darkTheme = !isLightTheme, dynamicColor = false) {
                MainScreen(onLightThemeChanged = { isLightTheme = it })
            }
        }
    }
}
