package com.kayscanner.official

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay

fun notifyDone(context: Context, text: String) {
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel("process", "Proses / Tasks", NotificationManager.IMPORTANCE_DEFAULT)
    )
    val note = NotificationCompat.Builder(context, "process")
        .setSmallIcon(R.drawable.ic_scan).setContentTitle("KayScanner").setContentText(text).setAutoCancel(true).build()
    runCatching { manager.notify(1, note) }
}

@Composable
private fun Logo(size: Int) {
    Surface(color = androidx.compose.ui.graphics.Color(0xFF4560F0), shape = MaterialTheme.shapes.large) {
        Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.size(size.dp))
    }
}

@Composable
fun Splash(done: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        delay(400)
        done()
    }
    Column(Modifier.fillMaxSize().alpha(progress.value), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.scale(0.7f + 0.3f * progress.value)) { Logo(128) }
        Spacer(Modifier.height(16.dp))
        Text("KayScanner", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("KayDev Team")
    }
}

@Composable
fun Onboarding(done: () -> Unit) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { done() }
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Logo(96)
        Text(tr("Selamat datang", "Welcome"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(tr("Saat offline, dokumen hanya bisa dibaca. Sambungkan internet untuk memindai dan mengedit. Dokumen tidak diunggah ke server.",
            "Offline you can only read. Connect to scan and edit. Documents are never uploaded."), textAlign = TextAlign.Center)
        Text(tr("Izin notifikasi dipakai untuk memberi tahu saat proses selesai.", "Notifications tell you when a task is done."), textAlign = TextAlign.Center)
        Button(
            onClick = { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else done() },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text(tr("Mulai", "Get started")) }
    }
}
