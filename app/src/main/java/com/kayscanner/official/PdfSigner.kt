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
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField

fun documents(context: Context): List<File> = root(context).walkTopDown()
    .onEnter { it.name != "trash" && it.name != "history" }
    .filter { it.isFile && it.extension.lowercase() in listOf("pdf", "txt", "docx", "xlsx", "pptx", "csv", "md") }
    .sortedByDescending { it.lastModified() }.toList()

fun newFile(context: Context, name: String, ext: String = "pdf"): File {
    val base = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60).ifBlank { "Dokumen" }
    return free(root(context), base, ext).also { dropHistory(context, it) }
}

fun root(context: Context): File = context.getExternalFilesDir(null) ?: context.filesDir

// Pindahkan dokumen dari versi lama (penyimpanan internal).
fun migrate(context: Context) {
    val old = context.filesDir
    val new = root(context)
    if (old == new) return
    old.listFiles()?.filter { it.name == "folders" || it.name == "trash" || it.extension.lowercase() in listOf("pdf", "txt", "docx", "xlsx", "pptx", "csv", "md") }
        ?.forEach { if (runCatching { it.copyRecursively(File(new, it.name)) }.isSuccess) it.deleteRecursively() }
}

fun importPdf(context: Context, uri: Uri): File {
    val name = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Impor"
    val byType = when (context.contentResolver.getType(uri)) {
        "text/plain" -> "txt"
        "text/csv", "text/comma-separated-values" -> "csv"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        else -> "pdf"
    }
    val ext = name.substringAfterLast('.', byType).lowercase()
    val temp = File(context.cacheDir, "import.tmp")
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        java.security.DigestInputStream(input, digest).use { stream -> temp.outputStream().use { stream.copyTo(it) } }
    }
    val hash = digest.digest().joinToString("") { "%02x".format(it) }
    documents(context).firstOrNull {
        meta(context).getString("src:${it.name}", null) == hash || (it.length() == temp.length() && it.readBytes().contentEquals(temp.readBytes()))
    }?.let { temp.delete(); return it }
    val target = newFile(context, name.substringBeforeLast('.'), ext)
    temp.copyTo(target, overwrite = true)
    temp.delete()
    meta(context).edit().putString("src:${target.name}", hash).apply()
    return target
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

fun render(file: File, index: Int, width: Int = 1200, password: String? = null): Pair<Bitmap, Int> =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        val opened = if (password != null && android.os.Build.VERSION.SDK_INT >= 35)
            PdfRenderer(descriptor, android.graphics.pdf.LoadParams.Builder().setPassword(password).build())
        else PdfRenderer(descriptor)
        opened.use { renderer ->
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
private fun edit(context: Context, source: File, change: (PDDocument) -> Unit): File {
    val temp = File(context.cacheDir, "edit.pdf")
    PDDocument.load(source).use {
        change(it)
        it.save(temp)
    }
    return commit(context, source, temp)
}

fun rotate(context: Context, source: File, i: Int) = edit(context, source) {
    val page = it.getPage(i)
    page.rotation = (page.rotation + 90) % 360
}

fun removePage(context: Context, source: File, i: Int) = edit(context, source) { it.removePage(i) }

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

fun protect(context: Context, source: File, password: String) = edit(context, source) {
    val policy = StandardProtectionPolicy(password, password, AccessPermission())
    policy.encryptionKeyLength = 128
    it.protect(policy)
}

fun lockDocument(context: Context, source: File, password: String) {
    protect(context, source, password)
    File(context.cacheDir, "thumbs").deleteRecursively()
    File(context.cacheDir, "view").deleteRecursively()
    dropHistory(context, source)
    meta(context).edit().remove("text:${source.name}").apply()
}

// Halaman dijadikan gambar JPEG, jadi teks di dalamnya tidak bisa dipilih lagi.
fun compress(context: Context, source: File, width: Int = 1000, quality: Float = 0.6f): File {
    val target = File(context.cacheDir, "compress.pdf")
    PDDocument().use { out ->
        val count = render(source, 0, 100).second
        for (i in 0 until count) {
            Progress.step(i, count)
            val bitmap = render(source, i, width).first
            val box = PDRectangle(595f, 595f * bitmap.height / bitmap.width)
            val page = PDPage(box)
            out.addPage(page)
            val image = JPEGFactory.createFromImage(out, bitmap, quality)
            PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, box.width, box.height) }
        }
        out.save(target)
    }
    return commit(context, source, target)
}

