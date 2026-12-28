package com.kayscanner.official

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private const val EMAIL = "kaydev012@gmail.com"
private const val TELEGRAM = "t.me/kaydevstore"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show() }
    }
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Text("KayScanner", style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.developer))
            Text("KayDev Team", style = MaterialTheme.typography.titleLarge)
            Button(
                onClick = { open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL"))) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Email: $EMAIL") }
            OutlinedButton(
                onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://$TELEGRAM"))) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Telegram: $TELEGRAM") }
        }
    }
}
