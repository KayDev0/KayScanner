package com.kayscanner.official

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(file: File, online: Boolean, onOpen: (File) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by rememberSaveable(file.path) { mutableIntStateOf(Prefs.page.also { Prefs.page = 0 }) }
    var version by remember(file) { mutableIntStateOf(0) }
    var before by remember(file) { mutableStateOf(false) }
    var confirmRevert by remember { mutableStateOf(false) }
    var placing by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val locked by produceState(false, file, version) {
        value = withContext(Dispatchers.IO) { isLocked(file) }
    }
    var problem by remember(file) { mutableStateOf<Throwable?>(null) }
    var opened by remember(file) { mutableStateOf<File?>(null) }
    var removing by remember { mutableStateOf(false) }
    // Salinan sementara dihapus saat keluar dari dokumen
    DisposableEffect(file) { onDispose { File(context.cacheDir, "view/${file.name}").delete() } }
    var slow by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) { kotlinx.coroutines.delay(2500); slow = true }
    LaunchedEffect(problem) {
        if (problem is SecurityException && opened == null) {
            opened = withContext(Dispatchers.IO) { runCatching { plainCopy(context, file) }.getOrNull() }
        }
    }
    val shown by produceState<Pair<Bitmap, Int>?>(null, file, index, version, before, opened) {
        value = withContext(Dispatchers.IO) { runCatching {
                val source = if (before) original(context, file) else opened ?: file
                render(source, index.coerceAtMost(render(source, 0, 100).second - 1), 1800)
            }.getOrNull() }
    }
    fun toast(id: Int) = Toast.makeText(context, id, Toast.LENGTH_SHORT).show()
    var ask by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val saved = tr("Perubahan disimpan", "Changes saved")
    val failed = tr("Gagal", "Failed")
    val noSign = tr("Buat tanda tangan dulu", "Create a signature first")
    fun message(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
    fun work(success: String = saved, block: () -> Any?) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(block) }
            if (!Progress.cancelled) message(if (result.isSuccess) success else failed)
            if (result.isSuccess) notifyDone(context, success)
            busy = false
            val stopped = Progress.cancelled
            Progress.reset()
            if (stopped) return@launch
            val output = result.getOrNull() as? File
            if (output != null && output != file) onOpen(output)
            else {
                runCatching { render(file, 0, 100).second }.onSuccess { index = index.coerceIn(0, it - 1) }
                version++
            }
        }
    }
    val savedFile = tr("Tersimpan", "Saved")
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) work(savedFile) {
            context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }
    }
    fun share() {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }
    var form by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val noForm = tr("PDF ini tidak punya kolom isian", "This PDF has no form fields")
    fun openForm() {
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { formFields(file) }.getOrNull() }
            if (found.isNullOrEmpty()) message(noForm) else form = found
        }
    }
    form?.let { fields ->
        val values = remember(fields) { mutableStateMapOf(*fields.toTypedArray()) }
        val boxes = remember(fields) { fields.map { it.first }.toSet() }
        AlertDialog(
            onDismissRequest = { form = null },
            title = { Text(tr("Isi formulir", "Fill form")) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    boxes.forEach { name ->
                        OutlinedTextField(values[name].orEmpty(), { values[name] = it }, label = { Text(name) })
                    }
                    Text(tr("Untuk kotak centang, isi 1 untuk mencentang.", "For checkboxes, enter 1 to tick."))
                }
            },
            confirmButton = {
                TextButton({
                    val filled = values.toMap().filter { (name, value) -> value != fields.first { it.first == name }.second }
                    form = null
                    work { fillForm(context, file, filled) }
                }) { Text("OK") }
            }
        )
    }
    ask?.let { kind ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = {
                Text(when (kind) {
                    "wm" -> tr("Teks watermark", "Watermark text")
                    "lock" -> tr("Kata sandi baru", "New password")
                    "name" -> tr("Nama baru", "New name")
                    else -> tr("Pindahkan ke Sampah?", "Move to Trash?")
                })
            },
            text = { if (kind != "delete") OutlinedTextField(input, { input = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = kind == "delete" || input.isNotBlank(), onClick = {
                    val value = input.trim()
                    ask = null
                    when (kind) {
                                                "lock" -> work { lockDocument(context, file, value) }
                        "name" -> if (moveDoc(context, file, free(file.parentFile!!, newFile(context, value).nameWithoutExtension, "pdf"))) onBack() else message(failed)
                        else -> if (trash(context, file)) onBack() else message(failed)
                    }
                }) { Text("OK") }
            }
        )
    }
    var text by remember(file, index) { mutableStateOf<String?>(null) }
    fun read(bitmap: Bitmap) {
        busy = true
        val page = index
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener {
                if (page == index) {
                    if (it.text.isBlank()) toast(R.string.no_text) else text = it.text
                }
            }
            .addOnFailureListener { toast(R.string.failed) }
            .addOnCompleteListener { busy = false; recognizer.close() }
    }
    text?.let { TextDialog(it) { text = null } }
    var drawing by remember { mutableStateOf(false) }
    var levels by remember { mutableStateOf(false) }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) work(savedFile) { toImages(context, file, uri) }
    }
    if (levels) AlertDialog(
        onDismissRequest = { levels = false }, confirmButton = {},
        title = { Text(tr("Tingkat kompres", "Compression level")) },
        text = {
            Column {
                listOf(Triple(tr("Rendah", "Low"), 1400, 0.8f), Triple(tr("Sedang", "Medium"), 1000, 0.6f), Triple(tr("Tinggi", "High"), 750, 0.4f))
                    .forEach { (label, width, quality) ->
                        TextButton({ levels = false; work { compress(context, file, width, quality) } }) { Text(label) }
                    }
            }
        }
    )
    var night by rememberSaveable { mutableStateOf(false) }
    var marking by remember { mutableStateOf(false) }
    var marks by remember(file) { mutableStateOf(meta(context).getStringSet("bm:${file.name}", emptySet()).orEmpty().toSet()) }
    var showMarks by remember { mutableStateOf(false) }
    if (marking) WatermarkDialog({ marking = false }) { m ->
        marking = false
        work { watermark(context, file, m.bitmap, m.fx, m.fy, m.scale, m.opacity, m.angle, m.tiled) }
    }
    if (showMarks) AlertDialog(
        onDismissRequest = { showMarks = false }, confirmButton = {},
        title = { Text("Bookmark") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (marks.isEmpty()) Text(tr("Belum ada bookmark", "No bookmarks"))
                marks.map { it.toInt() }.sorted().forEach { page ->
                    TextButton({ index = page.coerceAtMost((shown?.second ?: 1) - 1); showMarks = false }) { Text(tr("Halaman ", "Page ") + (page + 1)) }
                }
            }
        }
    )
    val canvasPage = shown
    if (drawing && canvasPage != null) {
        Annotate(canvasPage.first, { drawing = false }) { overlay ->
            drawing = false
            work { annotate(context, file, index, overlay) }
        }
        return
    }
    var arranging by remember { mutableStateOf(false) }
    var redacting by remember { mutableStateOf(false) }
    if (arranging) {
        Organizer(file, { arranging = false }) { order -> arranging = false; work { arrange(context, file, order) } }
        return
    }
    if (redacting) {
        Redact(file, index, { redacting = false }) { boxes -> redacting = false; work(savedFile) { redact(context, file, boxes) } }
        return
    }
    val signing = placing
    val current = shown
    if (signing != null && current != null) {
        PlaceSignature(current.first, signing, { placing = null }, { placing = it }) { fx, fy, scale, all ->
            placing = null
            work { signPdf(context, file, index, signing, fx, fy, scale, all) }
        }
        return
    }
    val colors = paper()
    Scaffold(containerColor = colors.back, contentColor = colors.ink) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize(), Arrangement.spacedBy(8.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            val pages = shown?.second ?: 0
            var zoom by remember(index) { mutableFloatStateOf(1f) }
            var pan by remember(index) { mutableStateOf(Offset.Zero) }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .pointerInput(index) {
                    detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else 2.5f; pan = Offset.Zero })
                }
                .pointerInput(index, pages) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipe = Offset.Zero
                        var pinched = false
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size > 1) pinched = true
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            val move = event.calculatePan()
                            if (zoom > 1f) {
                                val x = size.width * (zoom - 1) / 2
                                val y = size.height * (zoom - 1) / 2
                                pan = Offset((pan.x + move.x).coerceIn(-x, x), (pan.y + move.y).coerceIn(-y, y))
                            } else {
                                pan = Offset.Zero
                                swipe += move
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } while (event.changes.any { it.pressed })
                        // Geser ke atas atau kiri untuk halaman berikutnya
                        val main = if (kotlin.math.abs(swipe.x) > kotlin.math.abs(swipe.y)) swipe.x else swipe.y
                        if (!pinched && zoom == 1f && kotlin.math.abs(main) > 150f) {
                            if (main < 0 && index < pages - 1) index++ else if (main > 0 && index > 0) index--
                        }
                    }
                }) {
                shown?.let {
                    Image(it.first.asImageBitmap(), file.name, Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y), colorFilter = if (night) ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))) else null)
                }
                    ?: if (!before && locked) {
                    var password by remember { mutableStateOf("") }
                    var note by remember { mutableStateOf("") }
                    val wrong = tr("Sandi salah", "Wrong password")
                    var popup by remember { mutableStateOf(true) }
                    Button({ popup = true }, Modifier.align(Alignment.Center)) { Text(tr("Masukkan sandi", "Enter password")) }
                    if (popup) AlertDialog(
                        onDismissRequest = { popup = false },
                        title = { Text(tr("PDF terkunci", "Locked PDF")) },
                        dismissButton = { TextButton({ popup = false }) { Text(tr("Tutup", "Close")) } },
                        text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    Text(tr("Masukkan sandi untuk membuka file ini.", "Enter the password to open this file."))
                    OutlinedTextField(password, { password = it; note = "" }, singleLine = true, label = { Text(tr("Sandi", "Password")) },
                        visualTransformation = PasswordVisualTransformation())
                    if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.error)
                    problem?.let { Text("${it.javaClass.simpleName}: ${it.message}", style = MaterialTheme.typography.labelSmall) }
                    }
                        },
                        confirmButton = {
                    Button(onClick = {
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { unlock(context, file, password) } }
                            busy = false
                            result.onSuccess { opened = it }.onFailure {
                                note = if (it is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) wrong
                                    else "${it.javaClass.simpleName}: ${it.message}"
                            }
                        }
                    }, enabled = password.isNotEmpty() && !busy) { Text(tr("Buka sandi", "Unlock")) }
                        }
                    )
                    Unit
                } else Text(
                    if (problem == null) tr("Memuat...", "Loading...")
                    else tr("Gagal membuka: ", "Could not open: ") + problem?.javaClass?.simpleName
                )
            }
            val count = shown?.second ?: 0
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton(onClick = { index-- }, enabled = index > 0) { Text(stringResource(R.string.previous)) }
                Text("${index + 1} / $count")
                TextButton(onClick = { index++ }, enabled = index < count - 1) { Text(stringResource(R.string.next)) }
            }
            val changed = remember(version) { original(context, file).exists() }
            val canUndo = remember(version) { previous(context, file).exists() }
            if (changed) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                FilterChip(before, { before = !before }, { Text(if (before) tr("Sebelum", "Before") else tr("Sesudah", "After")) })
                TextButton({ work { undo(context, file) } }, enabled = online && !busy && canUndo) { Text(tr("Urungkan", "Undo")) }
                TextButton({ confirmRevert = true }, enabled = online && !busy) { Text(tr("Kembalikan asli", "Revert")) }
            }
            if (confirmRevert) AlertDialog(
                onDismissRequest = { confirmRevert = false },
                title = { Text(tr("Kembalikan ke versi asli?", "Revert to the original?")) },
                text = { Text(tr("Semua perubahan akan hilang.", "All changes will be lost.")) },
                confirmButton = { TextButton({ confirmRevert = false; before = false; work { revert(context, file) } }) { Text("OK") } },
                dismissButton = { TextButton({ confirmRevert = false }) { Text(tr("Batal", "Cancel")) } }
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val any = online && !busy && !before
            val page = any && count > 0
            fun open(kind: String) { input = ""; ask = kind }
            val tools = listOf(
                Tool(tr("Baca teks", "Read text"), page, R.drawable.ic_ocr) { shown?.let { read(it.first) } },
                Tool(tr("Tanda tangani", "Sign"), page, R.drawable.ic_sign) {
                    val signature = runCatching { SignatureStore.load(context) }.onSuccess { problem = null }.onFailure { problem = it }.getOrNull()
                    placing = signature ?: textBitmap(java.text.DateFormat.getDateInstance().format(java.util.Date()))
                },
                Tool(tr("Isi formulir", "Fill form"), page, R.drawable.ic_file) { openForm() },
                Tool(tr("Atur halaman", "Organize"), page, R.drawable.ic_tools) { arranging = true },
                Tool(tr("Sensor data", "Redact"), page, R.drawable.ic_shield) { redacting = true },
                Tool("Watermark", page, R.drawable.ic_water) { marking = true },
                Tool(tr("Bisa dicari", "Searchable"), page, R.drawable.ic_search) { work { makeSearchable(context, file) } },
                Tool(tr("Putar halaman", "Rotate page"), page, R.drawable.ic_rotate) { work { rotate(context, file, index) } },
                Tool(tr("Ambil halaman", "Extract page"), page, R.drawable.ic_up) { work { extractPage(context, file, index) } },
                Tool(tr("Hapus halaman", "Delete page"), page && count > 1, R.drawable.ic_trash) { work { removePage(context, file, index) } },
                Tool(tr("Kompres", "Compress"), page, R.drawable.ic_zip) { levels = true },
                Tool(tr("Coret dan teks", "Draw and text"), page, R.drawable.ic_pen) { drawing = true },
                Tool(tr("Geser ke depan", "Move earlier"), page && index > 0, R.drawable.ic_prev) { val from = index; work { movePage(context, file, from, from - 1) }; index = from - 1 },
                Tool(tr("Geser ke belakang", "Move later"), page && index < count - 1, R.drawable.ic_nxt) { val from = index; work { movePage(context, file, from, from + 1) }; index = from + 1 },
                Tool(tr("Pisah semua", "Split all"), page && count > 1, R.drawable.ic_file) { work(savedFile) { splitAll(context, file) } },
                Tool(tr("Jadi JPG", "To JPG"), page, R.drawable.ic_image) { images.launch(null) },
                Tool(tr("Kunci sandi", "Lock"), page, R.drawable.ic_lock) { open("lock") },
                Tool(tr("Bagikan", "Share"), any, R.drawable.ic_send) { share() },
                Tool(tr("Simpan ke HP", "Save to phone"), any, R.drawable.ic_imp) { export.launch(file.name) },
                Tool(tr("Ubah nama", "Rename"), any, R.drawable.ic_pen) { open("name") },
                Tool(tr("Hapus file", "Delete file"), any, R.drawable.ic_trash) { open("delete") }
            )
            var more by remember { mutableStateOf(false) }
            val marked = "$index" in marks
            val extra = tools.filterIndexed { i, t -> i > 1 && t.icon != R.drawable.ic_send } + listOf(
                Tool(if (marked) tr("Hapus tanda", "Unmark") else tr("Tandai halaman", "Bookmark page"), count > 0, R.drawable.ic_add) {
                    marks = if (marked) marks - "$index" else marks + "$index"
                    meta(context).edit().putStringSet("bm:${file.name}", marks).apply()
                },
                Tool("Bookmark (${marks.size})", true, R.drawable.ic_file) { showMarks = true },
                Tool(if (night) tr("Mode terang", "Light") else tr("Mode malam", "Night"), true, R.drawable.ic_water) { night = !night }
            )
            val temporary = opened
            if (temporary != null) Text(tr("Dibuka sementara. File asli tidak diubah.", "Opened temporarily. The original is unchanged."), style = MaterialTheme.typography.labelSmall)
            val share = tools.first { it.icon == R.drawable.ic_send }
            ToolGrid(
                if (temporary == null) listOf(tools[1], tools[0], share, Tool(tr("Lainnya", "More"), true, R.drawable.ic_tools) { more = true })
                else listOf(tools[0], share,
                    Tool(tr("Hapus sandi", "Remove password"), online && !busy, R.drawable.ic_lock) { removing = true },
                    Tool(if (night) tr("Mode terang", "Light") else tr("Mode malam", "Night"), true, R.drawable.ic_water) { night = !night }),
                Modifier.height(80.dp), 4)
            if (removing && temporary != null) AlertDialog(
                onDismissRequest = { removing = false },
                title = { Text(tr("Hapus sandi permanen?", "Remove the password permanently?")) },
                text = { Text(tr("Setelah ini file bisa dibuka tanpa sandi.", "The file will then open without a password.")) },
                confirmButton = { TextButton({
                    removing = false
                    work {
                        val copy = File(context.cacheDir, "permanent.pdf")
                        temporary.copyTo(copy, overwrite = true)
                        commit(context, file, copy)
                        opened = null
                        Unit
                    }
                }) { Text("OK") } },
                dismissButton = { TextButton({ removing = false }) { Text(tr("Batal", "Cancel")) } }
            )
            if (more) AlertDialog(
                onDismissRequest = { more = false },
                confirmButton = { TextButton({ more = false }) { Text(tr("Tutup", "Close")) } },
                text = {
                    ToolGrid(extra.map { t -> Tool(t.label, t.enabled, t.icon) { more = false; t.run() } }, Modifier.height(440.dp))
                }
            )
        }
    }
}
