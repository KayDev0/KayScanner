package com.kayscanner.official

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File

// Menempel di kanan bawah halaman, hasilnya salinan baru. Belum menangani halaman yang diputar.
fun signPdf(context: Context, source: File, pageIndex: Int, signature: Bitmap): File {
    PDFBoxResourceLoader.init(context.applicationContext)
    val target = File(source.parentFile, "${source.nameWithoutExtension}_ttd_${System.currentTimeMillis()}.pdf")
    PDDocument.load(source).use { document ->
        val page = document.getPage(pageIndex)
        val box = page.cropBox
        var width = box.width * 0.3f
        var height = width * signature.height / signature.width
        val maxHeight = box.height * 0.15f
        if (height > maxHeight) { width *= maxHeight / height; height = maxHeight }
        val image = LosslessFactory.createFromImage(document, signature)
        PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
            it.drawImage(image, box.upperRightX - width - 36, box.lowerLeftY + 36, width, height)
        }
        document.save(target)
    }
    return target
}
