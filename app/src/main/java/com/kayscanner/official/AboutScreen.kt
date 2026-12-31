package com.kayscanner.official

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val privacy = listOf(
    "Dokumen diproses dan disimpan di HP Anda. KayScanner tidak mengunggahnya ke server kami.",
    "Tanpa akun dan tanpa iklan.",
    "Pemindai dan pembaca teks memakai Google ML Kit dan Google Play services, yang dapat mengumpulkan data perangkat dan diagnostik sesuai kebijakan Google.",
    "Izin internet dan status jaringan dipakai untuk memeriksa koneksi. Izin notifikasi dipakai untuk info proses dan pengingat.",
    "Tanda tangan disimpan terenkripsi. Dokumen dan file cadangan ZIP tidak diberi sandi oleh aplikasi, jadi simpan di tempat aman.",
    "Dokumen keluar dari aplikasi hanya saat Anda membagikan, mengekspor, atau mencadangkannya.",
    "Menghapus aplikasi akan menghapus dokumen di dalamnya."
)
private val terms = listOf(
    "KayScanner gratis dan bebas iklan.",
    "Anda bertanggung jawab atas isi dokumen dan hak untuk memindai atau membagikannya.",
    "Dilarang memalsukan dokumen atau memakai tanda tangan orang lain tanpa izin.",
    "Tanda tangan di aplikasi ini bersifat visual, bukan tanda tangan elektronik tersertifikasi.",
    "Hasil OCR dan konversi bisa keliru. Periksa kembali sebelum dipakai.",
    "Cadangkan dokumen penting secara berkala.",
    "Aplikasi disediakan sebagaimana adanya. Ketentuan dapat diperbarui."
)

private val privacyEn = listOf(
    "Documents are processed and stored on your phone. KayScanner does not upload them to our servers.",
    "No account and no ads.",
    "The scanner and text reader use Google ML Kit and Google Play services, which may collect device and diagnostic data under Google\u2019s policy.",
    "Internet and network state permissions are used to check the connection. Notifications are used for task updates and reminders.",
    "Signatures are stored encrypted. The app does not password-protect documents or backup ZIP files, so keep them safe.",
    "Documents leave the app only when you share, export or back them up.",
    "Uninstalling the app deletes the documents inside it."
)
private val termsEn = listOf(
    "KayScanner is free and has no ads.",
    "You are responsible for document content and your right to scan or share it.",
    "Do not forge documents or use another person\u2019s signature without permission.",
    "Signatures here are visual, not certified electronic signatures.",
    "OCR and conversion results may be wrong. Check them before use.",
    "Back up important documents regularly.",
    "The app is provided as is. These terms may be updated."
)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp), content = content)
}

@Composable
private fun Item(icon: Int, title: String, subtitle: String? = null, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        end?.invoke()
    }
}

@Composable
private fun Choices(title: String, labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, label ->
                FilterChip(selected == i, { pick(i) }, { Text(label, maxLines = 2) }, Modifier.weight(1f).heightIn(min = 48.dp))
            }
        }
    }
}

@Composable
private fun LegalItems() {
    var shown by remember { mutableStateOf(0) }
    val english = tr("id", "en") == "en"
    Item(R.drawable.ic_shield, tr("Kebijakan privasi", "Privacy policy")) { shown = 1 }
    Item(R.drawable.ic_file, tr("Persyaratan penggunaan", "Terms of use")) { shown = 2 }
    if (shown > 0) AlertDialog(
        onDismissRequest = { shown = 0 },
        title = { Text(if (shown == 1) tr("Kebijakan privasi", "Privacy policy") else tr("Persyaratan penggunaan", "Terms of use")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Text(tr("29 Desember 2026", "29 December 2026"), style = MaterialTheme.typography.labelMedium)
                (if (shown == 1) (if (english) privacyEn else privacy) else (if (english) termsEn else terms)).forEachIndexed { i, line -> Text("${i + 1}. $line") }
            }
        },
        confirmButton = { TextButton({ shown = 0 }) { Text(tr("Tutup", "Close")) } }
    )
}

