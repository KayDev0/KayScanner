package com.kayscanner.official

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun DocBar(title: String, onBack: () -> Unit, online: Boolean, canRevert: Boolean, onExport: () -> Unit, onDelete: () -> Unit, onRevert: () -> Unit) {
    var ask by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(painterResource(R.drawable.ic_prev), tr("Simpan dan kembali", "Save and back")) }
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        if (canRevert) IconButton({ ask = 1 }, enabled = online) { Icon(painterResource(R.drawable.ic_rotate), tr("Kembalikan ke asli", "Revert")) }
        IconButton(onExport, enabled = online) { Icon(painterResource(R.drawable.ic_imp), tr("Simpan ke HP", "Save to phone")) }
        IconButton({ ask = 2 }, enabled = online) { Icon(painterResource(R.drawable.ic_trash), tr("Hapus", "Delete")) }
    }
    if (ask > 0) AlertDialog(
        onDismissRequest = { ask = 0 },
        title = { Text(if (ask == 1) tr("Kembalikan ke versi asli?", "Revert to the original?") else tr("Pindahkan ke Sampah?", "Move to Trash?")) },
        confirmButton = { TextButton({ val kind = ask; ask = 0; if (kind == 1) onRevert() else onDelete() }) { Text("OK") } },
        dismissButton = { TextButton({ ask = 0 }) { Text(tr("Batal", "Cancel")) } }
    )
}

@Composable
fun SaveWarning(onSave: () -> Unit, onDiscard: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Sebagian isi bisa hilang", "Some content may be lost")) },
        text = { Text(tr("File ini dibuat di aplikasi lain. Menyimpan dari KayScanner bisa menghilangkan format, gambar, tabel, atau lembar lain. Versi asli tetap bisa dikembalikan.",
            "This file was made in another app. Saving here may remove formatting, images, tables or other sheets. You can still revert to the original.")) },
        confirmButton = { TextButton(onSave) { Text(tr("Simpan", "Save")) } },
        dismissButton = {
            Row {
                TextButton(onDiscard) { Text(tr("Buang", "Discard")) }
                TextButton(onCancel) { Text(tr("Batal", "Cancel")) }
            }
        }
    )
}
