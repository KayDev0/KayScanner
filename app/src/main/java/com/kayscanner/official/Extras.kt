package com.kayscanner.official

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

import java.util.zip.*
import android.widget.Toast

fun free(dir: File, name: String, ext: String): File {
    dir.mkdirs()
    var file = File(dir, "$name.$ext")
    var n = 2
    while (file.exists()) file = File(dir, "$name ($n).$ext").also { n++ }
    return file
}
fun trashDir(c: Context) = File(root(c), "trash")
fun folders(c: Context) = File(root(c), "folders").listFiles { f -> f.isDirectory }?.sortedBy { it.name }.orEmpty()
fun trash(c: Context, f: File): Boolean {
    val target = free(trashDir(c), f.nameWithoutExtension, f.extension)
    return moveDoc(c, f, target).also { if (it) target.setLastModified(System.currentTimeMillis()) }
}
fun purgeTrash(c: Context) = trashDir(c).listFiles()
    ?.filter { System.currentTimeMillis() - it.lastModified() > 30L * 86_400_000 }?.forEach { dropHistory(c, it); it.delete() }

// Tanda tangan tidak ikut: kunci enkripsinya hanya ada di HP ini.
fun backup(c: Context, out: java.io.OutputStream) = ZipOutputStream(out).use { zip ->
    documents(c).forEach { f ->
        zip.putNextEntry(ZipEntry(f.relativeTo(root(c)).invariantSeparatorsPath))
        f.inputStream().use { it.copyTo(zip) }
    }
}
fun restore(c: Context, input: java.io.InputStream) = ZipInputStream(input).use { zip ->
    while (true) {
        val entry = zip.nextEntry ?: break
        val path = File(root(c), entry.name).canonicalFile
        if (entry.isDirectory || !path.path.startsWith(root(c).canonicalPath + File.separator)) continue
        free(path.parentFile!!, path.nameWithoutExtension, path.extension).outputStream().use { zip.copyTo(it) }
    }
}

