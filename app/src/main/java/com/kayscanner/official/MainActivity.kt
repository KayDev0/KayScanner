package com.kayscanner.official

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File

object Prefs {
    var concept by mutableIntStateOf(0)
    var mode by mutableIntStateOf(0)
    var lock by mutableStateOf(false)
    private fun store(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun load(c: Context) = store(c).let {
        concept = it.getInt("concept", 0); mode = it.getInt("mode", 0); lock = it.getBoolean("lock", false)
    }
    fun set(c: Context, concept: Int = this.concept, mode: Int = this.mode, lock: Boolean = this.lock) {
        this.concept = concept; this.mode = mode; this.lock = lock
        store(c).edit().putInt("concept", concept).putInt("mode", mode).putBoolean("lock", lock).apply()
    }
}

fun authenticate(context: Context, onSuccess: () -> Unit) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
    }
    val info = BiometricPrompt.PromptInfo.Builder().setTitle("KayScanner")
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build()
    BiometricPrompt(context as FragmentActivity, ContextCompat.getMainExecutor(context), callback).authenticate(info)
}

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }
    override fun onStart() {
        super.onStart()
        if (Prefs.lock && stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > 60_000) locked = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(applicationContext)
        Prefs.load(this)
        locked = Prefs.lock
        purgeTrash(this)
        setContent {
            val dark = Prefs.mode == 2 || (Prefs.mode == 0 && isSystemInDarkTheme())
            // latar, kartu, utama, teks
            val c = when (Prefs.concept) {
                1 -> if (dark) listOf(0xFF141413, 0xFF1F1F1D, 0xFF6FCFA8, 0xFFECEBE6) else listOf(0xFFFAF8F4, 0xFFFFFFFF, 0xFF1F6F54, 0xFF222220)
                2 -> if (dark) listOf(0xFF17131F, 0xFF241E30, 0xFFB59BFF, 0xFFF6F2FF) else listOf(0xFFFFF6E5, 0xFFFFFFFF, 0xFF6C3BF4, 0xFF16121F)
                else -> if (dark) listOf(0xFF0B1020, 0xFF1A2238, 0xFF8FA2FF, 0xFFEDF0FF) else listOf(0xFFEEF3FF, 0xFFFFFFFF, 0xFF4560F0, 0xFF141A2E)
            }.map { Color(it) }
            val (back, card, primary, ink) = c
            val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
                primary = primary, onPrimary = if (dark) back else Color.White,
                background = Color.Transparent, onBackground = ink, surface = card, onSurface = ink,
                secondaryContainer = card, onSecondaryContainer = ink,
                outlineVariant = when (Prefs.concept) { 2 -> ink; 1 -> ink.copy(alpha = 0.15f); else -> Color.White.copy(alpha = 0.35f) }
            )
            val round = listOf(20, 8, 14)[Prefs.concept].dp
            val end = if (Prefs.concept == 0) (if (dark) Color(0xFF10233A) else Color(0xFFE0F5F4)) else back
            MaterialTheme(colorScheme = colors, shapes = Shapes(medium = RoundedCornerShape(round), large = RoundedCornerShape(round))) {
                Box(Modifier.fillMaxSize().background(back).background(Brush.linearGradient(listOf(back, back, end)))) {
                    var signing by rememberSaveable { mutableStateOf(false) }
                    var about by rememberSaveable { mutableStateOf(false) }
                    var open by rememberSaveable { mutableStateOf<String?>(null) }
                    val online by rememberOnline()
                    BackHandler(signing || about || open != null) { signing = false; about = false; open = null }
                    val file = open?.let { File(it) }
                    if (about) AboutScreen { about = false }
                    else if (signing) SignatureScreen(online) { signing = false }
                    else if (file == null) HomeScreen(online, onOpen = { open = it.path }, onAbout = { about = true }) { signing = true }
                    else if (file.extension.lowercase() == "pdf") ViewerScreen(file, online) { open = null }
                    else EditorScreen(file, online) { open = null }
                    // Lapisan kunci di atas konten, supaya hasil pemilih file tidak hilang
                    if (locked) Surface(Modifier.fillMaxSize(), color = back) {
                        Box(contentAlignment = Alignment.Center) {
                            Button({ authenticate(this@MainActivity) { locked = false } }) { Text(tr("Buka kunci", "Unlock")) }
                        }
                    }
                }
            }
        }
    }
}
