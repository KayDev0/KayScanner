package com.kayscanner.official

import android.content.Context
import android.graphics.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SignatureStore {
    private fun folder(context: Context) = File(context.filesDir, "signs").apply {
        mkdirs()
        val old = File(context.filesDir, "signature.enc")
        if (old.exists()) old.renameTo(File(this, "1.enc"))
    }
    fun all(context: Context): List<File> = folder(context).listFiles()?.sortedBy { it.name }.orEmpty()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("signature", null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            "signature", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun save(context: Context, lines: List<Pair<Offset, Offset>>, size: IntSize, stroke: Float, ink: Int) {
        val full = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
        }
        val canvas = Canvas(full)
        lines.forEach { (a, b) -> canvas.drawLine(a.x, a.y, b.x, b.y, paint) }
        // Potong ruang kosong di sekeliling tanda tangan
        val points = lines.flatMap { listOf(it.first, it.second) }
        val left = (points.minOf { it.x } - stroke).toInt().coerceIn(0, size.width - 1)
        val top = (points.minOf { it.y } - stroke).toInt().coerceIn(0, size.height - 1)
        val right = (points.maxOf { it.x } + stroke).toInt().coerceIn(left + 1, size.width)
        val bottom = (points.maxOf { it.y } + stroke).toInt().coerceIn(top + 1, size.height)
        store(context, Bitmap.createBitmap(full, left, top, right - left, bottom - top))
    }

    fun store(context: Context, bitmap: Bitmap) {
        val png = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        File(folder(context), "${System.currentTimeMillis()}.enc").writeBytes(cipher.iv + cipher.doFinal(png.toByteArray()))
    }

    fun typed(name: String, ink: Int): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; textSize = 120f; typeface = Typeface.create("cursive", Typeface.NORMAL)
        }
        val bitmap = Bitmap.createBitmap(paint.measureText(name).toInt() + 60, 200, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(name, 30f, 135f, paint)
        return bitmap
    }

    // Foto tanda tangan di kertas putih: bagian terang dibuat transparan.
    fun photo(context: Context, uri: android.net.Uri, ink: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1200) inSampleSize *= 2
        }
        val source = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, options)!!
        }
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            val light = (Color.red(p) * 3 + Color.green(p) * 6 + Color.blue(p)) / 10
            pixels[i] = if (light < 120) ink else Color.TRANSPARENT
        }
        return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
    }

    fun load(context: Context, source: File? = all(context).lastOrNull()): Bitmap? {
        if (source == null || !source.exists()) return null
        val data = source.readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        val png = cipher.doFinal(data, 12, data.size - 12)
        return BitmapFactory.decodeByteArray(png, 0, png.size)
    }
}