private fun visual(page: PDPage): Triple<PdfMatrix, Float, Float> {
    val box = page.cropBox
    val rotation = (page.rotation + 360) % 360
    val x = box.lowerLeftX
    val y = box.lowerLeftY
    val matrix = when (rotation) {
        90 -> PdfMatrix(0f, 1f, -1f, 0f, x + box.width, y)
        180 -> PdfMatrix(-1f, 0f, 0f, -1f, x + box.width, y + box.height)
        270 -> PdfMatrix(0f, -1f, 1f, 0f, x, y + box.height)
        else -> PdfMatrix(1f, 0f, 0f, 1f, x, y)
    }
    val sideways = rotation == 90 || rotation == 270
    return Triple(matrix, if (sideways) box.height else box.width, if (sideways) box.width else box.height)
}

// Menggambar mengikuti arah halaman yang terlihat, termasuk halaman yang diputar.
private fun stamp(document: PDDocument, i: Int, bitmap: Bitmap, scale: Float, opacity: Float, fx: Float, fy: Float, maxHeight: Float = 0.15f) {
    val page = document.getPage(i)
    val (matrix, w, h) = visual(page)
    var width = w * scale
    var height = width * bitmap.height / bitmap.width
    if (height > h * maxHeight) { width *= h * maxHeight / height; height = h * maxHeight }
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

fun signPdf(context: Context, source: File, i: Int, signature: Bitmap, fx: Float, fy: Float, scale: Float, all: Boolean = false) =
    edit(context, source) { document ->
        val pages = if (all) 0 until document.numberOfPages else i..i
        for (page in pages) stamp(document, page, signature, scale, 1f, fx, fy)
    }

fun textBitmap(text: String): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 120f; color = Color.RED }
    val bitmap = Bitmap.createBitmap(paint.measureText(text).toInt() + 20, 160, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawText(text, 10f, 120f, paint)
    return bitmap
}

