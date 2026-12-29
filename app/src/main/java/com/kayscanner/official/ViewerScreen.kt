package com.kayscanner.official

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(file: File, online: Boolean, onOpen: (File) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by rememberSaveable(file.path) { mutableIntStateOf(Prefs.page.also { Prefs.page = 0 }) }
    var placing by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shown by produceState<Pair<Bitmap, Int>?>(null, file, index) {
        value = withContext(Dispatchers.IO) { runCatching { render(file, index) }.getOrNull() }
    }
    fun toast(id: Int) = Toast.makeText(context, id, Toast.LENGTH_SHORT).show()
    var ask by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val saved = tr("Selesai. Ini salinan hasilnya.", "Done. This is the new copy.")
    val failed = tr("Gagal", "Failed")
    val noSign = tr("Buat tanda tangan dulu", "Create a signature first")
    fun message(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
    fun work(success: String = saved, block: () -> Any?) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(block) }
            message(if (result.isSuccess) success else failed)
            if (result.isSuccess) notifyDone(context, success)
            busy = false
            (result.getOrNull() as? File)?.let(onOpen)
        }
    }
    val savedFile = tr("Tersimpan", "Saved")
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) work(savedFile) {
            context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }
    }
    fun share() {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }
    var form by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val noForm = tr("PDF ini tidak punya kolom isian", "This PDF has no form fields")
    fun openForm() {
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { formFields(file) }.getOrNull() }
            if (found.isNullOrEmpty()) message(noForm) else form = found
        }
    }
    form?.let { fields ->
        val values = remember(fields) { mutableStateMapOf(*fields.toTypedArray()) }
        val boxes = remember(fields) { fields.map { it.first }.toSet() }
        AlertDialog(
            onDismissRequest = { form = null },
            title = { Text(tr("Isi formulir", "Fill form")) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    boxes.forEach { name ->
                        OutlinedTextField(values[name].orEmpty(), { values[name] = it }, label = { Text(name) })
                    }
                    Text(tr("Untuk kotak centang, isi 1 untuk mencentang.", "For checkboxes, enter 1 to tick."))
                }
            },
            confirmButton = {
                TextButton({
                    val filled = values.toMap().filter { (name, value) -> value != fields.first { it.first == name }.second }
                    form = null
                    work { fillForm(context, file, filled) }
                }) { Text("OK") }
            }
        )
    }
    ask?.let { kind ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = {
                Text(when (kind) {
                    "wm" -> tr("Teks watermark", "Watermark text")
                    "lock" -> tr("Kata sandi baru", "New password")
                    "name" -> tr("Nama baru", "New name")
                    else -> tr("Pindahkan ke Sampah?", "Move to Trash?")
                })
            },
            text = { if (kind != "delete") OutlinedTextField(input, { input = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = kind == "delete" || input.isNotBlank(), onClick = {
                    val value = input.trim()
                    ask = null
                    when (kind) {
                        "wm" -> work { watermark(context, file, value) }
                        "lock" -> work { protect(context, file, value); null }
                        "name" -> if (file.renameTo(newFile(context, value))) onBack() else message(failed)
                        else -> if (trash(context, file)) onBack() else message(failed)
                    }
                }) { Text("OK") }
            }
        )
    }
    var text by remember(file, index) { mutableStateOf<String?>(null) }
    fun read(bitmap: Bitmap) {
        busy = true
        val page = index
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener {
                if (page == index) {
                    if (it.text.isBlank()) toast(R.string.no_text) else text = it.text
                }
            }
            .addOnFailureListener { toast(R.string.failed) }
            .addOnCompleteListener { busy = false; recognizer.close() }
    }
    text?.let { TextDialog(it) { text = null } }
    val signing = placing
    val current = shown
    if (signing != null && current != null) {
        PlaceSignature(current.first, signing, { placing = null }) { fx, fy, scale ->
            placing = null
            Prefs.page = index
            work { signPdf(context, file, index, signing, fx, fy, scale) }
        }
        return
    }
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize(), Arrangement.spacedBy(8.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                shown?.let { Image(it.first.asImageBitmap(), file.name, Modifier.fillMaxSize()) }
                    ?: Text(tr("Memuat... File bersandi tidak bisa ditampilkan.", "Loading... Locked files cannot be shown."))
            }
            val count = shown?.second ?: 0
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton(onClick = { index-- }, enabled = index > 0) { Text(stringResource(R.string.previous)) }
                Text("${index + 1} / $count")
                TextButton(onClick = { index++ }, enabled = index < count - 1) { Text(stringResource(R.string.next)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val any = online && !busy
            val page = any && count > 0
            fun open(kind: String) { input = ""; ask = kind }
            ToolGrid(listOf(
                Tool(tr("Baca teks", "Read text"), page) { shown?.let { read(it.first) } },
                Tool(tr("Tanda tangani", "Sign"), page) {
                    val signature = runCatching { SignatureStore.load(context) }.getOrNull()
                    if (signature == null) message(noSign) else placing = signature
                },
                Tool(tr("Isi formulir", "Fill form"), page) { openForm() },
                Tool("Watermark", page) { open("wm") },
                Tool(tr("Putar halaman", "Rotate page"), page) { work { rotate(context, file, index) } },
                Tool(tr("Ambil halaman", "Extract page"), page) { work { extractPage(context, file, index) } },
                Tool(tr("Hapus halaman", "Delete page"), page && count > 1) { work { removePage(context, file, index) } },
                Tool(tr("Kompres", "Compress"), page) { work { compress(context, file) } },
                Tool(tr("Kunci sandi", "Lock"), page) { open("lock") },
                Tool(tr("Bagikan", "Share"), any) { share() },
                Tool(tr("Simpan ke HP", "Save to phone"), any) { export.launch(file.name) },
                Tool(tr("Ubah nama", "Rename"), any) { open("name") },
                Tool(tr("Hapus file", "Delete file"), any) { open("delete") }
            ), Modifier.height(208.dp))
        }
    }
}
