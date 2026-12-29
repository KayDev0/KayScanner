package com.kayscanner.official

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode

private fun colIndex(letters: String) = letters.fold(0) { n, c -> n * 26 + (c - 'A' + 1) } - 1

// Rumus: + - * / kurung, SUM, AVERAGE, MIN, MAX, COUNT.
private class Formula(text: String, val cells: Map<Pair<Int, Int>, String>, val depth: Int) {
    private val pattern = Regex("(SUM|AVERAGE|MIN|MAX|COUNT)\\(|[A-Z]+\\d+(:[A-Z]+\\d+)?|\\d+(\\.\\d+)?|[-+*/(),;]")
    private val source = text.uppercase().replace(" ", "")
    private val tokens = pattern.findAll(source).map { it.value }.toList()
    private var at = 0
    private fun next() = tokens.getOrNull(at)
    private fun take() = tokens[at++]

    fun result(): Double {
        require(depth < 20 && tokens.joinToString("") == source)
        val value = sum()
        require(at == tokens.size)
        return value
    }
    private fun sum(): Double {
        var v = product()
        while (next() == "+" || next() == "-") v = if (take() == "+") v + product() else v - product()
        return v
    }
    private fun product(): Double {
        var v = factor()
        while (next() == "*" || next() == "/") v = if (take() == "*") v * factor() else v / factor()
        return v
    }
    private fun number(row: Int, col: Int): Double? {
        val raw = cells[row to col].orEmpty()
        return if (raw.startsWith("=")) Formula(raw.drop(1), cells, depth + 1).result() else raw.toDoubleOrNull()
    }
    private fun values(token: String): List<Double> {
        val ends = token.split(":").map { ref ->
            ref.dropWhile { it.isLetter() }.toInt() - 1 to colIndex(ref.takeWhile { it.isLetter() })
        }
        val (a, b) = ends.first() to ends.last()
        require(b.first - a.first < 10000 && b.second - a.second < 200)
        return (a.first..b.first).flatMap { r -> (a.second..b.second).mapNotNull { c -> number(r, c) } }
    }
    private fun factor(): Double {
        val token = take()
        if (token == "-") return -factor()
        if (token == "(") return sum().also { require(take() == ")") }
        if (token.endsWith("(")) {
            val list = mutableListOf<Double>()
            while (next() != ")") {
                if (next()?.first()?.isLetter() == true && next()?.endsWith("(") == false) list += values(take()) else list += sum()
                if (next() == "," || next() == ";") take()
            }
            take()
            return when (token.dropLast(1)) {
                "SUM" -> list.sum()
                "COUNT" -> list.size.toDouble()
                "AVERAGE" -> list.average()
                "MIN" -> list.minOrNull() ?: 0.0
                else -> list.maxOrNull() ?: 0.0
            }
        }
        return if (token.first().isLetter()) values(token).firstOrNull() ?: 0.0 else token.toDouble()
    }
}

fun display(raw: String, cells: Map<Pair<Int, Int>, String>): String =
    if (!raw.startsWith("=")) raw else runCatching {
        BigDecimal.valueOf(Formula(raw.drop(1), cells, 0).result()).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }.getOrDefault("#ERR")

// Menggeser rujukan rumus saat baris atau kolom disisipkan (step 1) atau dihapus (step -1).
private fun shift(formula: String, row: Boolean, at: Int, step: Int): String =
    Regex("([A-Z]+)(\\d+)(?::([A-Z]+)(\\d+))?").replace(formula) { m ->
        fun move(letters: String, number: String, end: Boolean): String {
            var r = number.toInt() - 1
            var c = colIndex(letters)
            val v = if (row) r else c
            if (if (step > 0) v >= at else v > at || (end && v == at)) { if (row) r += step else c += step }
            return column(maxOf(c, 0)) + (maxOf(r, 0) + 1)
        }
        val (a, b, c, d) = m.destructured
        if (c.isEmpty()) move(a, b, false) else move(a, b, false) + ":" + move(c, d, true)
    }

private fun restructure(cells: SnapshotStateMap<Pair<Int, Int>, String>, row: Boolean, at: Int, step: Int) {
    val result = mutableMapOf<Pair<Int, Int>, String>()
    cells.forEach { (key, value) ->
        val v = if (row) key.first else key.second
        if (step < 0 && v == at) return@forEach
        val moved = if (step > 0 && v >= at || step < 0 && v > at) v + step else v
        val target = if (row) moved to key.second else key.first to moved
        result[target] = if (value.startsWith("=")) shift(value, row, at, step) else value
    }
    cells.clear()
    cells.putAll(result)
}

