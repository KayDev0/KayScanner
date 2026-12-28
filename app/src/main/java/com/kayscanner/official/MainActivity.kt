package com.kayscanner.official

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // Aurora Glass
            val colors = if (isSystemInDarkTheme()) darkColorScheme(
                primary = Color(0xFF8FA2FF), background = Color(0xFF0B1020),
                surface = Color(0xFF1A2238), onBackground = Color(0xFFEDF0FF)
            ) else lightColorScheme(
                primary = Color(0xFF4560F0), background = Color(0xFFEEF3FF),
                surface = Color.White, onBackground = Color(0xFF141A2E)
            )
            MaterialTheme(colorScheme = colors) {
                var signing by rememberSaveable { mutableStateOf(false) }
                val online by rememberOnline()
                var open by rememberSaveable { mutableStateOf<String?>(null) }
                var about by rememberSaveable { mutableStateOf(false) }
                BackHandler(signing || about || open != null) { signing = false; about = false; open = null }
                val path = open
                if (about) AboutScreen { about = false }
                else if (signing) SignatureScreen(online) { signing = false }
                else if (path != null) ViewerScreen(File(path), online) { open = null }
                else HomeScreen(online, onOpen = { open = it.path }, onAbout = { about = true }) { signing = true }
            }
        }
    }
}
