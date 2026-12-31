package com.kayscanner.official

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.*
import android.text.style.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Word atau teks ke PDF A4, dengan tebal, miring, dan judul. Tabel dan gambar belum ikut.
fun textToPdf(context: Context, name: String, text: String): File {
    val styled = SpannableStringBuilder()
    var bold = false
    var italic = false
    var heading = false
    for (c in text) when (c) {
        BOLD -> bold = !bold
        ITALIC -> italic = !italic
        HEADING -> heading = true
        else -> {
            val at = styled.length
            styled.append(c)
            val style = (if (bold || heading) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
            if (style != 0) styled.setSpan(StyleSpan(style), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (heading) styled.setSpan(RelativeSizeSpan(1.4f), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (c == '\n') { bold = false; italic = false; heading = false }
        }
    }
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
    val layout = StaticLayout.Builder.obtain(styled, 0, styled.length, paint, 495).setLineSpacing(3f, 1f).build()
    val pdf = PdfDocument()
    var line = 0
    var number = 1
    while (line < layout.lineCount) {
        val top = layout.getLineTop(line)
        var end = line + 1
        while (end < layout.lineCount && layout.getLineBottom(end) - top <= 742) end++
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number++).create())
        page.canvas.translate(50f, 50f - top)
        page.canvas.clipRect(0, top, 495, layout.getLineBottom(end - 1))
        layout.draw(page.canvas)
        pdf.finishPage(page)
        line = end
    }
    val target = newFile(context, name)
    target.outputStream().use { pdf.writeTo(it) }
    pdf.close()
    return target
}

class Line(val name: String, val qty: Long, val price: Long)

private fun rupiah(n: Long) = "Rp " + NumberFormat.getIntegerInstance(Locale("id", "ID")).format(n)

fun invoicePdf(context: Context, title: String, shop: String, customer: String, lines: List<Line>): File {
    val date = java.text.DateFormat.getDateInstance().format(java.util.Date())
    val body = StringBuilder("$HEADING$title\n$shop\n\n$customer\n$date\n\n")
    lines.forEach { body.append("$BOLD${it.name}$BOLD\n${it.qty} x ${rupiah(it.price)} = ${rupiah(it.qty * it.price)}\n\n") }
    body.append("${HEADING}TOTAL ${rupiah(lines.sumOf { it.qty * it.price })}\n\n\n($shop)")
    return textToPdf(context, "${title}_$customer", body.toString())
}

@Composable
fun InvoiceDialog(onClose: () -> Unit, onMade: (File) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var receipt by remember { mutableStateOf(false) }
    var shop by remember { mutableStateOf(meta(context).getString("shop", "").orEmpty()) }
    val customers = remember { meta(context).getStringSet("customers", emptySet()).orEmpty().sorted() }
    var customer by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf(Triple("", "1", "")) }
    val valid = lines.mapNotNull { (n, q, p) ->
        val qty = q.toLongOrNull()
        val price = p.toLongOrNull()
        if (n.isBlank() || qty == null || price == null) null else Line(n, qty, price)
    }
    val title = if (receipt) tr("KUITANSI", "RECEIPT") else "INVOICE"
    val toLabel = tr("Kepada", "To")
    val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                FilterChip(receipt, { receipt = !receipt }, { Text(tr("Jadikan kuitansi", "Make a receipt")) })
                OutlinedTextField(shop, { shop = it }, label = { Text(tr("Nama toko / pengirim", "Shop / sender")) })
                OutlinedTextField(customer, { customer = it }, label = { Text(toLabel) })
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    customers.forEach { known -> TextButton({ customer = known }) { Text(known) } }
                }
                lines.forEachIndexed { i, (name, qty, price) ->
                    OutlinedTextField(name, { lines[i] = Triple(it, qty, price) }, label = { Text(tr("Barang ", "Item ") + (i + 1)) })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(qty, { lines[i] = Triple(name, it.filter(Char::isDigit).take(6), price) }, Modifier.weight(1f),
                            label = { Text(tr("Jml", "Qty")) }, keyboardOptions = digits)
                        OutlinedTextField(price, { lines[i] = Triple(name, qty, it.filter(Char::isDigit).take(11)) }, Modifier.weight(2f),
                            label = { Text(tr("Harga", "Price")) }, keyboardOptions = digits)
                    }
                }
                TextButton({ lines.add(Triple("", "1", "")) }) { Text(tr("+ Barang", "+ Item")) }
                Text("Total: " + rupiah(valid.sumOf { it.qty * it.price }))
            }
        },
        confirmButton = {
            TextButton(enabled = valid.size == lines.size && shop.isNotBlank(), onClick = {
                meta(context).edit().putString("shop", shop)
                    .putStringSet("customers", if (customer.isBlank()) customers.toSet() else customers.toSet() + customer).apply()
                onMade(invoicePdf(context, title, shop, "$toLabel: $customer", valid))
            }) { Text(tr("Buat PDF", "Create PDF")) }
        },
        dismissButton = { TextButton(onClose) { Text(tr("Batal", "Cancel")) } }
    )
}

fun arrange(context: Context, source: File, order: List<Int>) {
    val temp = File(context.cacheDir, "arrange.pdf")
    PDDocument.load(source).use { document ->
        val pages = order.map { document.getPage(it) }
        while (document.numberOfPages > 0) document.removePage(0)
        pages.forEach { document.addPage(it) }
        document.save(temp)
    }
    commit(context, source, temp)
}

