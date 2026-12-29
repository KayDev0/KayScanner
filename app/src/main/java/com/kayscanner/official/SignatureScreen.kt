package com.kayscanner.official

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity

@Composable
fun SignatureScreen(online: Boolean, onBack: () -> Unit) {
    val lines = remember { mutableStateListOf<Pair<Offset, Offset>>() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val stroke = with(LocalDensity.current) { 3.dp.toPx() }
    var mode by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var blue by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val ink = if (blue) Color(0xFF1D3FBF) else Color(0xFF141A2E)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) picture = runCatching { SignatureStore.photo(context, uri, ink.toArgb()) }.getOrNull()
    }
    val savedHint = tr("Tersimpan. Buka PDF lalu ketuk Tanda tangani.", "Saved. Open a PDF and tap Sign.")
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Text(stringResource(R.string.sign), style = MaterialTheme.typography.headlineSmall)
            if (!online) Text(stringResource(R.string.read_only))
            Row(Modifier.fillMaxWidth().glass().padding(4.dp)) {
                listOf(tr("Gambar", "Draw"), tr("Foto", "Photo"), tr("Ketik", "Type")).forEachIndexed { i, label ->
                    if (mode == i) Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(label) }
                    else TextButton(onClick = { mode = i }, modifier = Modifier.weight(1f)) { Text(label) }
                }
            }
            if (mode == 0) {
            Canvas(
                Modifier.fillMaxWidth().height(240.dp).background(Color.White, RoundedCornerShape(20.dp)).clipToBounds()
                    .onSizeChanged { size = it }
                    .pointerInput(online) {
                        if (online) detectDragGestures { change, drag ->
                            change.consume()
                            lines.add(change.position - drag to change.position)
                        }
                    }
            ) {
                lines.forEach { (a, b) -> drawLine(ink, a, b, strokeWidth = 3.dp.toPx()) }
            }
            }
            if (mode == 1) {
                OutlinedButton(onClick = { picker.launch("image/*") }, Modifier.fillMaxWidth()) {
                    Text(tr("Pilih foto tanda tangan", "Pick signature photo"))
                }
                picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(200.dp).background(Color.White)) }
            }
            if (mode == 2) OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("Nama", "Name")) })
            Row(Modifier.fillMaxWidth().glass().padding(12.dp), Arrangement.SpaceBetween) {
                TextButton(onClick = { blue = !blue; picture = null }) {
                    Text(tr("Warna: ", "Color: ") + if (blue) tr("Biru", "Blue") else tr("Hitam", "Black"))
                }
                TextButton(onClick = { lines.clear(); name = ""; picture = null }) { Text(stringResource(R.string.clear)) }
            }
            Text(tr("Tanda tangan visual, bukan tanda tangan elektronik tersertifikasi.", "A visual signature, not a certified electronic one."),
                style = MaterialTheme.typography.bodySmall)
            val filled = when (mode) { 0 -> lines.isNotEmpty(); 1 -> picture != null; else -> name.isNotBlank() }
            Button(
                enabled = online && filled, modifier = Modifier.fillMaxWidth().height(52.dp),
                onClick = {
                    when (mode) {
                        0 -> SignatureStore.save(context, lines, size, stroke, ink.toArgb())
                        1 -> picture?.let { SignatureStore.store(context, it) }
                        else -> SignatureStore.store(context, SignatureStore.typed(name, ink.toArgb()))
                    }
                    android.widget.Toast.makeText(context, savedHint, android.widget.Toast.LENGTH_LONG).show()
                    onBack()
                }
            ) { Text(stringResource(R.string.save)) }
        }
    }
}
