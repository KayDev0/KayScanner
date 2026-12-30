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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import android.widget.Toast
import androidx.activity.compose.BackHandler

private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

// Tebal, miring, dan judul disimpan sebagai penanda tersembunyi; daftar sebagai "- "
fun readText(f: File): String {
    if (f.extension.lowercase() in listOf("xlsx", "pptx")) return officeText(f)
    if (f.extension.lowercase() != "docx") return f.readText()
    val body = ZipFile(f).use { z -> z.getInputStream(z.getEntry("word/document.xml")).reader().readText() }
    val dot = RegexOption.DOT_MATCHES_ALL
    val token = Regex("<w:t(?: [^>]*)?>([^<]*)</w:t>|<w:tab/>|<w:br/>")
    return Regex("<w:p/>|<w:p[ >].*?</w:p>", dot).findAll(body).joinToString("\n") { p ->
        val heading = "w:val=\"Heading" in p.value || "<w:sz w:val=\"32\"/>" in p.value
        var line = Regex("<w:r[ >].*?</w:r>", dot).findAll(p.value).joinToString("") { r ->
            var t = token.findAll(r.value).joinToString("") {
                when (it.value) { "<w:tab/>" -> "\t"; "<w:br/>" -> "\n"; else -> it.groupValues[1] }
            }
            if (t.isNotEmpty() && !heading && "<w:b/>" in r.value) t = "$BOLD$t$BOLD"
            if (t.isNotEmpty() && "<w:i/>" in r.value) t = "$ITALIC$t$ITALIC"
            t
        }.replace("$BOLD$BOLD", "").replace("$ITALIC$ITALIC", "")
        if (line.startsWith("\u2022 ")) line = "- " + line.drop(2)
        if (heading) "$HEADING$line" else line
    }.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}

fun writeDocx(f: File, text: String) = ZipOutputStream(f.outputStream()).use { zip ->
    fun put(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray())
    }
    val head = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
    put("[Content_Types].xml", """$head<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
    put("_rels/.rels", """$head<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
    val paragraphs = text.split("\n").joinToString("") { raw ->
        val heading = raw.startsWith(HEADING)
        val line = if (heading) raw.drop(1) else if (raw.startsWith("- ")) "\u2022 " + raw.drop(2) else raw
        var bold = false
        var italic = false
        val runs = Regex("$BOLD|$ITALIC|[^$BOLD$ITALIC]+").findAll(line).joinToString("") {
            when (it.value) {
                "$BOLD" -> { bold = !bold; "" }
                "$ITALIC" -> { italic = !italic; "" }
                else -> {
                    val style = (if (bold || heading) "<w:b/>" else "") + (if (italic) "<w:i/>" else "") + (if (heading) "<w:sz w:val=\"32\"/>" else "")
                    "<w:r><w:rPr>$style</w:rPr><w:t xml:space=\"preserve\">${xml(it.value)}</w:t></w:r>"
                }
            }
        }
        "<w:p>$runs</w:p>"
    }
    put("word/document.xml", """$head<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs</w:body></w:document>""")
}

fun templates(english: Boolean) = if (english) listOf(
    "Blank document" to "",
    "Job application" to "[City], [date]\n\nSubject: Job application\n\nTo the HR Department\n[company]\n\nDear Sir or Madam,\nI, [name], wish to apply for the position of [position].\n\nSincerely,\n\n[name]",
    "Leave request" to "[City], [date]\n\nTo [recipient]\n\nDear Sir or Madam,\nI, [name], request leave on [date] because [reason].\n\nSincerely,\n\n[name]",
    "Resume" to "[NAME]\n[phone] | [email] | [address]\n\nEDUCATION\n\nEXPERIENCE\n\nSKILLS\n",
    "Receipt" to "RECEIPT\nNo: [number]\nReceived from: [name]\nAmount: Rp [amount]\nFor: [purpose]\n\n[City], [date]\n\n[recipient]",
    "Invoice" to "INVOICE [number]\nDate: [date]\nTo: [customer]\n\nItem | Qty | Price\n\nTOTAL: Rp [total]",
    "Meeting minutes" to "MEETING MINUTES\nDate: [date]\nAttendees: [names]\n\nDiscussion:\n\nDecisions:\n\nAction items:\n"
) else listOf(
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
    var field by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(original.orEmpty())) }
    val text by remember { derivedStateOf { field.text } }
    fun wrap(mark: String) {
        val (a, b) = field.selection.min to field.selection.max
        val changed = field.text.substring(0, a) + mark + field.text.substring(a, b) + mark + field.text.substring(b)
        field = TextFieldValue(changed, TextRange(a + mark.length, b + mark.length))
    }
    fun prefix(mark: String) {
        val start = field.text.lastIndexOf('\n', field.selection.min - 1) + 1
        field = TextFieldValue(field.text.substring(0, start) + mark + field.text.substring(start), TextRange(field.selection.min + mark.length))
    }
    val failed = tr("Gagal menyimpan", "Could not save")
    fun persist(): Boolean = runCatching {
        if (!viewOnly && original != null && text != original) {
            snapshot(context, file)
            if (docx) writeDocx(file, text) else file.writeText(text)
        }
    }.isSuccess
    var warn by remember { mutableStateOf(false) }
    val external = remember { docx && !original(context, file).exists() && runCatching { ZipFile(file).use { it.size() != 3 } }.getOrDefault(false) }
    fun save() {
        if (persist()) onBack() else Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
    }
    fun leave() { if (external && original != null && text != original) warn = true else save() }
    if (warn) SaveWarning({ warn = false; save() }, { warn = false; onBack() }, { warn = false })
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
    val colors = paper()
    Scaffold(containerColor = colors.back, contentColor = colors.ink) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().padding(horizontal = 8.dp)) {
            DocBar(file.name, { leave() }, online, original(context, file).exists(), { export.launch(file.name) },
                { if (trash(context, file)) onBack() }, { revert(context, file); onBack() })
            val made = tr("PDF dibuat, ada di Beranda", "PDF created, see Home")
            if (online && !viewOnly && original != null) TextButton({
                val ok = runCatching { textToPdf(context, file.nameWithoutExtension, text) }.isSuccess
                Toast.makeText(context, if (ok) made else failed, Toast.LENGTH_SHORT).show()
            }) { Text(tr("Jadikan PDF", "Make PDF")) }
            OutlinedTextField(field, { field = it }, Modifier.fillMaxWidth().weight(1f), shape = MaterialTheme.shapes.large,
                textStyle = (if (docx) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)).copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                visualTransformation = if (docx) HideMarks else androidx.compose.ui.text.input.VisualTransformation.None,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.sheet, unfocusedContainerColor = colors.sheet,
                    focusedTextColor = colors.ink, unfocusedTextColor = colors.ink, unfocusedBorderColor = colors.line), readOnly = viewOnly || !online || original == null)
            if (docx && online) Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                TextButton({ wrap("$BOLD") }) { Text("B", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
                TextButton({ wrap("$ITALIC") }) { Text("I", fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) }
                TextButton({ prefix("$HEADING") }) { Text(tr("Judul", "Heading")) }
                TextButton({ prefix("- ") }) { Text(tr("• Daftar", "• List")) }
            }
        }
    }
}
