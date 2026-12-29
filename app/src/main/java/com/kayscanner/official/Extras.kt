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
fun trashDir(c: Context) = File(c.filesDir, "trash")
fun folders(c: Context) = File(c.filesDir, "folders").listFiles { f -> f.isDirectory }?.sortedBy { it.name }.orEmpty()
fun trash(c: Context, f: File): Boolean {
    val target = free(trashDir(c), f.nameWithoutExtension, f.extension)
    return f.renameTo(target).also { if (it) target.setLastModified(System.currentTimeMillis()) }
}
fun purgeTrash(c: Context) = trashDir(c).listFiles()
    ?.filter { System.currentTimeMillis() - it.lastModified() > 30L * 86_400_000 }?.forEach { it.delete() }

// Tanda tangan tidak ikut: kunci enkripsinya hanya ada di HP ini.
fun backup(c: Context, out: java.io.OutputStream) = ZipOutputStream(out).use { zip ->
    documents(c).forEach { f ->
        zip.putNextEntry(ZipEntry(f.relativeTo(c.filesDir).invariantSeparatorsPath))
        f.inputStream().use { it.copyTo(zip) }
    }
}
fun restore(c: Context, input: java.io.InputStream) = ZipInputStream(input).use { zip ->
    while (true) {
        val entry = zip.nextEntry ?: break
        val path = File(c.filesDir, entry.name).canonicalFile
        if (entry.isDirectory || !path.path.startsWith(c.filesDir.canonicalPath + File.separator)) continue
        free(path.parentFile!!, path.nameWithoutExtension, path.extension).outputStream().use { zip.copyTo(it) }
    }
}

@Composable
fun SettingsPanel(onAbout: () -> Unit) {
    val context = LocalContext.current
    var showTrash by remember { mutableStateOf(false) }
    var binned by remember { mutableStateOf(trashDir(context).listFiles()?.toList().orEmpty()) }
    val ok = tr("Selesai", "Done")
    val no = tr("Gagal", "Failed")
    fun report(r: Result<Any?>) = Toast.makeText(context, if (r.isSuccess) ok else no, Toast.LENGTH_SHORT).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) report(runCatching {
            backup(context, context.contentResolver.openOutputStream(uri)!!)
            meta(context).edit().putLong("backup", System.currentTimeMillis()).apply()
        })
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report(runCatching { restore(context, context.contentResolver.openInputStream(uri)!!) })
    }
    @Composable fun choices(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, label -> FilterChip(selected == i, { pick(i) }, { Text(label) }) }
        }
    }
    Text(tr("Bahasa", "Language"))
    choices(listOf(tr("Sistem", "System"), "Indonesia", "English"), Prefs.lang) { Prefs.language(context as android.app.Activity, it) }
    Text(tr("Tema", "Theme"))
    choices(listOf("Aurora Glass", "Paper Clean", "Neo Pop"), Prefs.concept) { Prefs.set(context, concept = it) }
    choices(listOf(tr("Sistem", "System"), tr("Terang", "Light"), tr("Gelap", "Dark")), Prefs.mode) { Prefs.set(context, mode = it) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(tr("Kunci sidik jari / PIN", "Fingerprint / PIN lock"))
        Switch(Prefs.lock, { on -> authenticate(context) { Prefs.set(context, lock = on) } })
    }
    OutlinedButton({ save.launch("KayScanner-cadangan.zip") }, Modifier.fillMaxWidth()) { Text(tr("Cadangkan ke ZIP", "Back up to ZIP")) }
    OutlinedButton({ load.launch(arrayOf("application/zip")) }, Modifier.fillMaxWidth()) { Text(tr("Pulihkan dari ZIP", "Restore ZIP")) }
    OutlinedButton({ binned = trashDir(context).listFiles()?.toList().orEmpty(); showTrash = true }, Modifier.fillMaxWidth()) { Text(tr("Sampah (30 hari)", "Trash (30 days)")) }
    TextButton({
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
    }) { Text(tr("Atur notifikasi", "Notification settings")) }
    TextButton(onAbout) { Text(tr("Tentang dan kontak developer", "About and developer contact")) }
    if (showTrash) AlertDialog(
        onDismissRequest = { showTrash = false },
        confirmButton = { TextButton({ showTrash = false }) { Text("OK") } },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(binned.size) { i ->
                    val f = binned[i]
                    Column {
                        Text(f.name)
                        Row {
                            TextButton({ f.renameTo(free(context.filesDir, f.nameWithoutExtension, f.extension)); binned = binned - f }) { Text(tr("Pulihkan", "Restore")) }
                            TextButton({ f.delete(); binned = binned - f }) { Text(tr("Hapus permanen", "Delete forever")) }
                        }
                    }
                }
            }
        }
    )
}
