package com.kayscanner.official

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity

@Composable
fun SignatureScreen(online: Boolean, onBack: () -> Unit) {
    val lines = remember { mutableStateListOf<Pair<Offset, Offset>>() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val stroke = with(LocalDensity.current) { 3.dp.toPx() }
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sign), style = MaterialTheme.typography.headlineSmall)
            if (!online) Text(stringResource(R.string.read_only))
            Canvas(
                Modifier.fillMaxWidth().height(240.dp).background(Color.White).clipToBounds()
                    .onSizeChanged { size = it }
                    .pointerInput(online) {
                        if (online) detectDragGestures { change, drag ->
                            change.consume()
                            lines.add(change.position - drag to change.position)
                        }
                    }
            ) {
                lines.forEach { (a, b) -> drawLine(Color.Black, a, b, strokeWidth = 3.dp.toPx()) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { lines.clear() }) { Text(stringResource(R.string.clear)) }
                Button(
                    enabled = online && lines.isNotEmpty(),
                    onClick = {
                        SignatureStore.save(context, lines, size, stroke)
                        onBack()
                    }
                ) { Text(stringResource(R.string.save)) }
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            }
        }
    }
}
