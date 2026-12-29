package com.kayscanner.official

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import java.util.zip.*

fun column(i: Int): String = (if (i >= 26) column(i / 26 - 1) else "") + ('A' + i % 26)
private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
private fun unesc(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

// Hanya lembar pertama. Kunci: baris ke kolom.
fun readSheet(f: File): Map<Pair<Int, Int>, String> {
    val cells = mutableMapOf<Pair<Int, Int>, String>()
    if (f.extension.lowercase() == "csv") {
        f.readLines().forEachIndexed { r, line ->
            Regex("(?:^|,)(\"(?:[^\"]|\"\")*\"|[^,]*)").findAll(line).forEachIndexed { c, m ->
                val v = m.groupValues[1]
                cells[r to c] = if (v.length > 1 && v.startsWith("\"")) v.drop(1).dropLast(1).replace("\"\"", "\"") else v
            }
        }
        return cells
    }
    ZipFile(f).use { z ->
        fun read(n: String) = z.getEntry(n)?.let { z.getInputStream(it).reader().readText() }.orEmpty()
        val dot = RegexOption.DOT_MATCHES_ALL
        val t = Regex("<t(?: [^>]*)?>([^<]*)</t>")
        val shared = Regex("<si>(.*?)</si>", dot).findAll(read("xl/sharedStrings.xml"))
            .map { si -> t.findAll(si.value).joinToString("") { it.groupValues[1] } }.toList()
        Regex("<c r=\"([A-Z]+)(\\d+)\"([^>]*?)(?:/>|>(.*?)</c>)", dot).findAll(read("xl/worksheets/sheet1.xml")).forEach { m ->
            val (letters, row, attributes, inner) = m.destructured
            val col = letters.fold(0) { n, ch -> n * 26 + (ch - 'A' + 1) } - 1
            val formula = Regex("<f(?: [^>]*)?>([^<]*)</f>").find(inner)?.groupValues?.get(1)
            val value = Regex("<(?:v|t)(?: [^>]*)?>([^<]*)<").find(inner)?.groupValues?.get(1).orEmpty()
            val result = if (formula != null) "=$formula" else if ("t=\"s\"" in attributes) shared.getOrNull(value.toIntOrNull() ?: -1).orEmpty()
                else if ("t=\"" in attributes) value else value.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: value
            cells[(row.toInt() - 1) to col] = unesc(result)
        }
    }
    return cells
}

fun writeSheet(f: File, cells: Map<Pair<Int, Int>, String>) {
    val filled = cells.filterValues { it.isNotEmpty() }
    if (f.extension.lowercase() == "csv") {
        val rows = (filled.keys.maxOfOrNull { it.first } ?: -1) + 1
        val cols = (filled.keys.maxOfOrNull { it.second } ?: -1) + 1
        f.writeText((0 until rows).joinToString("\n") { r ->
            (0 until cols).joinToString(",") { c ->
                val v = filled[r to c].orEmpty()
                if (v.any { it == ',' || it == '"' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
            }
        })
        return
    }
    val rows = filled.entries.groupBy { it.key.first }.toSortedMap().entries.joinToString("") { (r, list) ->
        "<row r=\"${r + 1}\">" + list.sortedBy { it.key.second }.joinToString("") { (key, v) ->
            val ref = column(key.second) + (r + 1)
            if (v.startsWith("=")) "<c r=\"$ref\"><f>${esc(v.drop(1))}</f></c>"
            else if (v.matches(Regex("-?(0|[1-9]\\d{0,14})(\\.\\d+)?"))) "<c r=\"$ref\"><v>$v</v></c>"
            else "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v)}</t></is></c>"
        } + "</row>"
    }
    ZipOutputStream(f.outputStream()).use { zip ->
        fun put(n: String, content: String) {
            zip.putNextEntry(ZipEntry(n)); zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + content).toByteArray())
        }
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        put("[Content_Types].xml", "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$type.worksheet+xml\"/></Types>")
        put("_rels/.rels", "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$office/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
        put("xl/workbook.xml", "<workbook xmlns=\"$main\" xmlns:r=\"$office\"><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>")
        put("xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$office/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>")
        put("xl/worksheets/sheet1.xml", "<worksheet xmlns=\"$main\"><sheetData>$rows</sheetData></worksheet>")
    }
}

@Composable
fun SheetScreen(file: File, online: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val original = remember { runCatching { readSheet(file) }.getOrNull() }
    val cells = remember { mutableStateMapOf<Pair<Int, Int>, String>().apply { putAll(original.orEmpty()) } }
    var rows by remember { mutableIntStateOf(maxOf(30, (cells.keys.maxOfOrNull { it.first } ?: 0) + 1)) }
    var cols by remember { mutableIntStateOf(maxOf(6, (cells.keys.maxOfOrNull { it.second } ?: 0) + 1)) }
    var changed by remember { mutableStateOf(false) }
    val failed = tr("Gagal menyimpan", "Could not save")
    fun fail() = Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
    var warn by remember { mutableStateOf(false) }
    val external = remember { file.extension.lowercase() == "xlsx" && !original(context, file).exists() && runCatching { ZipFile(file).use { it.size() != 5 } }.getOrDefault(false) }
    fun save() {
        val saved = runCatching {
            if (changed && original != null) {
                snapshot(context, file)
                writeSheet(file, cells)
            }
        }
        if (saved.isSuccess) onBack() else fail()
    }
    fun leave() { if (external && changed && original != null) warn = true else save() }
    if (warn) SaveWarning({ warn = false; save() }, { warn = false; onBack() }, { warn = false })
    BackHandler { leave() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching {
            val temp = File(context.cacheDir, "export." + file.extension.lowercase())
            if (changed) writeSheet(temp, cells) else file.copyTo(temp, overwrite = true)
            context.contentResolver.openOutputStream(uri)!!.use { out -> temp.inputStream().use { it.copyTo(out) } }
        }.onFailure { fail() }
    }
    val side = rememberScrollState()
    val colors = paper()
    // Lebar kolom mengikuti isi terpanjang, dihitung saat dibuka
    val widths = remember(cols) {
        List(cols) { c ->
            val longest = cells.entries.filter { it.key.second == c }.maxOfOrNull { it.value.length } ?: 0
            (longest * 9 + 24).coerceIn(72, 240).dp
        }
    }
    val editable = online && original != null
    var selected by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf<String?>(null) }
    @Composable
    fun line(r: Int) {
        Row {
            Text("${r + 1}", Modifier.width(40.dp).height(44.dp).background(colors.head).border(0.5.dp, colors.line).padding(10.dp), color = colors.ink)
            Row(Modifier.horizontalScroll(side)) {
                repeat(cols) { c ->
                    BasicTextField(
                        if (selected == r to c) cells[r to c].orEmpty() else display(cells[r to c].orEmpty(), cells),
                        { cells[r to c] = it; changed = true },
                        Modifier.width(widths[c]).height(44.dp).onFocusChanged { if (it.isFocused) selected = r to c }
                            .background(if (!query.isNullOrEmpty() && cells[r to c]?.contains(query!!, ignoreCase = true) == true) Color(0x66FFD600) else if (r == 0) colors.head else colors.sheet)
                            .border(0.5.dp, colors.line).padding(8.dp),
                        readOnly = !editable, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink,
                            fontWeight = if (r == 0) FontWeight.Bold else FontWeight.Medium),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(colors.back).safeDrawingPadding().imePadding().padding(horizontal = 8.dp)) {
        CompositionLocalProvider(LocalContentColor provides colors.ink) {
            DocBar(file.name, { leave() }, online, original(context, file).exists(), { export.launch(file.name) },
                { if (trash(context, file)) onBack() }, { revert(context, file); onBack() })
        }
        // Huruf kolom dan baris pertama tetap diam
        Row {
            Spacer(Modifier.width(40.dp))
            Row(Modifier.horizontalScroll(side)) {
                repeat(cols) { Text(column(it), Modifier.width(widths[it]).background(colors.head).border(0.5.dp, colors.line).padding(6.dp), color = colors.ink) }
            }
        }
        line(0)
        LazyColumn(Modifier.weight(1f)) {
            items(rows - 1) { line(it + 1) }
        }
        if (editable) CompositionLocalProvider(LocalContentColor provides colors.ink) {
            SheetTools(cells, selected, query, { query = it }, { changed = true }, { rows += 10 }, { cols++ })
        }
    }
}
