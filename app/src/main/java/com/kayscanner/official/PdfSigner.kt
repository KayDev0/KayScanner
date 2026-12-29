package com.kayscanner.official

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import java.io.File
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField

fun documents(context: Context): List<File> = context.filesDir.walkTopDown()
    .onEnter { it.name != "trash" }
    .filter { it.isFile && it.extension.lowercase() in listOf("pdf", "txt", "docx", "xlsx", "pptx", "csv", "md") }
    .sortedByDescending { it.lastModified() }.toList()

fun newFile(context: Context, name: String, ext: String = "pdf"): File {
    val base = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60).ifBlank { "Dokumen" }
    return free(context.filesDir, base, ext)
}

fun importPdf(context: Context, uri: Uri) {
    val name = context.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
    } ?: "Impor"
    context.contentResolver.openInputStream(uri)!!.use { input ->
        newFile(context, name.substringBeforeLast('.'), name.substringAfterLast('.', "pdf").lowercase()).outputStream().use { input.copyTo(it) }
    }
}

fun imagesToPdf(context: Context, uris: List<Uri>) {
    val pdf = PdfDocument()
    try {
        uris.forEachIndexed { i, uri ->
            // ImageDecoder baru ada di API 28, jadi pakai BitmapFactory (orientasi EXIF belum dibaca)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 2000) inSampleSize *= 2
            }
            val image = context.contentResolver.openInputStream(uri)!!.use {
                BitmapFactory.decodeStream(it, null, options)!!
            }
            val height = 595 * image.height / image.width
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, height, i + 1).create())
            page.canvas.drawBitmap(image, null, Rect(0, 0, 595, height), Paint(Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
        }
        newFile(context, "Gambar").outputStream().use { pdf.writeTo(it) }
    } finally { pdf.close() }
}

fun render(file: File, index: Int, width: Int = 1200): Pair<Bitmap, Int> =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            val count = renderer.pageCount
            renderer.openPage(index).use { page ->
                val bitmap = Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to count
            }
        }
    }

fun merge(context: Context, files: List<File>) {
    val merger = PDFMergerUtility()
    files.forEach { merger.addSource(it) }
    merger.destinationFileName = newFile(context, "Gabungan").path
    merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
}

// Menyimpan hasil perubahan sebagai salinan, file asli tetap utuh.
private fun edit(context: Context, source: File, suffix: String, change: (PDDocument) -> Unit): File {
    val target = newFile(context, "${source.nameWithoutExtension}_$suffix")
    PDDocument.load(source).use {
        change(it)
        it.save(target)
    }
    return target
}

fun rotate(context: Context, source: File, i: Int) = edit(context, source, "putar") {
    val page = it.getPage(i)
    page.rotation = (page.rotation + 90) % 360
}

fun removePage(context: Context, source: File, i: Int) = edit(context, source, "hapus") { it.removePage(i) }

fun extractPage(context: Context, source: File, i: Int): File {
    val target = newFile(context, "${source.nameWithoutExtension}_hal${i + 1}")
    PDDocument.load(source).use { document ->
        PDDocument().use { out ->
            out.importPage(document.getPage(i))
            out.save(target)
        }
    }
    return target
}

fun protect(context: Context, source: File, password: String) = edit(context, source, "terkunci") {
    val policy = StandardProtectionPolicy(password, password, AccessPermission())
    policy.encryptionKeyLength = 128
    it.protect(policy)
}

// Halaman dijadikan gambar JPEG, jadi teks di dalamnya tidak bisa dipilih lagi.
fun compress(context: Context, source: File): File {
    val target = newFile(context, "${source.nameWithoutExtension}_kompres")
    PDDocument().use { out ->
        val count = render(source, 0, 100).second
        for (i in 0 until count) {
            val bitmap = render(source, i, 1000).first
            val box = PDRectangle(595f, 595f * bitmap.height / bitmap.width)
            val page = PDPage(box)
            out.addPage(page)
            val image = JPEGFactory.createFromImage(out, bitmap, 0.6f)
            PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, box.width, box.height) }
        }
        out.save(target)
    }
    return target
}

// Menggambar mengikuti arah halaman yang terlihat, termasuk halaman yang diputar.
private fun stamp(document: PDDocument, i: Int, bitmap: Bitmap, scale: Float, opacity: Float, fx: Float, fy: Float) {
    val page = document.getPage(i)
    val box = page.cropBox
    val rotation = (page.rotation + 360) % 360
    val sideways = rotation == 90 || rotation == 270
    val w = if (sideways) box.height else box.width
    val h = if (sideways) box.width else box.height
    var width = w * scale
    var height = width * bitmap.height / bitmap.width
    if (height > h * 0.15f) { width *= h * 0.15f / height; height = h * 0.15f }
    val x = box.lowerLeftX
    val y = box.lowerLeftY
    val matrix = when (rotation) {
        90 -> PdfMatrix(0f, 1f, -1f, 0f, x + box.width, y)
        180 -> PdfMatrix(-1f, 0f, 0f, -1f, x + box.width, y + box.height)
        270 -> PdfMatrix(0f, -1f, 1f, 0f, x, y + box.height)
        else -> PdfMatrix(1f, 0f, 0f, 1f, x, y)
    }
    val image = LosslessFactory.createFromImage(document, bitmap)
    PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
        it.transform(matrix)
        val state = PDExtendedGraphicsState()
        state.nonStrokingAlphaConstant = opacity
        it.setGraphicsStateParameters(state)
        // fx dan fy: titik tengah, dihitung dari kiri atas halaman
        val left = (w * fx - width / 2).coerceIn(0f, maxOf(0f, w - width))
        val top = (h * fy - height / 2).coerceIn(0f, maxOf(0f, h - height))
        it.drawImage(image, left, h - top - height, width, height)
    }
}

fun signPdf(context: Context, source: File, i: Int, signature: Bitmap, fx: Float, fy: Float, scale: Float) =
    edit(context, source, "ttd") { stamp(it, i, signature, scale, 1f, fx, fy) }

fun watermark(context: Context, source: File, text: String) = edit(context, source, "wm") {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 120f; color = Color.RED }
    val bitmap = Bitmap.createBitmap(paint.measureText(text).toInt() + 20, 160, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawText(text, 10f, 120f, paint)
    for (i in 0 until it.numberOfPages) stamp(it, i, bitmap, 0.8f, 0.3f, 0.5f, 0.5f)
}

// Hanya kolom teks dan kotak centang. Nilai centang: "1" atau kosong.
fun formFields(source: File): List<Pair<String, String>> = PDDocument.load(source).use { document ->
    document.documentCatalog.acroForm?.fieldTree?.mapNotNull {
        when (it) {
            is PDTextField -> it.fullyQualifiedName to it.valueAsString
            is PDCheckBox -> it.fullyQualifiedName to if (it.isChecked) "1" else ""
            else -> null
        }
    }.orEmpty()
}

fun fillForm(context: Context, source: File, values: Map<String, String>) = edit(context, source, "isi") { document ->
    val form = document.documentCatalog.acroForm!!
    values.forEach { (name, value) ->
        when (val field = form.getField(name)) {
            is PDTextField -> field.setValue(value)
            is PDCheckBox -> if (value == "1") field.check() else field.unCheck()
        }
    }
}
