package com.kayscanner.official

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

@Composable
fun PlaceSignature(page: Bitmap, signature: Bitmap, onCancel: () -> Unit, onPick: (Bitmap) -> Unit, onPlace: (Float, Float, Float, Boolean) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var everyPage by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(SignatureStore.all(context)) }
    var current by remember { mutableStateOf(saved.lastOrNull()) }
    var words by remember { mutableStateOf("") }
    var fx by remember { mutableFloatStateOf(0.7f) }
    var fy by remember { mutableFloatStateOf(0.8f) }
    var scale by remember { mutableFloatStateOf(0.3f) }
    BackHandler { onCancel() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text(tr("Ketuk atau geser ke tempat tanda tangan", "Tap or drag to place the signature"))
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            saved.forEachIndexed { i, item ->
                FilterChip(current == item, {
                    runCatching { SignatureStore.load(context, item) }.getOrNull()?.let { current = item; onPick(it) }
                }, { Text("TTD ${i + 1}") })
            }
            AssistChip({
                current = null
                onPick(textBitmap(java.text.DateFormat.getDateInstance().format(java.util.Date())))
            }, { Text(tr("Tanggal", "Date")) })
            current?.let { item -> AssistChip({ item.delete(); saved = SignatureStore.all(context); current = null }, { Text(tr("Hapus TTD", "Delete")) }) }
        }
        OutlinedTextField(words, {
            words = it.take(30)
            if (words.isNotBlank()) { current = null; onPick(textBitmap(words)) }
        }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Stempel teks (nama toko, paraf)", "Text stamp")) })
        FilterChip(everyPage, { everyPage = !everyPage }, { Text(tr("Semua halaman", "All pages")) })
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val ratio = page.width.toFloat() / page.height
            val width = minOf(maxWidth, maxHeight * ratio)
            val height = width / ratio
            var signWidth = width * scale
            var signHeight = signWidth * (signature.height.toFloat() / signature.width)
            if (signHeight > height * 0.15f) {
                signWidth *= (height * 0.15f) / signHeight
                signHeight = height * 0.15f
            }
            Box(
                Modifier.size(width, height)
                    .pointerInput(Unit) {
                        fun move(at: Offset) {
                            fx = (at.x / size.width).coerceIn(0f, 1f)
                            fy = (at.y / size.height).coerceIn(0f, 1f)
                        }
                        detectTapGestures { move(it) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            fx = (change.position.x / size.width).coerceIn(0f, 1f)
                            fy = (change.position.y / size.height).coerceIn(0f, 1f)
                        }
                    }
            ) {
                Image(page.asImageBitmap(), null, Modifier.fillMaxSize())
                Image(
                    signature.asImageBitmap(), null,
                    Modifier.offset(
                        (width * fx - signWidth / 2).coerceIn(0.dp, width - signWidth),
                        (height * fy - signHeight / 2).coerceIn(0.dp, height - signHeight)
                    ).size(signWidth, signHeight).border(1.dp, MaterialTheme.colorScheme.primary),
                    contentScale = ContentScale.FillBounds
                )
            }
        }
        Text(tr("Ukuran", "Size"))
        Slider(scale, { scale = it }, valueRange = 0.15f..0.6f)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onCancel, Modifier.weight(1f)) { Text(tr("Batal", "Cancel")) }
            Button({ onPlace(fx, fy, scale, everyPage) }, Modifier.weight(1f)) { Text(tr("Tempel", "Apply")) }
        }
    }
}
