package com.shadowparent.azan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        ThemeState.mode = Prefs.theme(this)
        setContent {
            val dark = when (ThemeState.mode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            val scheme = if (dark) darkColorScheme(
                primary = Color(0xFF4CC9A0),
                onPrimary = Color(0xFF00382A),
                secondary = Color(0xFF5DD28B),
                primaryContainer = Color(0xFF0B4A3A),
                onPrimaryContainer = Color(0xFFD6F0E6),
                background = Color(0xFF121614),
                surface = Color(0xFF121614),
                surfaceVariant = Color(0xFF1F2623),
                surfaceContainer = Color(0xFF1A201E),
                surfaceContainerHighest = Color(0xFF252C29)
            ) else lightColorScheme(
                primary = Color(0xFF0F7B5F),
                secondary = Color(0xFF2E9E5B),
                primaryContainer = Color(0xFFD6F0E6),
                surfaceVariant = Color(0xFFEFF3F1)
            )
            MaterialTheme(colorScheme = scheme) { AzanRoot(onLanguageChanged = { recreate() }) }
        }
    }
}
