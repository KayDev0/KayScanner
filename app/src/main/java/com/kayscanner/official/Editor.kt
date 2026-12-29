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
import androidx.activity.compose.BackHandler

private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

fun readText(f: File): String {
    if (f.extension.lowercase() in listOf("xlsx", "pptx")) return officeText(f)
    if (f.extension.lowercase() != "docx") return f.readText()
    val body = ZipFile(f).use { z -> z.getInputStream(z.getEntry("word/document.xml")).reader().readText() }
    val token = Regex("<w:t(?: [^>]*)?>([^<]*)</w:t>|<w:tab/>|<w:br/>|</w:p>|<w:p/>")
    return token.findAll(body).joinToString("") {
        when { it.value.startsWith("<w:t>") || it.value.startsWith("<w:t ") -> it.groupValues[1]
            it.value == "<w:tab/>" -> "\t"
            else -> "\n" }
    }.removeSuffix("\n").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}

fun writeDocx(f: File, text: String) = ZipOutputStream(f.outputStream()).use { zip ->
    fun put(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray())
    }
    val head = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
    put("[Content_Types].xml", """$head<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
    put("_rels/.rels", """$head<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
    val paragraphs = text.split("\n").joinToString("") { "<w:p><w:r><w:t xml:space=\"preserve\">${xml(it)}</w:t></w:r></w:p>" }
    put("word/document.xml", """$head<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs</w:body></w:document>""")
}

val templates = listOf(
    "Dokumen kosong" to "",
    "Surat lamaran" to "[Kota], [tanggal]\n\nPerihal: Lamaran pekerjaan\n\nKepada Yth.\nHRD [nama perusahaan]\n\nDengan hormat,\nSaya [nama] mengajukan lamaran untuk posisi [posisi].\n\nHormat saya,\n\n[nama]",
    "Surat izin" to "[Kota], [tanggal]\n\nKepada Yth. [penerima]\n\nDengan hormat,\nSaya [nama] memohon izin tidak hadir pada [tanggal] karena [alasan].\n\nHormat saya,\n\n[nama]",
    "CV" to "[NAMA]\n[telepon] | [email] | [alamat]\n\nPENDIDIKAN\n\nPENGALAMAN\n\nKEAHLIAN\n",
    "Kuitansi" to "KUITANSI\nNo: [nomor]\nTerima dari: [nama]\nUang sejumlah: Rp [jumlah]\nUntuk: [keperluan]\n\n[Kota], [tanggal]\n\n[penerima]",
    "Invoice" to "INVOICE [nomor]\nTanggal: [tanggal]\nKepada: [pelanggan]\n\nBarang | Jumlah | Harga\n\nTOTAL: Rp [total]",
    "Notulen" to "NOTULEN RAPAT\nTanggal: [tanggal]\nPeserta: [nama]\n\nPembahasan:\n\nKeputusan:\n\nTindak lanjut:\n"
)

@Composable
fun EditorScreen(file: File, online: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val docx = file.extension.lowercase() == "docx"
    val viewOnly = file.extension.lowercase() in listOf("xlsx", "pptx")
    val original = remember { runCatching { readText(file) }.getOrNull() }
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(original.orEmpty()) }
    val failed = tr("Gagal menyimpan", "Could not save")
    fun persist(): Boolean = runCatching {
        if (!viewOnly && original != null && text != original) {
            if (!docx) file.writeText(text) else {
                // DOCX dari luar disimpan sebagai salinan agar format aslinya tidak hilang
                val ours = ZipFile(file).use { it.size() == 3 }
                writeDocx(if (ours) file else free(file.parentFile!!, file.nameWithoutExtension + "_edit", "docx"), text)
            }
        }
    }.isSuccess
    fun leave() {
        if (persist()) onBack() else Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
    }
    BackHandler { leave() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { out ->
                if (viewOnly) file.inputStream().use { it.copyTo(out) }
                else if (docx) {
                    val temp = File(context.cacheDir, "export.docx"); writeDocx(temp, text)
                    temp.inputStream().use { it.copyTo(out) }
                } else out.write(text.toByteArray())
            }
        }.onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
    }
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(16.dp).imePadding()) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton({ leave() }) { Text(tr("Simpan & kembali", "Save & back")) }
                TextButton({ export.launch(file.name) }, enabled = online) { Text(tr("Simpan ke HP", "Save to phone")) }
                TextButton({ if (trash(context, file)) onBack() }, enabled = online) { Text(tr("Hapus", "Delete")) }
            }
            Text(file.name, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().weight(1f), shape = MaterialTheme.shapes.large,
                textStyle = if (docx) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), readOnly = viewOnly || !online || original == null)
        }
    }
}
