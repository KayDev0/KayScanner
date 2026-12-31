@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.kayscanner.official

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.combinedClickable
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun tr(id: String, en: String): String =
    if (LocalConfiguration.current.locales[0].language in listOf("in", "id")) id else en

class Tool(val label: String, val enabled: Boolean, val icon: Int = R.drawable.ic_tools, val run: () -> Unit)

@Composable
fun ToolGrid(tools: List<Tool>, modifier: Modifier = Modifier, columns: Int = 3) {
    LazyVerticalGrid(
        GridCells.Fixed(columns), modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tools) {
            FilledTonalButton(
                onClick = it.run, enabled = it.enabled, shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(4.dp), modifier = Modifier.height(80.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(it.icon), null, Modifier.size(26.dp))
                    Text(it.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun HomeScreen(online: Boolean, onOpen: (File) -> Unit, onAbout: () -> Unit, onSign: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf(documents(context)) }
    var busy by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    val done = tr("Selesai", "Done")
    val failed = tr("Gagal", "Failed")
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun work(block: () -> Unit) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(block) }
            toast(if (result.isSuccess) done else failed)
            if (result.isSuccess) notifyDone(context, done)
            docs = documents(context)
            busy = false
        }
    }
    var naming by remember { mutableStateOf<File?>(null) }
    naming?.let { file ->
        var name by remember(file) { mutableStateOf(file.nameWithoutExtension) }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(tr("Nama dokumen", "Document name")) },
            text = { OutlinedTextField(name, { name = it.replace("/", "-").take(60) }, singleLine = true) },
            confirmButton = { TextButton({
                if (name.isNotBlank() && name != file.nameWithoutExtension) moveDoc(context, file, free(file.parentFile!!, name.trim(), "pdf"))
                naming = null; docs = documents(context)
            }) { Text(tr("Simpan", "Save")) } }
        )
    }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val pdf = GmsDocumentScanningResult.fromActivityResultIntent(it.data)?.pdf
        if (it.resultCode == Activity.RESULT_OK && pdf != null) work {
            val scanned = importPdf(context, pdf.uri)
            val name = "Scan " + java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(java.util.Date())
            val target = free(scanned.parentFile!!, name, "pdf")
            if (moveDoc(context, scanned, target)) naming = target
        }
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) work { uris.forEach { importPdf(context, it) } }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) work { imagesToPdf(context, uris) }
    }
    fun scan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(context as Activity)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { toast(failed) }
    }
    if (merging) {
        var picked by remember { mutableStateOf(listOf<File>()) }
        AlertDialog(
            onDismissRequest = { merging = false },
            title = { Text(tr("Pilih sesuai urutan", "Pick in order")) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    docs.filter { it.extension == "pdf" }.forEach { file ->
                        val number = picked.indexOf(file) + 1
                        Text(
                            (if (number > 0) "[$number] " else "[  ] ") + file.name,
                            Modifier.fillMaxWidth().clickable {
                                picked = if (number > 0) picked - file else picked + file
                            }.padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = picked.size > 1, onClick = {
                    val files = picked
                    merging = false
                    work { merge(context, files) }
                }) { Text(tr("Gabung", "Merge")) }
            }
        )
    }
    val needBoth = tr("Foto depan dan belakang (2 halaman)", "Capture front and back (2 pages)")
    val ready = online && !busy
    var invoicing by remember { mutableStateOf(false) }
    if (invoicing) InvoiceDialog({ invoicing = false }) { invoicing = false; docs = documents(context); onOpen(it) }
    val needTwo = tr("Butuh minimal 2 PDF", "Needs at least 2 PDFs")
    var scanned by remember { mutableStateOf<String?>(null) }
    scanned?.let { TextDialog(it) { scanned = null; docs = documents(context) } }
    var front by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val backHint = tr("Sekarang pilih foto belakang", "Now pick the back photo")
    val pickBack = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val first = front
        if (uri != null && first != null) work { idCard(context, listOf(first, uri)) }
    }
    val pickCard = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { front = uri; toast(backHint); pickBack.launch(arrayOf("image/*")) }
    }
    val cardHint = tr("Pilih foto depan dulu", "Pick the front photo first")
    var tab by Prefs::tab
    var query by rememberSaveable { mutableStateOf("") }
    val pickFirst = tr("Pilih dokumen, lalu ketuk Baca teks", "Pick a document, then tap Read text")
    val importPdfTool = Tool(tr("Impor", "Import"), ready, R.drawable.ic_imp) { pickPdf.launch(arrayOf("application/pdf", "text/plain", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation", "text/csv", "text/markdown", "text/comma-separated-values")) }
    val imageTool = Tool(tr("Gambar ke PDF", "Image to PDF"), ready, R.drawable.ic_image) { pickImages.launch(arrayOf("image/*")) }
    val signTool = Tool(tr("TTD", "Sign"), ready, R.drawable.ic_sign, run = onSign)
    var creating by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf<File?>(null) }
    var adding by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<File?>(null) }
    var selected by remember { mutableStateOf(setOf<File>()) }
    var deleting by remember { mutableStateOf(false) }
    var onlyFavorite by remember { mutableStateOf(false) }
    var tagText by remember { mutableStateOf("") }
    var favorite by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    val newTool = Tool(tr("Buat Baru", "New"), ready, R.drawable.ic_add) { creating = true }
    val english = tr("id", "en") == "en"
    if (creating) AlertDialog(
        onDismissRequest = { creating = false }, confirmButton = {},
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton({
                    creating = false
                    val file = newFile(context, "Lembar", "xlsx")
                    writeSheet(file, emptyMap()); onOpen(file)
                }) { Text("Spreadsheet (XLSX)") }
                templates(english).forEach { (title, body) ->
                    TextButton({
                        creating = false
                        val file = newFile(context, title, "docx")
                        writeDocx(file, body); onOpen(file)
                    }) { Text(title) }
                    if (body.isEmpty()) TextButton({
                        creating = false
                        onOpen(newFile(context, "Catatan", "txt").apply { writeText("") })
                    }) { Text("TXT / Markdown") }
                }
            }
        }
    )
    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        text = { OutlinedTextField(folderName, { folderName = it.filter { c -> c.isLetterOrDigit() || c == ' ' } }) },
        confirmButton = { TextButton({
            if (folderName.isNotBlank()) File(root(context), "folders/${folderName.trim()}").mkdirs()
            folderName = ""; adding = false
        }) { Text("OK") } }
    )
    moving?.let { file ->
        AlertDialog(
            onDismissRequest = { moving = null }, confirmButton = {},
            title = { Text(file.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FilterChip(favorite, { favorite = !favorite; meta(context).edit().putBoolean("fav:${file.name}", favorite).apply() }, { Text(tr("Favorit", "Favorite")) })
                    OutlinedTextField(tagText, { tagText = it; meta(context).edit().putString("tag:${file.name}", it).apply() }, label = { Text("Tag") })
                    Text(tr("Pindah ke", "Move to"))
                    (listOf(root(context)) + folders(context)).forEach { dir ->
                        TextButton({
                            if (dir != file.parentFile) moveDoc(context, file, free(dir, file.nameWithoutExtension, file.extension))
                            docs = documents(context); moving = null
                        }) { Text(if (dir == root(context)) tr("Tanpa folder", "No folder") else dir.name) }
                    }
                }
            }
        )
    }
    LaunchedEffect(Prefs.pending, online) {
        val wanted = Prefs.pending
        if (wanted != null && online) {
            Prefs.pending = null
            if (wanted == "scan") scan()
            else GmsBarcodeScanning.getClient(context).startScan().addOnSuccessListener { scanned = it.rawValue }
        }
    }
    val cardScanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val photos = GmsDocumentScanningResult.fromActivityResultIntent(it.data)?.pages?.map { page -> page.imageUri }.orEmpty()
        if (photos.size == 2) work { idCard(context, photos) }
        else if (it.resultCode == Activity.RESULT_OK) toast(needBoth)
    }
    fun scanCard() {
        val options = GmsDocumentScannerOptions.Builder()
            .setPageLimit(2)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(context as Activity)
            .addOnSuccessListener { cardScanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { toast(failed) }
    }
    androidx.activity.compose.BackHandler(selected.isNotEmpty()) { selected = emptySet() }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(tr("Pindahkan ke Sampah?", "Move to Trash?") + " (${selected.size})") },
        confirmButton = { TextButton({
            selected.forEach { trash(context, it) }
            selected = emptySet(); deleting = false; docs = documents(context)
        }) { Text("OK") } },
        dismissButton = { TextButton({ deleting = false }) { Text(tr("Batal", "Cancel")) } }
    )
    Scaffold(bottomBar = {
        Row(
            Modifier.navigationBarsPadding().padding(12.dp).glass().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun RowScope.item(i: Int, icon: Int, label: String) {
                val color by animateColorAsState(
                    if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), label = "nav")
                Column(Modifier.weight(1f).height(56.dp).clickable { tab = i }, Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(painterResource(icon), null, tint = color)
                    Text(label, color = color, style = MaterialTheme.typography.labelSmall)
                }
            }
            item(0, R.drawable.ic_home, tr("Beranda", "Home"))
            item(1, R.drawable.ic_file, "File")
            FloatingActionButton(
                onClick = { if (ready) scan() }, shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(64.dp).alpha(if (ready) 1f else 0.4f)
            ) { Icon(painterResource(R.drawable.ic_scan), tr("Pindai", "Scan"), Modifier.size(32.dp)) }
            item(2, R.drawable.ic_tools, tr("Alat", "Tools"))
            item(3, R.drawable.ic_person, tr("Profil", "Profile"))
        }
    }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp)) {
            Text("KayScanner", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (!online) Text(tr("Mode baca. Sambungkan internet untuk memindai dan mengedit.", "Read-only mode. Connect to scan and edit."))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tab < 2) OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().glass(), singleLine = true,
                shape = MaterialTheme.shapes.large,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent),
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                placeholder = { Text(tr("Cari nama dokumen", "Search file name")) }
            )
            if (tab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        R.drawable.ic_imp to importPdfTool,
                        R.drawable.ic_ocr to Tool("OCR", ready, R.drawable.ic_ocr) { tab = 1; toast(pickFirst) },
                        R.drawable.ic_sign to signTool,
                        R.drawable.ic_add to newTool
                    ).forEach { (icon, tool) ->
                        val touch = remember { MutableInteractionSource() }
                        val pressed by touch.collectIsPressedAsState()
                        val zoom by animateFloatAsState(if (pressed) 0.92f else 1f, label = "press")
                        Column(
                            Modifier.weight(1f).height(88.dp).scale(zoom).glass().alpha(if (tool.enabled) 1f else 0.4f)
                                .clickable(touch, null, tool.enabled, onClick = tool.run),
                            Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally
                        ) {
                            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                            Text(tool.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                Text(tr("Terbaru", "Recent"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (tab == 1) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                FilterChip(folder == null, { folder = null }, { Text(tr("Semua", "All")) })
                folders(context).forEach { dir -> FilterChip(folder == dir, { folder = dir }, { Text(dir.name) }) }
                FilterChip(onlyFavorite, { onlyFavorite = !onlyFavorite }, { Text(tr("Favorit", "Favorite")) })
                AssistChip({ adding = true }, { Text("+ Folder") })
            }
            if (tab < 2) {
                val shown = docs.filter {
                    (tab == 0 || folder == null || it.parentFile == folder) &&
                        (tab == 0 || !onlyFavorite || isFavorite(context, it)) &&
                        (it.name.contains(query, ignoreCase = true) || meta(context).getString("text:${it.name}", "").orEmpty().contains(query, ignoreCase = true) || tags(context, it).contains(query, ignoreCase = true) || (query.length > 2 && it.extension != "pdf" &&
                            runCatching { readText(it).contains(query, ignoreCase = true) }.getOrDefault(false)))
                }
                if (shown.isEmpty()) Text(tr("Belum ada dokumen", "No documents yet"))
                if (selected.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("${selected.size}", fontWeight = FontWeight.Bold)
                    TextButton({ shareFiles(context, selected.toList()) }) { Text(tr("Bagikan", "Share")) }
                    TextButton({ deleting = true }, enabled = ready) { Text(tr("Hapus", "Delete")) }
                    TextButton({
                        val files = selected.toList(); selected = emptySet()
                        work { merge(context, files) }
                    }, enabled = ready && selected.size > 1 && selected.all { it.extension == "pdf" }) { Text(tr("Gabung", "Merge")) }
                    TextButton({ selected = emptySet() }) { Text(tr("Batal", "Cancel")) }
                } else if (shown.isNotEmpty()) Text(tr("Tekan lama untuk memilih beberapa file", "Long press to select files"), style = MaterialTheme.typography.labelSmall)
                LazyColumn(
                    contentPadding = PaddingValues(end = 6.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(shown) { file ->
                        fun toggle() { selected = if (file in selected) selected - file else selected + file }
                        Row(
                            Modifier.fillMaxWidth().glass().combinedClickable(
                                onClick = { if (selected.isEmpty()) onOpen(file) else toggle() },
                                onLongClick = { toggle() }
                            ).padding(12.dp),
                            Arrangement.spacedBy(10.dp), Alignment.CenterVertically
                        ) {
                            if (selected.isNotEmpty()) Checkbox(file in selected, { toggle() })
                            Thumbnail(file)
                            Column(Modifier.weight(1f)) {
                                Text(file.name, fontWeight = FontWeight.SemiBold, maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                val info = listOf(if (isFavorite(context, file)) tr("Favorit", "Favorite") else "", tags(context, file)).filter { it.isNotBlank() }
                                if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.labelSmall)
                            }
                            if (selected.isEmpty()) {
                                IconButton({ shareFiles(context, listOf(file)) }) { Icon(painterResource(R.drawable.ic_send), tr("Bagikan", "Share")) }
                                if (tab == 1) IconButton({ tagText = tags(context, file); favorite = isFavorite(context, file); moving = file }) {
                                    Icon(painterResource(R.drawable.ic_pen), tr("Atur", "Edit"))
                                }
                            }
                        }
                    }
                }
            }
            if (tab == 2) ToolGrid(listOf(
                importPdfTool, imageTool, signTool, newTool,
                Tool(tr("Invoice / Kuitansi", "Invoice"), ready, R.drawable.ic_file) { invoicing = true },
                Tool(tr("Foto KTP", "ID card camera"), ready, R.drawable.ic_card) { scanCard() },
                Tool(tr("Pindai QR", "Scan QR"), ready, R.drawable.ic_qr) {
                    GmsBarcodeScanning.getClient(context).startScan()
                        .addOnSuccessListener { scanned = it.rawValue }
                        .addOnFailureListener { toast("QR: " + it.localizedMessage) }
                },
                Tool(tr("KTP / Kartu", "ID card"), ready, R.drawable.ic_card) { toast(cardHint); pickCard.launch(arrayOf("image/*")) },
                Tool(tr("Gabung PDF", "Merge PDF"), ready, R.drawable.ic_merge) { if (docs.count { it.extension == "pdf" } > 1) merging = true else toast(needTwo) }
            ), Modifier.fillMaxWidth())
            if (tab == 3) Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                SettingsPanel(onAbout)
            }
        }
    }
}

@Composable
fun Modifier.glass(): Modifier = if (Prefs.concept == 2) {
    val shadow = MaterialTheme.colorScheme.onSurface
    val fill = MaterialTheme.colorScheme.surface
    val shape = MaterialTheme.shapes.large
    drawBehind { drawRoundRect(shadow, Offset(4.dp.toPx(), 4.dp.toPx()), size, CornerRadius(14.dp.toPx())) }
        .background(fill, shape).border(2.dp, shadow, shape)
} else this
    .background(
        Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))),
        MaterialTheme.shapes.large)
    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)

@Composable
fun Thumbnail(file: File) {
    val context = LocalContext.current
    var locked by remember(file.path, file.lastModified()) { mutableStateOf(false) }
    val picture by produceState<android.graphics.Bitmap?>(null, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) {
            if (file.extension.lowercase() != "pdf") return@withContext null
            val cache = File(context.cacheDir, "thumbs/${file.path.hashCode()}_${file.lastModified()}.png")
            android.graphics.BitmapFactory.decodeFile(cache.path) ?: try {
                render(file, 0, 144).first.also { bitmap ->
                    cache.parentFile?.mkdirs()
                    cache.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
            } catch (e: SecurityException) {
                locked = true
                null
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(Modifier.size(48.dp, 64.dp).background(Color.White, RoundedCornerShape(6.dp)).border(1.dp, Color.LightGray, RoundedCornerShape(6.dp)), Alignment.Center) {
        val image = picture
        if (locked) Icon(painterResource(R.drawable.ic_lock), tr("Terkunci", "Locked"), tint = Color(0xFF4560F0))
        else if (image != null) androidx.compose.foundation.Image(image.asImageBitmap(), null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
        else Text(file.extension.uppercase(), color = Color(0xFF4560F0), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
    }
}
