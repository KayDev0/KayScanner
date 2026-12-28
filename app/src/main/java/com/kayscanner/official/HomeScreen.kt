package com.kayscanner.official

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File

@Composable
fun HomeScreen(online: Boolean, onOpen: (File) -> Unit, onAbout: () -> Unit, onSign: () -> Unit) {
    val context = LocalContext.current
    fun saved() = context.filesDir.listFiles { f -> f.extension == "pdf" }
        ?.sortedByDescending { it.lastModified() }.orEmpty()
    var docs by remember { mutableStateOf(saved()) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pdf = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pdf
        if (result.resultCode == Activity.RESULT_OK && pdf != null) {
            context.contentResolver.openInputStream(pdf.uri)?.use { input ->
                File(context.filesDir, "Scan_${System.currentTimeMillis()}.pdf")
                    .outputStream().use { input.copyTo(it) }
            }
            docs = saved()
        }
    }
    fun scan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(context as Activity)
            .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                Toast.makeText(context, R.string.scan_failed, Toast.LENGTH_LONG).show()
            }
    }
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text("KayScanner", style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onAbout) { Text(stringResource(R.string.about)) }
            if (!online) Text(stringResource(R.string.read_only))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = ::scan, enabled = online) { Text(stringResource(R.string.scan)) }
                OutlinedButton(onClick = onSign, enabled = online) { Text(stringResource(R.string.sign)) }
            }
            Text(stringResource(R.string.recent), style = MaterialTheme.typography.titleMedium)
            if (docs.isEmpty()) Text(stringResource(R.string.empty))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(docs) { file ->
                    Card(onClick = { onOpen(file) }, modifier = Modifier.fillMaxWidth()) { Text(file.name, Modifier.padding(16.dp)) }
                }
            }
        }
    }
}
