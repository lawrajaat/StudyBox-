package com.example.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.model.TranscriptSegment
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipFile

data class ParsedDocumentContent(
    val extractedText: String,
    val pageBitmaps: List<Bitmap> = emptyList(),
    val pageCount: Int = 0,
    val structureSummary: String = "",
    val error: String? = null
)

object DocumentAndSubtitleParser {

    fun parseDocument(file: File, extension: String): ParsedDocumentContent {
        return when (extension.lowercase()) {
            "txt", "md" -> parsePlainText(file)
            "csv" -> parseCsv(file)
            "rtf" -> parseRtf(file)
            "docx" -> parseDocx(file)
            "pptx" -> parsePptx(file)
            "xlsx" -> parseXlsx(file)
            "doc" -> parseLegacyDoc(file)
            "pdf" -> parsePdf(file)
            else -> ParsedDocumentContent("", error = "Unsupported document extension .$extension")
        }
    }

    private fun parsePlainText(file: File): ParsedDocumentContent {
        return runCatching {
            val text = file.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                var total = 0
                while (total < 120_000) {
                    val n = reader.read(buf)
                    if (n == -1) break
                    sb.append(buf, 0, n)
                    total += n
                }
                sb.toString()
            }
            ParsedDocumentContent(extractedText = text, structureSummary = "Plain text (${file.length()} bytes)")
        }.getOrElse { e ->
            ParsedDocumentContent("", error = e.localizedMessage ?: "Failed to read text file")
        }
    }

    private fun parseCsv(file: File): ParsedDocumentContent {
        return runCatching {
            val lines = file.bufferedReader(Charsets.UTF_8).use { r ->
                val list = mutableListOf<String>()
                var line = r.readLine()
                while (line != null && list.size < 250) {
                    list.add(line)
                    line = r.readLine()
                }
                list
            }
            val headers = lines.firstOrNull()?.split(',')?.map { it.trim().trim('"') } ?: emptyList()
            val summary = "CSV table with ${headers.size} columns (${headers.joinToString(", ")}), ${lines.size} sampled rows."
            ParsedDocumentContent(
                extractedText = buildString {
                    appendLine(summary)
                    lines.forEachIndexed { i, row -> appendLine("Row ${i + 1}: $row") }
                },
                structureSummary = summary
            )
        }.getOrElse { e ->
            ParsedDocumentContent("", error = e.localizedMessage ?: "Failed to parse CSV")
        }
    }

    private fun parseRtf(file: File): ParsedDocumentContent {
        return runCatching {
            val raw = file.readText(Charsets.UTF_8).take(200_000)
            val cleaned = raw
                .replace(Regex("\\\\par\\b"), "\n")
                .replace(Regex("\\\\line\\b"), "\n")
                .replace(Regex("\\\\tab\\b"), "\t")
                .replace(Regex("\\\\'[0-9a-fA-F]{2}"), " ")
                .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
                .replace(Regex("[{}]"), "")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            ParsedDocumentContent(extractedText = cleaned, structureSummary = "RTF document")
        }.getOrElse { e ->
            ParsedDocumentContent("", error = e.localizedMessage ?: "Failed to parse RTF")
        }
    }

    private fun parseDocx(file: File): ParsedDocumentContent {
        return runCatching {
            ZipFile(file).use { zip ->
                val parts = zip.entries().asSequence()
                    .filter {
                        it.name == "word/document.xml" ||
                            it.name.startsWith("word/header") ||
                            it.name.startsWith("word/footer")
                    }
                    .sortedBy { it.name }
                    .toList()
                if (parts.isEmpty()) {
                    return ParsedDocumentContent("", error = "Invalid DOCX: missing word/document.xml")
                }
                val sb = StringBuilder()
                for (entry in parts) {
                    zip.getInputStream(entry).use { stream ->
                        sb.appendLine(extractXmlTextTags(stream, setOf("t", "instrText"), setOf("p", "tr")))
                    }
                }
                val text = sb.toString().trim()
                ParsedDocumentContent(
                    extractedText = text,
                    structureSummary = "DOCX document (${parts.size} XML sections)"
                )
            }
        }.getOrElse { e ->
            ParsedDocumentContent("", error = "DOCX parse error: ${e.localizedMessage}")
        }
    }

    private fun parsePptx(file: File): ParsedDocumentContent {
        return runCatching {
            ZipFile(file).use { zip ->
                val slideRegex = Regex("ppt/slides/slide(\\d+)\\.xml")
                val slides = zip.entries().asSequence()
                    .mapNotNull { entry ->
                        val match = slideRegex.matchEntire(entry.name)
                        if (match != null) match.groupValues[1].toInt() to entry else null
                    }
                    .sortedBy { it.first }
                    .toList()
                val mediaCount = zip.entries().asSequence().count { it.name.startsWith("ppt/media/") }
                val sb = StringBuilder()
                for ((slideNum, entry) in slides) {
                    sb.appendLine("=== Slide $slideNum ===")
                    zip.getInputStream(entry).use { stream ->
                        sb.appendLine(extractXmlTextTags(stream, setOf("t"), setOf("p")))
                    }
                    val notesEntry = zip.getEntry("ppt/notesSlides/notesSlide$slideNum.xml")
                    if (notesEntry != null) {
                        zip.getInputStream(notesEntry).use { nStream ->
                            val notes = extractXmlTextTags(nStream, setOf("t"), setOf("p")).trim()
                            if (notes.isNotBlank()) {
                                sb.appendLine("[Slide $slideNum Notes]: $notes")
                            }
                        }
                    }
                }
                ParsedDocumentContent(
                    extractedText = sb.toString().trim(),
                    pageCount = slides.size,
                    structureSummary = "PPTX presentation: ${slides.size} slides, $mediaCount embedded media assets"
                )
            }
        }.getOrElse { e ->
            ParsedDocumentContent("", error = "PPTX parse error: ${e.localizedMessage}")
        }
    }

    private fun parseXlsx(file: File): ParsedDocumentContent {
        return runCatching {
            ZipFile(file).use { zip ->
                val sharedStrings = mutableListOf<String>()
                zip.getEntry("xl/sharedStrings.xml")?.let { ssEntry ->
                    zip.getInputStream(ssEntry).use { stream ->
                        val parser = XmlPullParserFactory.newInstance().apply {
                            isNamespaceAware = true
                        }.newPullParser()
                        parser.setInput(stream, null)
                        var current = StringBuilder()
                        var inSi = false
                        var inT = false
                        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                            when (parser.eventType) {
                                XmlPullParser.START_TAG -> when (parser.name) {
                                    "si" -> { inSi = true; current = StringBuilder() }
                                    "t" -> if (inSi) inT = true
                                }
                                XmlPullParser.TEXT -> if (inSi && inT) current.append(parser.text)
                                XmlPullParser.END_TAG -> when (parser.name) {
                                    "t" -> inT = false
                                    "si" -> {
                                        sharedStrings.add(current.toString())
                                        inSi = false
                                    }
                                }
                            }
                            parser.next()
                        }
                    }
                }

                val sheetEntries = zip.entries().asSequence()
                    .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                    .sortedBy { it.name }
                    .toList()

                val sb = StringBuilder()
                for ((idx, sheetEntry) in sheetEntries.withIndex()) {
                    sb.appendLine("=== Sheet ${idx + 1} (${sheetEntry.name.substringAfterLast('/')}) ===")
                    zip.getInputStream(sheetEntry).use { stream ->
                        val parser = XmlPullParserFactory.newInstance().apply {
                            isNamespaceAware = true
                        }.newPullParser()
                        parser.setInput(stream, null)
                        var rowCount = 0
                        var cellRef = ""
                        var cellType = ""
                        var formulaText = ""
                        var valueText = ""
                        var inF = false
                        var inV = false
                        val rowCells = mutableListOf<String>()

                        while (parser.eventType != XmlPullParser.END_DOCUMENT && rowCount < 180) {
                            when (parser.eventType) {
                                XmlPullParser.START_TAG -> when (parser.name) {
                                    "row" -> rowCells.clear()
                                    "c" -> {
                                        cellRef = parser.getAttributeValue(null, "r").orEmpty()
                                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                                        formulaText = ""
                                        valueText = ""
                                    }
                                    "f" -> inF = true
                                    "v", "t" -> inV = true
                                }
                                XmlPullParser.TEXT -> {
                                    if (inF) formulaText += parser.text
                                    if (inV) valueText += parser.text
                                }
                                XmlPullParser.END_TAG -> when (parser.name) {
                                    "f" -> inF = false
                                    "v", "t" -> inV = false
                                    "c" -> {
                                        val resolved = if (cellType == "s") {
                                            val idxVal = valueText.trim().toIntOrNull()
                                            if (idxVal != null && idxVal in sharedStrings.indices) sharedStrings[idxVal] else valueText
                                        } else valueText
                                        val display = buildString {
                                            if (cellRef.isNotBlank()) append("$cellRef:")
                                            append(resolved)
                                            if (formulaText.isNotBlank()) append(" [=$formulaText]")
                                        }
                                        if (resolved.isNotBlank() || formulaText.isNotBlank()) {
                                            rowCells.add(display)
                                        }
                                    }
                                    "row" -> {
                                        if (rowCells.isNotEmpty()) {
                                            rowCount++
                                            sb.appendLine(rowCells.joinToString(" | "))
                                        }
                                    }
                                }
                            }
                            parser.next()
                        }
                    }
                }
                ParsedDocumentContent(
                    extractedText = sb.toString().trim(),
                    pageCount = sheetEntries.size,
                    structureSummary = "XLSX workbook: ${sheetEntries.size} worksheets, ${sharedStrings.size} shared strings"
                )
            }
        }.getOrElse { e ->
            ParsedDocumentContent("", error = "XLSX parse error: ${e.localizedMessage}")
        }
    }

    private fun parseLegacyDoc(file: File): ParsedDocumentContent {
        return runCatching {
            val bytes = file.readBytes().take(500_000).toByteArray()
            // Extract readable ASCII/UTF-8 runs from OLE2 legacy binary .doc
            val ascii = String(bytes, Charset.forName("ISO-8859-1"))
            val runs = Regex("[\\x20-\\x7E\\n\\r\\t]{12,}").findAll(ascii)
                .map { it.value.trim() }
                .filter { !it.contains("Microsoft") && !it.contains("Root Entry") }
                .take(400)
                .joinToString("\n")
            if (runs.length < 30) {
                ParsedDocumentContent("", error = "Legacy binary .doc contains minimal plain text; convert to .docx or .pdf for full formatting.")
            } else {
                ParsedDocumentContent(extractedText = runs, structureSummary = "Legacy .doc text extraction")
            }
        }.getOrElse { e ->
            ParsedDocumentContent("", error = "DOC parse error: ${e.localizedMessage}")
        }
    }

    private fun parsePdf(file: File): ParsedDocumentContent {
        return runCatching {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val bitmaps = mutableListOf<Bitmap>()
            var totalPages = 0
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    totalPages = renderer.pageCount
                    // Render up to 12 pages cleanly at 1280px max width for Gemini Vision OCR + diagram reading
                    val pagesToRender = minOf(totalPages, 12)
                    for (i in 0 until pagesToRender) {
                        renderer.openPage(i).use { page ->
                            val scale = (1280f / page.width.coerceAtLeast(1)).coerceIn(0.6f, 2.0f)
                            val bmp = Bitmap.createBitmap(
                                (page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bmp)
                        }
                    }
                }
            }
            ParsedDocumentContent(
                extractedText = "PDF document with $totalPages pages (${bitmaps.size} pages rendered for multimodal Vision/OCR reading).",
                pageBitmaps = bitmaps,
                pageCount = totalPages,
                structureSummary = "PDF ($totalPages pages)"
            )
        }.getOrElse { e ->
            ParsedDocumentContent("", error = "PDF render error: ${e.localizedMessage}")
        }
    }

    fun parseSubtitles(
        file: File,
        extension: String,
        userId: String,
        fileId: String,
        fileName: String
    ): List<TranscriptSegment> {
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        if (raw.isBlank()) return emptyList()
        return when (extension.lowercase()) {
            "srt", "vtt" -> parseSrtOrVtt(raw, userId, fileId, fileName)
            "ass", "ssa" -> parseAssOrSsa(raw, userId, fileId, fileName)
            else -> emptyList()
        }
    }

    private fun parseSrtOrVtt(
        raw: String,
        userId: String,
        fileId: String,
        fileName: String
    ): List<TranscriptSegment> {
        val blocks = raw.replace("\r\n", "\n").split(Regex("\\n{2,}"))
        val timeRegex = Regex("(\\d{1,2}:)?\\d{2}:\\d{2}[.,]\\d{3}\\s*-->\\s*(\\d{1,2}:)?\\d{2}:\\d{2}[.,]\\d{3}")
        val result = mutableListOf<TranscriptSegment>()
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val timeIdx = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeIdx == -1) continue
            val times = lines[timeIdx].split("-->")
            val startMs = parseTimestampMs(times[0].trim())
            val endMs = parseTimestampMs(times.getOrElse(1) { times[0] }.trim().substringBefore(" "))
            val text = lines.drop(timeIdx + 1).joinToString(" ").replace(Regex("<[^>]+>"), "").trim()
            if (text.isNotBlank()) {
                result.add(
                    TranscriptSegment(
                        userId = userId,
                        fileId = fileId,
                        fileName = fileName,
                        startMs = startMs,
                        endMs = maxOf(startMs, endMs),
                        textOriginal = text,
                        available = true
                    )
                )
            }
        }
        return result
    }

    private fun parseAssOrSsa(
        raw: String,
        userId: String,
        fileId: String,
        fileName: String
    ): List<TranscriptSegment> {
        val result = mutableListOf<TranscriptSegment>()
        for (line in raw.lines()) {
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val parts = line.substringAfter(":").split(",", limit = 10)
            if (parts.size < 10) continue
            val startMs = parseAssTimeMs(parts[1].trim())
            val endMs = parseAssTimeMs(parts[2].trim())
            val speaker = parts[4].trim()
            val text = parts[9].replace(Regex("\\{[^}]*}"), "").replace("\\N", " ").trim()
            if (text.isNotBlank()) {
                result.add(
                    TranscriptSegment(
                        userId = userId,
                        fileId = fileId,
                        fileName = fileName,
                        startMs = startMs,
                        endMs = maxOf(startMs, endMs),
                        speaker = speaker,
                        textOriginal = text,
                        available = true
                    )
                )
            }
        }
        return result
    }

    private fun parseTimestampMs(raw: String): Long {
        val clean = raw.replace(',', '.')
        val parts = clean.split(":")
        return when (parts.size) {
            3 -> {
                val h = parts[0].toLongOrNull() ?: 0L
                val m = parts[1].toLongOrNull() ?: 0L
                val s = (parts[2].toDoubleOrNull() ?: 0.0) * 1000.0
                h * 3600_000L + m * 60_000L + s.toLong()
            }
            2 -> {
                val m = parts[0].toLongOrNull() ?: 0L
                val s = (parts[1].toDoubleOrNull() ?: 0.0) * 1000.0
                m * 60_000L + s.toLong()
            }
            else -> 0L
        }
    }

    private fun parseAssTimeMs(raw: String): Long {
        val parts = raw.split(":")
        if (parts.size != 3) return 0L
        val h = parts[0].toLongOrNull() ?: 0L
        val m = parts[1].toLongOrNull() ?: 0L
        val s = (parts[2].toDoubleOrNull() ?: 0.0) * 1000.0
        return h * 3600_000L + m * 60_000L + s.toLong()
    }

    private fun extractXmlTextTags(
        stream: InputStream,
        textTags: Set<String>,
        breakTags: Set<String>
    ): String {
        val parser = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }.newPullParser()
        parser.setInput(stream, null)
        val sb = StringBuilder()
        var inText = false
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name in textTags) inText = true
                }
                XmlPullParser.TEXT -> {
                    if (inText) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name in textTags) {
                        inText = false
                        sb.append(' ')
                    } else if (parser.name in breakTags) {
                        sb.append('\n')
                    }
                }
            }
            parser.next()
        }
        return sb.toString()
    }
}