@Composable
fun Organizer(file: File, onCancel: () -> Unit, onSave: (List<Int>) -> Unit) {
    val count = remember { runCatching { render(file, 0, 50).second }.getOrDefault(0) }
    val order = remember { mutableStateListOf<Int>().apply { addAll(0 until count) } }
    var selected by remember { mutableIntStateOf(-1) }
    fun move(step: Int) {
        val at = order.indexOf(selected)
        if (at >= 0 && at + step in order.indices) order.add(at + step, order.removeAt(at))
    }
    BackHandler { onCancel() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Text(tr("Ketuk halaman, lalu geser atau hapus", "Tap a page, then move or delete it"))
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(order, key = { it }) { page ->
                val picture by produceState<Bitmap?>(null, page) {
                    value = withContext(Dispatchers.IO) { runCatching { render(file, page, 240).first }.getOrNull() }
                }
                Column(Modifier.border(if (selected == page) 3.dp else 1.dp, if (selected == page) MaterialTheme.colorScheme.primary else UiColor.Gray)
                    .clickable { selected = page }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(140.dp)) } ?: Spacer(Modifier.height(140.dp))
                    Text("${page + 1}")
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            TextButton({ move(-1) }, enabled = selected >= 0) { Text("◀") }
            TextButton({ move(1) }, enabled = selected >= 0) { Text("▶") }
            TextButton({ order.remove(selected); selected = -1 }, enabled = selected >= 0 && order.size > 1) { Text(tr("Hapus", "Delete")) }
            TextButton(onCancel) { Text(tr("Batal", "Cancel")) }
            Button({ onSave(order.toList()) }) { Text(tr("Simpan", "Save")) }
        }
    }
}

// Semua halaman dijadikan gambar di file baru, sehingga teks dan data di bawah kotak benar-benar hilang.
fun redact(context: Context, source: File, boxes: Map<Int, List<RectF>>): File {
    val target = newFile(context, "${source.nameWithoutExtension}_sensor")
    PDDocument().use { out ->
        val count = render(source, 0, 50).second
        for (i in 0 until count) {
            Progress.step(i, count)
            val bitmap = render(source, i, 1600).first
            val canvas = Canvas(bitmap)
            val black = Paint().apply { color = Color.BLACK }
            boxes[i].orEmpty().forEach {
                canvas.drawRect(it.left * bitmap.width, it.top * bitmap.height, it.right * bitmap.width, it.bottom * bitmap.height, black)
            }
            val size = PDRectangle(595f, 595f * bitmap.height / bitmap.width)
            val page = PDPage(size)
            out.addPage(page)
            val image = JPEGFactory.createFromImage(out, bitmap, 0.85f)
            PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, size.width, size.height) }
        }
        out.save(target)
    }
    return target
}

@Composable
fun Redact(file: File, start: Int, onCancel: () -> Unit, onSave: (Map<Int, List<RectF>>) -> Unit) {
    var index by remember { mutableIntStateOf(start) }
    val boxes = remember { mutableStateMapOf<Int, List<RectF>>() }
    var drag by remember { mutableStateOf<RectF?>(null) }
    val shown by produceState<Pair<Bitmap, Int>?>(null, index) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { render(file, index) }.getOrNull() }
    }
    BackHandler { onCancel() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Text(tr("Geser untuk menutup data. Hasilnya file baru untuk dibagikan.", "Drag to cover data. The result is a new file to share."))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val page = shown?.first ?: return@BoxWithConstraints
            val ratio = page.width.toFloat() / page.height
            val width = minOf(maxWidth, maxHeight * ratio)
            Box(Modifier.size(width, width / ratio)) {
                Image(page.asImageBitmap(), null, Modifier.fillMaxSize())
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().pointerInput(index) {
                    var from = Offset.Zero
                    detectDragGestures(
                        onDragStart = { from = it },
                        onDragEnd = { drag?.let { boxes[index] = boxes[index].orEmpty() + it }; drag = null }
                    ) { change, _ ->
                        change.consume()
                        val to = change.position
                        drag = RectF(
                            (minOf(from.x, to.x) / size.width).coerceIn(0f, 1f), (minOf(from.y, to.y) / size.height).coerceIn(0f, 1f),
                            (maxOf(from.x, to.x) / size.width).coerceIn(0f, 1f), (maxOf(from.y, to.y) / size.height).coerceIn(0f, 1f))
                    }
                }) {
                    (boxes[index].orEmpty() + listOfNotNull(drag)).forEach {
                        drawRect(UiColor.Black, Offset(it.left * size.width, it.top * size.height), Size(it.width() * size.width, it.height() * size.height))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton({ index-- }, enabled = index > 0) { Text("◀") }
            Text("${index + 1} / ${shown?.second ?: "…"}")
            TextButton({ index++ }, enabled = index < (shown?.second ?: 0) - 1) { Text("▶") }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            TextButton(onCancel) { Text(tr("Batal", "Cancel")) }
            TextButton({ boxes.remove(index) }) { Text(tr("Bersihkan", "Clear page")) }
            Button({ onSave(boxes.toMap()) }, enabled = boxes.isNotEmpty()) { Text(tr("Buat file", "Create file")) }
        }
    }
}
