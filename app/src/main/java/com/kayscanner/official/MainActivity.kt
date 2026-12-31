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
import androidx.activity.SystemBarStyle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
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
    var lang by mutableIntStateOf(0)
    var page = 0
    var pending by mutableStateOf<String?>(null)
    var tab by mutableIntStateOf(0)
    var welcomed by mutableStateOf(false)
    private fun store(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun load(c: Context) = store(c).let {
        concept = it.getInt("concept", 0); mode = it.getInt("mode", 0); lock = it.getBoolean("lock", false); welcomed = it.getBoolean("welcomed", false); lang = it.getInt("lang", 0)
    }
    fun welcome(c: Context) { welcomed = true; store(c).edit().putBoolean("welcomed", true).apply() }
    fun language(activity: android.app.Activity, value: Int) {
        lang = value; store(activity).edit().putInt("lang", value).apply(); activity.recreate()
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
    private var incoming by mutableStateOf<String?>(null)

    // File yang dibuka dari aplikasi lain disalin dulu ke KayScanner.
    private fun receive(intent: android.content.Intent) {
        val shortcut = when (intent.action) {
            "com.kayscanner.official.SCAN" -> "scan"
            "com.kayscanner.official.QR" -> "qr"
            else -> null
        }
        if (shortcut != null) {
            Prefs.pending = shortcut
            incoming = "home"
            return
        }
        @Suppress("DEPRECATION")
        val uri = when (intent.action) {
            android.content.Intent.ACTION_VIEW -> intent.data
            android.content.Intent.ACTION_SEND -> intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        kotlin.concurrent.thread {
            val result = runCatching { importPdf(this, uri) }
            runOnUiThread {
                result.onSuccess { incoming = it.path }
                    .onFailure { android.widget.Toast.makeText(this, say(this, "Gagal membuka file", "Could not open the file"), android.widget.Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun attachBaseContext(base: Context) {
        val lang = base.getSharedPreferences("prefs", Context.MODE_PRIVATE).getInt("lang", 0)
        if (lang == 0) return super.attachBaseContext(base)
        val config = android.content.res.Configuration(base.resources.configuration)
        config.setLocale(java.util.Locale(if (lang == 1) "id" else "en"))
        super.attachBaseContext(base.createConfigurationContext(config))
    }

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
        migrate(this)
        File(cacheDir, "view").deleteRecursively()
        purgeTrash(this)
        if (savedInstanceState == null) receive(intent)
        scheduleReminder(this)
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
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(bars, bars)
            }
            val round = listOf(20, 8, 14)[Prefs.concept].dp
            val end = if (Prefs.concept == 0) (if (dark) Color(0xFF10233A) else Color(0xFFE0F5F4)) else back
            MaterialTheme(colorScheme = colors, shapes = Shapes(medium = RoundedCornerShape(round), large = RoundedCornerShape(round))) {
                Box(Modifier.fillMaxSize().background(back).background(Brush.linearGradient(listOf(back, back, end)))) {
                    Canvas(Modifier.fillMaxSize()) {
                        listOf(primary to Offset(size.width, 0f), Color(0xFF00B8A9) to Offset(0f, size.height * 0.65f)).forEach { (color, at) ->
                            if (Prefs.concept == 0) drawCircle(
                                Brush.radialGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent), at, size.width),
                                size.width, at
                            )
                        }
                    }
                    var splash by rememberSaveable { mutableStateOf(true) }
                    var route by rememberSaveable { mutableStateOf("home") }
                    val online by rememberOnline()
                    LaunchedEffect(incoming) {
                        val path = incoming ?: return@LaunchedEffect
                        // Jangan tinggalkan editor yang mungkin belum disimpan
                        val editing = route.startsWith("/") && !route.endsWith(".pdf", true)
                        if (editing) android.widget.Toast.makeText(this@MainActivity, say(this@MainActivity, "Tersimpan di Beranda", "Saved to Home"), android.widget.Toast.LENGTH_LONG).show()
                        else route = path
                        incoming = null
                    }
                    BackHandler(route != "home") { route = "home" }
                    val screen = if (splash) "splash" else if (!Prefs.welcomed) "welcome" else route
                    CompositionLocalProvider(LocalContentColor provides ink) {
                    AnimatedContent(screen, transitionSpec = {
                        (fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 12 }) togetherWith fadeOut(tween(150))
                    }, label = "screen") { target ->
                        when (target) {
                            "splash" -> Splash { splash = false }
                            "welcome" -> Onboarding { Prefs.welcome(this@MainActivity) }
                            "about" -> AboutScreen { route = "home" }
                            "sign" -> SignatureScreen(online) { route = "home" }
                            "home" -> HomeScreen(online, onOpen = { route = it.path }, onAbout = { route = "about" }) { route = "sign" }
                            else -> {
                                val file = File(target)
                                if (file.extension.lowercase() == "pdf") ViewerScreen(file, online, onOpen = { route = it.path }) { route = "home" }
                                else if (file.extension.lowercase() in listOf("xlsx", "csv")) SheetScreen(file, online) { route = "home" }
                                else EditorScreen(file, online) { route = "home" }
                            }
                        }
                    }
                    }
                    ProgressDialog()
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