@Composable
private fun Hero() {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(Color(0xFF4560F0), Color(0xFF007F76))), MaterialTheme.shapes.large)
            .padding(20.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically
    ) {
        Logo(72)
        Column {
            Text("KayScanner", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Text(tr("Versi", "Version") + " $version", color = Color.White)
            Text("KayDev Team", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(action: String, address: String) {
        runCatching { context.startActivity(Intent(action, Uri.parse(address))) }
            .onFailure { Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show() }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(14.dp)
    ) {
        TextButton(onBack) { Text(tr("Kembali", "Back")) }
        Hero()
        Text(tr("Pindai, baca, edit, dan tanda tangani dokumen. Gratis dan tanpa iklan.", "Scan, read, edit and sign documents. Free, no ads."))
        Section(tr("Hubungi developer", "Contact the developer")) {
            Item(R.drawable.ic_mail, "Email", "kaydev012@gmail.com") { open(Intent.ACTION_SENDTO, "mailto:kaydev012@gmail.com") }
            Item(R.drawable.ic_send, "Telegram", "t.me/kaydevstore") { open(Intent.ACTION_VIEW, "https://t.me/kaydevstore") }
        }
        Section(tr("Legal", "Legal")) { LegalItems() }
    }
}

@Composable
fun SettingsPanel(onAbout: () -> Unit) {
    val context = LocalContext.current
    var binned by remember { mutableStateOf(listOf<java.io.File>()) }
    var showTrash by remember { mutableStateOf(false) }
    val ok = tr("Selesai", "Done")
    val no = tr("Gagal", "Failed")
    fun report(success: Boolean) = Toast.makeText(context, if (success) ok else no, Toast.LENGTH_SHORT).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val result = runCatching { backup(context, context.contentResolver.openOutputStream(uri)!!) }
            if (result.isSuccess) meta(context).edit().putLong("backup", System.currentTimeMillis()).apply()
            report(result.isSuccess)
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report(runCatching { restore(context, context.contentResolver.openInputStream(uri)!!) }.isSuccess)
    }
    val folderSet = tr("Folder cadangan otomatis disimpan", "Automatic backup folder saved")
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            meta(context).edit().putString("backupDir", uri.toString()).apply()
            Toast.makeText(context, folderSet, Toast.LENGTH_SHORT).show()
        }
    }
    fun toggleLock() = authenticate(context) { Prefs.set(context, lock = !Prefs.lock) }
    Hero()
    Section(tr("Tampilan", "Appearance")) {
        Choices(tr("Bahasa", "Language"), listOf(tr("Sistem", "System"), "Indonesia", "English"), Prefs.lang) {
            Prefs.language(context as android.app.Activity, it)
        }
        Choices(tr("Tema", "Theme"), listOf("Aurora Glass", "Paper Clean", "Neo Pop"), Prefs.concept) { Prefs.set(context, concept = it) }
        Choices("Mode", listOf(tr("Sistem", "System"), tr("Terang", "Light"), tr("Gelap", "Dark")), Prefs.mode) { Prefs.set(context, mode = it) }
    }
    Section(tr("Keamanan dan notifikasi", "Security and notifications")) {
        Item(R.drawable.ic_lock, tr("Kunci aplikasi", "App lock"), tr("Sidik jari atau PIN", "Fingerprint or PIN"),
            end = { Switch(Prefs.lock, { toggleLock() }) }) { toggleLock() }
        Item(R.drawable.ic_bell, tr("Notifikasi", "Notifications"), tr("Atur di pengaturan HP", "Manage in system settings")) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    Section(tr("Data", "Data")) {
        Item(R.drawable.ic_up, tr("Cadangkan", "Back up"), tr("Simpan dokumen ke ZIP", "Save documents to ZIP")) { save.launch("KayScanner-cadangan.zip") }
        Item(R.drawable.ic_up, tr("Cadangan otomatis", "Automatic backup"), tr("Pilih folder, sekitar tiap 3 hari", "Pick a folder, about every 3 days")) { pickFolder.launch(null) }
        Item(R.drawable.ic_imp, tr("Pulihkan", "Restore"), tr("Ambil dari file ZIP", "Load from a ZIP")) { load.launch(arrayOf("application/zip")) }
        Item(R.drawable.ic_trash, tr("Sampah", "Trash"), tr("Disimpan 30 hari", "Kept for 30 days")) {
            binned = trashDir(context).listFiles()?.toList().orEmpty(); showTrash = true
        }
    }
    Section(tr("Lainnya", "More")) {
        LegalItems()
        Item(R.drawable.ic_person, tr("Tentang dan kontak", "About and contact"), "KayDev Team", onClick = onAbout)
    }
    if (showTrash) AlertDialog(
        onDismissRequest = { showTrash = false },
        confirmButton = { TextButton({ showTrash = false }) { Text("OK") } },
        title = { Text(tr("Sampah", "Trash")) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (binned.isEmpty()) Text(tr("Sampah kosong", "Trash is empty"))
                binned.forEach { f ->
                    Text(f.name)
                    Row {
                        TextButton({ moveDoc(context, f, free(root(context), f.nameWithoutExtension, f.extension)); binned = binned - f }) { Text(tr("Pulihkan", "Restore")) }
                        TextButton({ dropHistory(context, f); f.delete(); binned = binned - f }) { Text(tr("Hapus permanen", "Delete forever")) }
                    }
                }
            }
        }
    )
}
