package com.kayscanner.official

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp

// Warna polos untuk isi dokumen, sama di semua tema.
class Paper(val back: Color, val sheet: Color, val ink: Color, val head: Color, val line: Color)

@Composable
fun paper(): Paper = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    Paper(Color(0xFF101218), Color(0xFF1B1E26), Color(0xFFE8E8EC), Color(0xFF242833), Color(0xFF343946))
else Paper(Color(0xFFF4F5F7), Color.White, Color(0xFF1A1A1A), Color(0xFFECEEF3), Color(0xFFD5D8DF))

// Penanda format memakai karakter khusus yang tidak ada di teks biasa, jadi garis ______ tetap aman.
const val BOLD = '\uE000'
const val ITALIC = '\uE001'
const val HEADING = '\uE002'

object HideMarks : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val out = AnnotatedString.Builder()
        val forward = IntArray(text.length + 1)
        val back = mutableListOf<Int>()
        var bold = false
        var italic = false
        var heading = false
        text.text.forEachIndexed { i, c ->
            forward[i] = back.size
            when (c) {
                BOLD -> bold = !bold
                ITALIC -> italic = !italic
                HEADING -> heading = true
                else -> {
                    val start = back.size
                    out.append(c)
                    back.add(i)
                    if (bold || italic || heading) out.addStyle(SpanStyle(
                        fontWeight = if (bold || heading) FontWeight.Bold else null,
                        fontStyle = if (italic) FontStyle.Italic else null,
                        fontSize = if (heading) 20.sp else androidx.compose.ui.unit.TextUnit.Unspecified
                    ), start, start + 1)
                    if (c == '\n') { bold = false; italic = false; heading = false }
                }
            }
        }
        forward[text.length] = back.size
        back.add(text.length)
        return TransformedText(out.toAnnotatedString(), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = forward[offset]
            override fun transformedToOriginal(offset: Int) = back[offset]
        })
    }
}
