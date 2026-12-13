package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.appcheck.configureAppCheck
import com.example.ui.RakLensApp
import com.example.ui.theme.RakLensTheme

private const val THEME_PREFS = "raklens_prefs"
private const val KEY_DARK_MODE = "dark_mode_enabled"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val prefs = getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
        val initialDark = prefs.getBoolean(KEY_DARK_MODE, false)

        setContent {
            var darkTheme by remember { mutableStateOf(initialDark) }
            RakLensTheme(darkTheme = darkTheme) {
                RakLensApp(
                    darkTheme = darkTheme,
                    onToggleDarkTheme = { enabled ->
                        darkTheme = enabled
                        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
                    }
                )
            }
        }
    }
}
