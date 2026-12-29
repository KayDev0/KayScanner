package com.kayscanner.official

import android.content.Intent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// Teks bisa dipilih untuk disalin, atau dibagikan seluruhnya.
@Composable
fun TextDialog(text: String, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        text = {
            SelectionContainer(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                androidx.compose.foundation.layout.Column {
                    Text(text)
                    val saved = tr("Tersimpan di Beranda", "Saved to Home")
                    listOf("txt", "docx").forEach { type ->
                        TextButton(onClick = {
                            val file = newFile(context, "Teks", type)
                            if (type == "txt") file.writeText(text) else writeDocx(file, text)
                            android.widget.Toast.makeText(context, saved, android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text(tr("Simpan sebagai ", "Save as ") + type.uppercase()) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.share)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } }
    )
}
