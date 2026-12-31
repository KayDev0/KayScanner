package com.kayscanner.official

import android.content.Context
import androidx.work.*
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

// Favorit dan tag disimpan berdasarkan nama file, jadi hilang bila nama diubah.
fun meta(c: Context) = c.getSharedPreferences("meta", Context.MODE_PRIVATE)
fun isFavorite(c: Context, f: File) = meta(c).getBoolean("fav:${f.name}", false)
fun tags(c: Context, f: File) = meta(c).getString("tag:${f.name}", "").orEmpty()

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val c = applicationContext
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        autoBackup(c)
        val expiring = trashDir(c).listFiles()?.count { now - it.lastModified() > 27 * day } ?: 0
        if (expiring > 0) notifyDone(c, say(c, "$expiring file di Sampah segera dihapus", "$expiring files in Trash expire soon"))
        else if (documents(c).isNotEmpty() && now - meta(c).getLong("backup", 0) > 7 * day)
            notifyDone(c, say(c, "Waktunya cadangkan dokumen", "Time to back up your documents"))
        purgeTrash(c)
        return Result.success()
    }
}

fun scheduleReminder(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
    "reminder", ExistingPeriodicWorkPolicy.KEEP,
    PeriodicWorkRequestBuilder<ReminderWorker>(3, TimeUnit.DAYS).setInitialDelay(3, TimeUnit.DAYS).build()
)

private fun plain(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

// Hanya teks dan nilai sel. Tata letak, gambar, dan format tidak ditampilkan.
fun officeText(f: File): String = ZipFile(f).use { z ->
    fun read(name: String) = z.getEntry(name)?.let { z.getInputStream(it).reader().readText() }.orEmpty()
    fun parts(prefix: String) = z.entries().toList().map { it.name }
        .filter { it.startsWith(prefix) && it.endsWith(".xml") }
        .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    if (f.extension.lowercase() == "pptx") {
        parts("ppt/slides/slide").mapIndexed { i, name ->
            "--- Slide ${i + 1} ---\n" + Regex("<a:t>([^<]*)</a:t>").findAll(read(name)).joinToString("\n") { plain(it.groupValues[1]) }
        }.joinToString("\n\n")
    } else {
        val text = Regex("<t(?: [^>]*)?>([^<]*)</t>")
        val shared = Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(read("xl/sharedStrings.xml"))
            .map { si -> text.findAll(si.value).joinToString("") { it.groupValues[1] } }.toList()
        parts("xl/worksheets/sheet").mapIndexed { i, name ->
            "--- Sheet ${i + 1} ---\n" + Regex("<row[^>]*?>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(read(name)).joinToString("\n") { row ->
                Regex("<c ([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).joinToString(" | ") { cell ->
                    val value = Regex("<(?:v|t)(?: [^>]*)?>([^<]*)<").find(cell.groupValues[2])?.groupValues?.get(1).orEmpty()
                    plain(if ("t=\"s\"" in cell.groupValues[1]) shared.getOrNull(value.toIntOrNull() ?: -1).orEmpty() else value)
                }
            }
        }.joinToString("\n\n")
    }
}

// Untuk teks di luar Compose.
fun say(c: Context, id: String, en: String): String {
    val chosen = c.getSharedPreferences("prefs", Context.MODE_PRIVATE).getInt("lang", 0)
    val indonesian = if (chosen == 0) java.util.Locale.getDefault().language in listOf("in", "id") else chosen == 1
    return if (indonesian) id else en
}
