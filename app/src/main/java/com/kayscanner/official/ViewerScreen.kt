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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun render(file: File, index: Int): Pair<Bitmap, Int> =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            val count = renderer.pageCount
            renderer.openPage(index).use { page ->
                val width = 1200
                val bitmap = Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to count
            }
        }
    }

@Composable
fun ViewerScreen(file: File, online: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by rememberSaveable(file.path) { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val shown by produceState<Pair<Bitmap, Int>?>(null, file, index) {
        value = withContext(Dispatchers.IO) { runCatching { render(file, index) }.getOrNull() }
    }
    fun toast(id: Int) = Toast.makeText(context, id, Toast.LENGTH_SHORT).show()
    fun sign() {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    SignatureStore.load(context)?.let { signPdf(context, file, index, it) }
                }
            }
            toast(
                if (result.isFailure) R.string.failed
                else if (result.getOrNull() == null) R.string.no_signature
                else R.string.signed
            )
            busy = false
        }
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
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize(), Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                shown?.let { Image(it.first.asImageBitmap(), file.name, Modifier.fillMaxSize()) }
            }
            val count = shown?.second ?: 0
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton(onClick = { index-- }, enabled = index > 0) { Text(stringResource(R.string.previous)) }
                Text("${index + 1} / $count")
                TextButton(onClick = { index++ }, enabled = index < count - 1) { Text(stringResource(R.string.next)) }
            }
            OutlinedButton(
                onClick = { shown?.let { read(it.first) } },
                enabled = online && !busy && shown != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.read_text)) }
            Button(onClick = ::sign, enabled = online && !busy && count > 0, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sign_page))
            }
        }
    }
}
