package com.splitexpense

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitexpense.ui.navigation.AppNavigation
import com.splitexpense.ui.theme.AccentColor
import com.splitexpense.ui.theme.FairShareTheme
import com.splitexpense.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_FairShare)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = (application as SplitExpenseApplication).appSettingsManager
        // Android 8–11 have no per-app night mode: paint the window in the app's theme ourselves
        // until Compose draws (the system preview window before this still follows the phone).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            when (settings.themeMode.value) {
                "DARK" -> window.setBackgroundDrawable(ColorDrawable(0xFF161514.toInt()))
                "LIGHT" -> window.setBackgroundDrawable(ColorDrawable(0xFFF3F2F2.toInt()))
            }
        }
        setContent {
            val modeName by settings.themeMode.collectAsStateWithLifecycle()
            val dynamic by settings.dynamicColor.collectAsStateWithLifecycle()
            val accentName by settings.accentColor.collectAsStateWithLifecycle()
            val mode = runCatching { ThemeMode.valueOf(modeName) }.getOrDefault(ThemeMode.SYSTEM)
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status / navigation bar icons follow the app theme, which can differ from the system's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            FairShareTheme(themeMode = mode, dynamicColor = dynamic, accent = AccentColor.fromName(accentName)) {
                AppNavigation()
            }
        }
    }
}
