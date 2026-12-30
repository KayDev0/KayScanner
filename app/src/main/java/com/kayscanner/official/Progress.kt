package com.kayscanner.official

import androidx.compose.material3.*
import androidx.compose.runtime.*

object Progress {
    var page by mutableStateOf<Pair<Int, Int>?>(null)
    @Volatile var cancelled = false
    fun step(i: Int, count: Int) {
        if (cancelled) throw java.util.concurrent.CancellationException()
        page = i + 1 to count
    }
    fun reset() { page = null; cancelled = false }
}

@Composable
fun ProgressDialog() {
    val (now, count) = Progress.page ?: return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(tr("Halaman $now dari $count", "Page $now of $count")) },
        text = { LinearProgressIndicator(progress = { now.toFloat() / count }) },
        confirmButton = { TextButton({ Progress.cancelled = true }) { Text(tr("Batal", "Cancel")) } }
    )
}