fun watermark(context: Context, source: File, mark: Bitmap, fx: Float, fy: Float, scale: Float, opacity: Float, angle: Float, tiled: Boolean) =
    edit(context, source) { document ->
        var bitmap = Bitmap.createBitmap(mark, 0, 0, mark.width, mark.height, android.graphics.Matrix().apply { postRotate(angle) }, true)
        if (tiled) {
            val sheet = Bitmap.createBitmap(1000, 1414, Bitmap.Config.ARGB_8888)
            val w = 1000 * scale * 0.6f
            val h = w * bitmap.height / bitmap.width
            for (row in 0..3) for (column in 0..2) {
                val x = column * 333f + (333 - w) / 2
                val y = row * 353f + (353 - h) / 2
                Canvas(sheet).drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            bitmap = sheet
        }
        for (i in 0 until document.numberOfPages) {
            if (tiled) stamp(document, i, bitmap, 1f, opacity, 0.5f, 0.5f, 1f)
            else stamp(document, i, bitmap, scale, opacity, fx, fy, 0.5f)
        }
    }

// Menambah lapisan teks tak terlihat di atas gambar halaman. Hanya huruf Latin.
fun makeSearchable(context: Context, source: File): File {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val all = StringBuilder()
    val target = edit(context, source) { document ->
        for (i in 0 until document.numberOfPages) {
            Progress.step(i, document.numberOfPages)
            val bitmap = render(source, i, 1600).first
            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
            all.appendLine(result.text)
            val (matrix, w, h) = visual(document.getPage(i))
            val k = w / bitmap.width
            PDPageContentStream(document, document.getPage(i), PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                stream.transform(matrix)
                result.textBlocks.flatMap { it.lines }.forEach { line ->
                    val box = line.boundingBox ?: return@forEach
                    val text = line.text.filter { it.code in 32..126 || it.code in 160..255 }
                    val units = if (text.isBlank()) 0f else PDType1Font.HELVETICA.getStringWidth(text) / 1000
                    if (units > 0f) {
                        stream.beginText()
                        stream.setRenderingMode(RenderingMode.NEITHER)
                        stream.setFont(PDType1Font.HELVETICA, box.width() * k / units)
                        stream.newLineAtOffset(box.left * k, h - box.bottom * k)
                        stream.showText(text)
                        stream.endText()
                    }
                }
            }
        }
    }
    recognizer.close()
    meta(context).edit().putString("text:${target.name}", all.toString()).apply()
    return target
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

fun fillForm(context: Context, source: File, values: Map<String, String>) = edit(context, source) { document ->
    val form = document.documentCatalog.acroForm!!
    values.forEach { (name, value) ->
        when (val field = form.getField(name)) {
            is PDTextField -> field.setValue(value)
            is PDCheckBox -> if (value == "1") field.check() else field.unCheck()
        }
    }
}

fun annotate(context: Context, source: File, i: Int, overlay: Bitmap) =
    edit(context, source) { stamp(it, i, overlay, 1f, 1f, 0.5f, 0.5f, 1f) }

fun movePage(context: Context, source: File, i: Int, target: Int) = edit(context, source) {
    val page = it.getPage(i)
    it.removePage(i)
    if (target < it.numberOfPages) it.pages.insertBefore(page, it.getPage(target)) else it.addPage(page)
}

fun splitAll(context: Context, source: File) {
    val count = render(source, 0, 100).second
    for (i in 0 until count) { Progress.step(i, count); extractPage(context, source, i) }
}

fun toImages(context: Context, source: File, tree: Uri) {
    val resolver = context.contentResolver
    val folder = android.provider.DocumentsContract.buildDocumentUriUsingTree(
        tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
    val count = render(source, 0, 100).second
    for (i in 0 until count) {
        Progress.step(i, count)
        val target = android.provider.DocumentsContract.createDocument(
            resolver, folder, "image/jpeg", "${source.nameWithoutExtension}_${i + 1}.jpg")!!
        resolver.openOutputStream(target)!!.use { render(source, i, 1600).first.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
}

// Depan dan belakang kartu dalam satu lembar A4, seukuran kartu asli (85,6 x 54 mm).
fun idCard(context: Context, uris: List<Uri>) {
    require(uris.size == 2)
    val pdf = PdfDocument()
    try {
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        uris.forEachIndexed { i, uri ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2
            }
            val image = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options)!! }
            val scale = minOf(243f / image.width, 153f / image.height)
            val w = image.width * scale
            val top = 120f + i * 190f
            page.canvas.drawBitmap(image, null, RectF((595 - w) / 2, top, (595 + w) / 2, top + image.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        pdf.finishPage(page)
        newFile(context, "Kartu").outputStream().use { pdf.writeTo(it) }
    } finally { pdf.close() }
}

fun isLocked(source: File): Boolean = try {
    PDDocument.load(source).use { false }
} catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
    true
} catch (e: Throwable) {
    false
}

// Membuka salinan sementara untuk dilihat. File asli tidak diubah dan tetap terkunci.
fun unlock(context: Context, source: File, password: String): File {
    val temp = File(context.cacheDir, "view/${source.name}")
    temp.parentFile?.mkdirs()
    PDDocument.load(source, password).use {
        // Sandi diabaikan pada file tanpa enkripsi, jadi tolak file seperti itu
        require(password.isNotEmpty() && it.isEncrypted) { "File ini tidak memakai sandi" }
        it.isAllSecurityToBeRemoved = true
        it.save(temp)
    }
    return temp
}

// Untuk file yang terenkripsi tetapi memang bisa dibuka tanpa sandi. File bersandi akan ditolak.
fun plainCopy(context: Context, source: File): File {
    val temp = File(context.cacheDir, "view/${source.name}")
    temp.parentFile?.mkdirs()
    PDDocument.load(source).use {
        it.isAllSecurityToBeRemoved = true
        it.save(temp)
    }
    return temp
}