// Baris judul dan baris berisi rumus tetap di tempatnya.
private fun sort(cells: SnapshotStateMap<Pair<Int, Int>, String>, col: Int, ascending: Boolean) {
    val rows = cells.filterValues { it.isNotEmpty() }.keys.map { it.first }.distinct().sorted()
        .filter { r -> r > 0 && cells.none { it.key.first == r && it.value.startsWith("=") } }
    val data = rows.map { r -> cells.filterKeys { it.first == r }.mapKeys { it.key.second } }
    val (filled, empty) = data.partition { !it[col].isNullOrEmpty() }
    val order = Comparator<Map<Int, String>> { x, y ->
        val a = x[col].orEmpty()
        val b = y[col].orEmpty()
        val m = Regex("^\\d+(\\.\\d+)?").find(a)?.value?.toDouble()
        val n = Regex("^\\d+(\\.\\d+)?").find(b)?.value?.toDouble()
        if (m != null && n != null) m.compareTo(n) else a.compareTo(b, ignoreCase = true)
    }
    val sorted = filled.sortedWith(if (ascending) order else order.reversed()) + empty
    rows.forEach { r -> cells.keys.filter { it.first == r }.forEach { cells.remove(it) } }
    rows.zip(sorted).forEach { (r, line) -> line.forEach { (c, v) -> cells[r to c] = v } }
}

@Composable
fun SheetTools(
    cells: SnapshotStateMap<Pair<Int, Int>, String>, selected: Pair<Int, Int>?, query: String?,
    onQuery: (String?) -> Unit, onChanged: () -> Unit, addRows: () -> Unit, addColumn: () -> Unit
) {
    var menu by remember { mutableStateOf("") }
    var clip by remember { mutableStateOf("") }
    val undo = remember { mutableStateListOf<Map<Pair<Int, Int>, String>>() }
    fun change(action: () -> Unit) {
        undo.add(cells.toMap())
        if (undo.size > 20) undo.removeAt(0)
        action()
        onChanged()
    }
    val (row, col) = selected ?: (0 to 0)
    fun total(name: String) {
        val last = cells.filter { it.key.second == col && it.value.isNotEmpty() && !it.value.startsWith("=") }.keys.maxOfOrNull { it.first } ?: return
        if (last < 1) return
        var target = last + 1
        while (!cells[target to col].isNullOrEmpty()) target++
        change { cells[target to col] = "=$name(${column(col)}2:${column(col)}${last + 1})" }
    }
    if (query != null) OutlinedTextField(query, { onQuery(it) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(tr("Cari di tabel", "Find in sheet")) })
    Text(if (selected == null) tr("Ketuk sel untuk memilih", "Tap a cell to select") else column(col) + (row + 1),
        style = MaterialTheme.typography.labelSmall)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        @Composable
        fun tool(label: String, enabled: Boolean = true, run: () -> Unit) = TextButton(run, enabled = enabled) { Text(label) }
        @Composable
        fun group(name: String, label: String, items: List<Pair<String, () -> Unit>>, enabled: Boolean) {
            Box {
                tool("$label ▾", enabled) { menu = name }
                DropdownMenu(menu == name, { menu = "" }) {
                    items.forEach { (text, run) -> DropdownMenuItem({ Text(text) }, { menu = ""; run() }) }
                }
            }
        }
        val on = selected != null
        group("sum", tr("Hitung kolom", "Totals"), listOf<Pair<String, () -> Unit>>(
            tr("Jumlah", "Sum") to { total("SUM") }, tr("Rata-rata", "Average") to { total("AVERAGE") },
            tr("Terbesar", "Max") to { total("MAX") }, tr("Terkecil", "Min") to { total("MIN") },
            tr("Banyak angka", "Count") to { total("COUNT") }), on)
        group("sort", tr("Urutkan", "Sort"), listOf<Pair<String, () -> Unit>>(
            "A → Z / 1 → 9" to { change { sort(cells, col, true) } }, "Z → A / 9 → 1" to { change { sort(cells, col, false) } }), on)
        group("row", tr("Baris", "Row"), listOf<Pair<String, () -> Unit>>(
            tr("Sisip di atas", "Insert above") to { change { restructure(cells, true, row, 1) } },
            tr("Hapus baris", "Delete row") to { change { restructure(cells, true, row, -1) } },
            tr("Tambah 10 di bawah", "Add 10 below") to { addRows() }), on)
        group("col", tr("Kolom", "Column"), listOf<Pair<String, () -> Unit>>(
            tr("Sisip di kiri", "Insert left") to { addColumn(); change { restructure(cells, false, col, 1) } },
            tr("Hapus kolom", "Delete column") to { change { restructure(cells, false, col, -1) } },
            tr("Tambah di kanan", "Add at end") to { addColumn() }), on)
        tool(tr("Cari", "Find")) { onQuery(if (query == null) "" else null) }
        tool(tr("Salin", "Copy"), on) { clip = cells[row to col].orEmpty() }
        tool(tr("Tempel", "Paste"), on && clip.isNotEmpty()) { change { cells[row to col] = clip } }
        tool(tr("Kosongkan", "Clear"), on) { change { cells.remove(row to col) } }
        tool(tr("Urungkan", "Undo"), undo.isNotEmpty()) {
            val last = undo.removeAt(undo.lastIndex)
            cells.clear(); cells.putAll(last); onChanged()
        }
    }
}
