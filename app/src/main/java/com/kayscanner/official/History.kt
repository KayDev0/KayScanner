package com.kayscanner.official

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

// Versi asli dan satu langkah sebelumnya, disimpan tersembunyi di ruang internal.
fun history(c: Context, f: File) = File(c.filesDir, "history/" + f.absolutePath.removePrefix(root(c).absolutePath))
fun original(c: Context, f: File) = File(history(c, f), "original")
fun previous(c: Context, f: File) = File(history(c, f), "undo")
fun dropHistory(c: Context, f: File) = history(c, f).deleteRecursively()

fun snapshot(c: Context, f: File) {
    history(c, f).mkdirs()
    if (!original(c, f).exists()) f.copyTo(original(c, f))
    f.copyTo(previous(c, f), overwrite = true)
}

fun commit(c: Context, f: File, result: File): File {
    snapshot(c, f)
    result.copyTo(f, overwrite = true)
    result.delete()
    return f
}

fun undo(c: Context, f: File) {
    previous(c, f).copyTo(f, overwrite = true)
    previous(c, f).delete()
}

fun revert(c: Context, f: File) {
    original(c, f).copyTo(f, overwrite = true)
    dropHistory(c, f)
}

// Riwayat, favorit, tag, dan bookmark ikut pindah saat file dipindah atau diganti nama.
fun moveDoc(c: Context, from: File, to: File): Boolean {
    if (!from.renameTo(to)) return false
    val old = history(c, from)
    val new = history(c, to)
    new.deleteRecursively()
    if (old.exists()) { new.parentFile?.mkdirs(); old.renameTo(new) }
    if (from.name != to.name) {
        val store = meta(c)
        val edit = store.edit()
        listOf("fav:", "tag:", "text:", "bm:", "src:").forEach { key ->
            when (val value = store.all[key + from.name]) {
                is Boolean -> edit.putBoolean(key + to.name, value)
                is String -> edit.putString(key + to.name, value)
                is Set<*> -> edit.putStringSet(key + to.name, value.filterIsInstance<String>().toSet())
            }
            edit.remove(key + from.name)
        }
        edit.apply()
    }
    return true
}

fun shareFiles(c: Context, files: List<File>) {
    val uris = ArrayList(files.map { FileProvider.getUriForFile(c, "${c.packageName}.files", it) })
    if (uris.isEmpty()) return
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    val pdf = files.all { it.extension.lowercase() == "pdf" }
    send.type = if (pdf) "application/pdf" else "*/*"
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    c.startActivity(Intent.createChooser(send, null))
}
