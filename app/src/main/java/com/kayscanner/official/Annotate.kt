package com.kayscanner.official

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

@Composable
fun Annotate(page: Bitmap, onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    val overlay = remember { Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888) }
    val image = remember { overlay.asImageBitmap() }
    var version by remember { mutableIntStateOf(0) }
    var mode by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    BackHandler { onCancel() }
    fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = if (mode == 1) 0x66FFD600 else 0xFFD32F2F.toInt()
        strokeWidth = page.width * if (mode == 1) 0.03f else 0.005f
        textSize = page.width * 0.035f
        // Stabilo tidak menumpuk jadi gelap
        if (mode == 1) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(tr("Pena", "Pen"), tr("Stabilo", "Highlight"), tr("Teks", "Text")).forEachIndexed { i, label ->
                FilterChip(mode == i, { mode = i }, { Text(label) })
            }
        }
        if (mode == 2) OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(tr("Tulis, lalu ketuk halaman", "Type, then tap the page")) })
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val ratio = page.width.toFloat() / page.height
            val width = minOf(maxWidth, maxHeight * ratio)
            Box(Modifier.size(width, width / ratio)) {
                Image(page.asImageBitmap(), null, Modifier.fillMaxSize())
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(mode, text) {
                            if (mode == 2) detectTapGestures {
                                val k = page.width.toFloat() / size.width
                                android.graphics.Canvas(overlay).drawText(text, it.x * k, it.y * k, paint())
                                version++
                            } else detectDragGestures { change, drag ->
                                change.consume()
                                val k = page.width.toFloat() / size.width
                                val to: Offset = change.position
                                val from = to - drag
                                android.graphics.Canvas(overlay).drawLine(from.x * k, from.y * k, to.x * k, to.y * k, paint())
                                version++
                            }
                        }
                ) {
                    version.let { drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onCancel) { Text(tr("Batal", "Cancel")) }
            TextButton({ overlay.eraseColor(0); version++ }) { Text(tr("Hapus semua", "Clear")) }
            Button({ onDone(overlay) }, enabled = version > 0) { Text(tr("Simpan", "Save")) }
        }
    }
}
