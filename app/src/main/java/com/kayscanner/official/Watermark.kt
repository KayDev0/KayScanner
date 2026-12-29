package com.kayscanner.official

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class Mark(val bitmap: Bitmap, val fx: Float, val fy: Float, val scale: Float, val opacity: Float, val angle: Float, val tiled: Boolean)

@Composable
fun WatermarkDialog(onClose: () -> Unit, onApply: (Mark) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("SALINAN") }
    var logo by remember { mutableStateOf<Bitmap?>(null) }
    var place by remember { mutableIntStateOf(0) }
    var scale by remember { mutableFloatStateOf(0.6f) }
    var opacity by remember { mutableFloatStateOf(0.3f) }
    var angle by remember { mutableFloatStateOf(-30f) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) logo = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 800) inSampleSize *= 2
            }
            context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()
    }
    val places = listOf(tr("Tengah", "Center"), tr("Kiri atas", "Top left"), tr("Kanan atas", "Top right"),
        tr("Kiri bawah", "Bottom left"), tr("Kanan bawah", "Bottom right"), tr("Berulang", "Tiled"))
    val points = listOf(0.5f to 0.5f, 0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f, 0.5f to 0.5f)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Watermark") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(text, { text = it; logo = null }, label = { Text(tr("Teks", "Text")) })
                Row {
                    listOf(tr("SALINAN", "COPY"), tr("RAHASIA", "CONFIDENTIAL")).forEach { preset -> TextButton({ text = preset; logo = null }) { Text(preset) } }
                }
                val verify = tr("Hanya untuk verifikasi", "For verification only")
                TextButton({ text = verify; logo = null }) { Text(verify) }
                OutlinedButton({ pick.launch("image/*") }) { Text(if (logo == null) tr("Pakai logo", "Use a logo") else tr("Logo dipilih", "Logo selected")) }
                TextButton({ place = (place + 1) % places.size }) { Text(tr("Posisi: ", "Position: ") + places[place]) }
                Text(tr("Ukuran", "Size")); Slider(scale, { scale = it }, valueRange = 0.2f..0.9f)
                Text(tr("Transparansi", "Opacity")); Slider(opacity, { opacity = it }, valueRange = 0.1f..1f)
                Text(tr("Rotasi", "Rotation")); Slider(angle, { angle = it }, valueRange = -90f..90f)
            }
        },
        confirmButton = {
            TextButton(enabled = logo != null || text.isNotBlank(), onClick = {
                val (x, y) = points[place]
                onApply(Mark(logo ?: textBitmap(text), x, y, scale, opacity, angle, place == 5))
            }) { Text("OK") }
        }
    )
}
