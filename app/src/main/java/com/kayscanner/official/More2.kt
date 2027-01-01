package com.kayscanner.official

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Ditampilkan saat halaman belum bisa digambar.
@Composable
fun LockedOrError(file: File, problem: Throwable?, onPassword: (String) -> Unit, onOpened: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val encrypted by produceState(false, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { String(file.readBytes(), Charsets.ISO_8859_1).contains("/Encrypt") }.getOrDefault(false)
        }
    }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var password by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var popup by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val wrong = tr("Sandi salah", "Wrong password")
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (encrypted) {
            Text(tr("PDF terkunci sandi", "Password protected PDF"))
            Button({ popup = true }) { Text(tr("Masukkan sandi", "Enter password")) }
        } else {
            Text(if (problem == null) tr("Memuat...", "Loading...") else tr("Gagal membuka file", "Could not open the file"))
        }
        Text(
            "v" + version + " | " + (file.length() / 1024) + " KB | " + (if (encrypted) "terenkripsi" else "tanpa enkripsi") +
                " | " + (problem?.javaClass?.simpleName ?: "-") + " | API " + android.os.Build.VERSION.SDK_INT,
            style = MaterialTheme.typography.labelSmall
        )
    }
    if (encrypted && popup) {
        AlertDialog(
            onDismissRequest = { popup = false },
            title = { Text(tr("Masukkan sandi", "Enter password")) },
            text = {
                Column {
                    OutlinedTextField(password, { password = it; note = "" }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    Text(note, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = password.isNotEmpty() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        // Android 15 ke atas: sandi diperiksa oleh pembaca PDF bawaan, tanpa membuat salinan
                        val native = android.os.Build.VERSION.SDK_INT >= 35
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                if (native) {
                                    render(file, 0, 100, password)
                                    null
                                } else {
                                    unlock(context, file, password)
                                }
                            }
                        }
                        busy = false
                        val error = result.exceptionOrNull()
                        val copy = result.getOrNull()
                        if (error != null) {
                            note = if (error is InvalidPasswordException || error is SecurityException) wrong else error.toString()
                        } else if (native) {
                            onPassword(password)
                        } else if (copy != null) {
                            onOpened(copy)
                        }
                    }
                }) { Text(tr("Buka", "Open")) }
            },
            dismissButton = { TextButton({ popup = false }) { Text(tr("Tutup", "Close")) } }
        )
    }
}

@Composable
fun ContinuousReader(file: File, count: Int, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                TextButton(onClose) { Text(tr("Kembali", "Back")) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(count) { i ->
                        val page by produceState<Bitmap?>(null, i) {
                            value = withContext(Dispatchers.IO) { runCatching { render(file, i, 1000).first }.getOrNull() }
                        }
                        val bitmap = page
                        if (bitmap != null) {
                            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                        } else {
                            Box(Modifier.fillMaxWidth().height(480.dp))
                        }
                    }
                }
            }
        }
    }
}

// Salinan kecil untuk dibagikan. File asli tidak diubah.
private fun smaller(context: Context, source: File, limit: Long): File {
    val target = File(context.cacheDir, "share/${source.name}")
    target.parentFile?.mkdirs()
    for ((width, quality) in listOf(1400 to 0.75f, 1100 to 0.6f, 900 to 0.5f, 700 to 0.4f, 550 to 0.3f)) {
        PDDocument().use { out ->
            val count = render(source, 0, 50).second
            for (i in 0 until count) {
                val bitmap = render(source, i, width).first
                val box = PDRectangle(595f, 595f * bitmap.height / bitmap.width)
                val page = PDPage(box)
                out.addPage(page)
                val image = JPEGFactory.createFromImage(out, bitmap, quality)
                PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, box.width, box.height) }
            }
            out.save(target)
        }
        if (target.length() <= limit) return target
    }
    error("Terlalu besar")
}

private fun send(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = android.content.ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
fun ShareDialog(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val working = tr("Mengecilkan...", "Compressing...")
    val failed = tr("Tidak bisa dikecilkan sampai batas itu", "Cannot reach that size")
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Bagikan", "Share") + " (" + (file.length() / 1024) + " KB)") },
        text = {
            Column {
                TextButton({ send(context, file); onClose() }) { Text(tr("Bagikan apa adanya", "Share as is")) }
                listOf(1, 2, 5).forEach { mb ->
                    TextButton(enabled = status != working, onClick = {
                        status = working
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { smaller(context, file, mb * 1_000_000L) } }
                            val small = result.getOrNull()
                            if (small != null) {
                                send(context, small)
                                onClose()
                            } else {
                                status = failed
                            }
                        }
                    }) { Text(tr("Kecilkan di bawah ", "Shrink under ") + mb + " MB") }
                }
                Text(status)
            }
        },
        confirmButton = { TextButton(onClose) { Text(tr("Tutup", "Close")) } }
    )
}

// Dijalankan oleh ReminderWorker bila folder cadangan sudah dipilih.
fun autoBackup(context: Context) {
    val chosen = meta(context).getString("backupDir", null) ?: return
    runCatching {
        val tree = Uri.parse(chosen)
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val target = DocumentsContract.createDocument(context.contentResolver, folder, "application/zip", "KayScanner-$date.zip")!!
        backup(context, context.contentResolver.openOutputStream(target)!!)
        meta(context).edit().putLong("backup", System.currentTimeMillis()).apply()
    }
}
