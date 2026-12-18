package com.ameen.aibuilderstudio.engine

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.ameen.aibuilderstudio.core.Csv
import com.ameen.aibuilderstudio.core.Office
import com.ameen.aibuilderstudio.core.Zips
import java.io.ByteArrayOutputStream

object FileEngine {
    val formats = listOf("pdf", "docx", "xlsx", "pptx", "csv", "txt", "json", "xml", "html", "css", "js", "kt", "java", "py", "zip")

    fun create(name: String, format: String, text: String): ByteArray = when (format) {
        "pdf" -> pdf(text)
        "docx" -> Office.docx(text)
        "xlsx" -> Office.xlsx(Csv.parse(text))
        "pptx" -> Office.pptx(text)
        "zip" -> Zips.zipMap(mapOf("$name.txt" to text.toByteArray()))
        else -> text.toByteArray()
    }

    private fun pdf(text: String): ByteArray {
        val doc = PdfDocument()
        val paint = Paint().apply { textSize = 11f; isAntiAlias = true }
        val width = 595; val height = 842; val margin = 48f
        val lines = text.split("\n").flatMap { raw ->
            if (raw.isEmpty()) listOf("") else buildList {
                var rest = raw
                while (rest.isNotEmpty()) {
                    var n = paint.breakText(rest, true, width - 2 * margin, null).coerceAtLeast(1)
                    if (n < rest.length) rest.lastIndexOf(' ', n - 1).let { if (it > 0) n = it + 1 }
                    add(rest.take(n)); rest = rest.drop(n)
                }
            }
        }
        val perPage = ((height - 2 * margin) / 16f).toInt()
        lines.chunked(perPage).ifEmpty { listOf(listOf("")) }.forEachIndexed { i, page ->
            val p = doc.startPage(PdfDocument.PageInfo.Builder(width, height, i + 1).create())
            page.forEachIndexed { j, line -> p.canvas.drawText(line, margin, margin + 16f * (j + 1), paint) }
            doc.finishPage(p)
        }
        return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
    }
}
