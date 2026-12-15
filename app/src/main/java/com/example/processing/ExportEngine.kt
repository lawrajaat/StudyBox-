package com.example.processing

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.ExclusionAuditRecord
import com.example.model.FlashcardItem
import com.example.model.GeneratedArtifactItem
import com.example.model.KnowledgeChapter
import com.example.model.LearningLesson
import com.example.model.LearningProject
import com.example.model.ProjectFileRecord
import com.example.model.QuizQuestionItem
import com.example.model.SceneIndexItem
import com.example.model.TranscriptSegment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

enum class ExportType(val fileExtension: String, val mimeType: String) {
    TRANSCRIPT_TXT("txt", "text/plain"),
    KNOWLEDGE_BOOK_PDF("pdf", "application/pdf"),
    BENGALI_GUIDE_PDF("pdf", "application/pdf"),
    CHAPTER_NOTES_PDF("pdf", "application/pdf"),
    FLASHCARDS_CSV("csv", "text/csv"),
    FLASHCARDS_PDF("pdf", "application/pdf"),
    QUIZ_QA_PDF("pdf", "application/pdf"),
    SCENE_INDEX_CSV("csv", "text/csv"),
    SCENE_INDEX_PDF("pdf", "application/pdf"),
    COVERAGE_REPORT_JSON("json", "application/json"),
    COVERAGE_REPORT_CSV("csv", "text/csv"),
    EXCLUSION_AUDIT_CSV("csv", "text/csv"),
    ARTIFACTS_NOTES_TXT("txt", "text/plain")
}

class ExportEngine(private val context: Context) {

    private fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }

    private fun bengaliTypeface(): Typeface {
        return runCatching {
            ResourcesCompat.getFont(context, R.font.noto_sans_bengali) ?: Typeface.DEFAULT
        }.getOrDefault(Typeface.DEFAULT)
    }

    fun generateExport(
        type: ExportType,
        project: LearningProject,
        files: List<ProjectFileRecord>,
        transcripts: List<TranscriptSegment>,
        scenes: List<SceneIndexItem>,
        chapters: List<KnowledgeChapter>,
        lessons: List<LearningLesson>,
        flashcards: List<FlashcardItem>,
        quizzes: List<QuizQuestionItem>,
        exclusionAudits: List<ExclusionAuditRecord> = emptyList(),
        artifacts: List<GeneratedArtifactItem> = emptyList()
    ): Result<File> = runCatching {
        val safeProj = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifBlank { "project" }
        val fileName = "${safeProj}_${type.name.lowercase()}.${type.fileExtension}"
        val outFile = File(exportsDir(), fileName)

        when (type) {
            ExportType.TRANSCRIPT_TXT -> {
                if (transcripts.isEmpty()) error("No transcript segments available to export.")
                val text = buildString {
                    appendLine("AI SUPER LEARNING — FULL TRANSCRIPT")
                    appendLine("Project: ${project.name}")
                    appendLine("=".repeat(50))
                    transcripts.forEach { seg ->
                        appendLine("[${formatTimeMs(seg.startMs)} - ${formatTimeMs(seg.endMs)}] ${seg.fileName}")
                        if (seg.speaker.isNotBlank()) appendLine("Speaker: ${seg.speaker}")
                        if (seg.topicHeading.isNotBlank()) appendLine("Topic: ${seg.topicHeading}")
                        if (!seg.available) {
                            appendLine("[Transcript section unavailable]")
                        } else {
                            if (seg.textOriginal.isNotBlank()) appendLine(seg.textOriginal)
                            if (seg.textBengali.isNotBlank()) appendLine("বাংলা: ${seg.textBengali}")
                        }
                        appendLine()
                    }
                }
                outFile.writeText(text, Charsets.UTF_8)
            }

            ExportType.KNOWLEDGE_BOOK_PDF -> {
                if (chapters.isEmpty() && project.knowledgeOverviewBn.isBlank()) {
                    error("No knowledge book content available yet.")
                }
                val sections = mutableListOf<Pair<String, String>>()
                if (project.knowledgeOverviewBn.isNotBlank()) {
                    sections.add("সামগ্রিক সারসংক্ষেপ (Topic Overview)" to project.knowledgeOverviewBn)
                }
                chapters.forEachIndexed { idx, ch ->
                    val body = buildString {
                        appendLine(ch.explanationBn)
                        if (ch.concepts.isNotEmpty()) appendLine("\nমূল ধারণা: ${ch.concepts.joinToString(" • ")}")
                        if (ch.definitions.isNotEmpty()) appendLine("\nসংজ্ঞা:\n- ${ch.definitions.joinToString("\n- ")}")
                        if (ch.keyFacts.isNotEmpty()) appendLine("\nগুরুত্বপূর্ণ তথ্য:\n- ${ch.keyFacts.joinToString("\n- ")}")
                        if (ch.examples.isNotEmpty()) appendLine("\nউদাহরণ:\n- ${ch.examples.joinToString("\n- ")}")
                        if (ch.stepByStep.isNotEmpty()) appendLine("\nধাপে ধাপে:\n- ${ch.stepByStep.joinToString("\n- ")}")
                        if (ch.formulas.isNotEmpty()) appendLine("\nসূত্র:\n- ${ch.formulas.joinToString("\n- ")}")
                        if (ch.faqs.isNotEmpty()) appendLine("\nসাধারণ প্রশ্নোত্তর:\n- ${ch.faqs.joinToString("\n- ")}")
                        if (ch.sourceReferences.isNotEmpty()) appendLine("\nউৎস: ${ch.sourceReferences.joinToString(", ")}")
                    }
                    sections.add("অধ্যায় ${idx + 1}: ${ch.title}" to body)
                }
                if (project.finalSummaryBn.isNotBlank()) {
                    sections.add("চূড়ান্ত সারসংক্ষেপ (Final Summary)" to project.finalSummaryBn)
                }
                writePdfDocument(outFile, "${project.name} — Knowledge Book", sections)
            }

            ExportType.BENGALI_GUIDE_PDF -> {
                if (lessons.isEmpty() && chapters.isEmpty()) error("No Bengali learning guide content available yet.")
                val sections = lessons.mapIndexed { idx, l ->
                    val body = buildString {
                        appendLine(l.explanationBn)
                        if (l.practicalExample.isNotBlank()) appendLine("\nবাস্তব উদাহরণ: ${l.practicalExample}")
                        if (l.essentialFacts.isNotEmpty()) appendLine("\nজরুরি তথ্য:\n- ${l.essentialFacts.joinToString("\n- ")}")
                        if (l.mnemonic.isNotBlank()) appendLine("\nমনে রাখার কৌশল: ${l.mnemonic}")
                        if (l.checkQuestion.isNotBlank()) appendLine("\nনিজেকে যাচাই: ${l.checkQuestion}\nউত্তর: ${l.checkAnswer}")
                    }
                    "পাঠ ${idx + 1}: ${l.title}" to body
                }
                writePdfDocument(outFile, "${project.name} — সহজ বাংলা গাইড", sections)
            }

            ExportType.CHAPTER_NOTES_PDF -> {
                if (chapters.isEmpty()) error("No chapters available yet.")
                val sections = chapters.mapIndexed { idx, ch ->
                    "অধ্যায় ${idx + 1}: ${ch.title}" to buildString {
                        appendLine(ch.explanationBn)
                        if (ch.keyFacts.isNotEmpty()) appendLine("\nমূল পয়েন্ট:\n- ${ch.keyFacts.joinToString("\n- ")}")
                        if (ch.sourceReferences.isNotEmpty()) appendLine("\nউৎস: ${ch.sourceReferences.joinToString(", ")}")
                    }
                }
                writePdfDocument(outFile, "${project.name} — Chapter Notes", sections)
            }

            ExportType.FLASHCARDS_CSV -> {
                if (flashcards.isEmpty()) error("No flashcards available to export.")
                val csv = buildString {
                    appendLine("Topic,Front,Back_Bengali,Source,CorrectCount,IncorrectCount")
                    flashcards.forEach { card ->
                        appendLine(
                            listOf(
                                csvEscape(card.topic),
                                csvEscape(card.front),
                                csvEscape(card.backBn),
                                csvEscape(card.sourceRef),
                                card.correctCount.toString(),
                                card.incorrectCount.toString()
                            ).joinToString(",")
                        )
                    }
                }
                outFile.writeText(csv, Charsets.UTF_8)
            }

            ExportType.FLASHCARDS_PDF -> {
                if (flashcards.isEmpty()) error("No flashcards available to export.")
                val sections = flashcards.mapIndexed { idx, c ->
                    "ফ্ল্যাশকার্ড ${idx + 1} (${c.topic})" to "প্রশ্ন: ${c.front}\nউত্তর (বাংলা): ${c.backBn}\nউৎস: ${c.sourceRef}"
                }
                writePdfDocument(outFile, "${project.name} — Flashcards", sections)
            }

            ExportType.QUIZ_QA_PDF -> {
                if (quizzes.isEmpty()) error("No quiz questions available to export.")
                val sections = quizzes.mapIndexed { idx, q ->
                    val body = buildString {
                        appendLine("ধরন: ${q.questionType} | টপিক: ${q.topic}")
                        appendLine("প্রশ্ন: ${q.question}")
                        if (q.options.isNotEmpty()) appendLine("অপশন: ${q.options.joinToString(" | ")}")
                        appendLine("সঠিক উত্তর: ${q.correctAnswer}")
                        if (q.explanationBn.isNotBlank()) appendLine("ব্যাখ্যা: ${q.explanationBn}")
                        if (q.attempted) appendLine("আপনার উত্তর: ${q.userAnswer} (${if (q.answeredCorrectly) "সঠিক" else "ভুল"})")
                    }
                    "প্রশ্ন ${idx + 1}" to body
                }
                writePdfDocument(outFile, "${project.name} — Quiz Q&A", sections)
            }

            ExportType.SCENE_INDEX_CSV -> {
                if (scenes.isEmpty()) error("No scenes available to export.")
                val csv = buildString {
                    appendLine("File,Start,End,Title,VisualDescription,OnScreenText,SpokenExplanation")
                    scenes.forEach { s ->
                        appendLine(
                            listOf(
                                csvEscape(s.fileName),
                                formatTimeMs(s.startMs),
                                formatTimeMs(s.endMs),
                                csvEscape(s.title),
                                csvEscape(s.visualDescription),
                                csvEscape(s.onScreenText),
                                csvEscape(s.spokenExplanation)
                            ).joinToString(",")
                        )
                    }
                }
                outFile.writeText(csv, Charsets.UTF_8)
            }

            ExportType.SCENE_INDEX_PDF -> {
                if (scenes.isEmpty()) error("No scenes available to export.")
                val sections = scenes.map { s ->
                    "[${formatTimeMs(s.startMs)} - ${formatTimeMs(s.endMs)}] ${s.title}" to buildString {
                        appendLine("ফাইল: ${s.fileName}")
                        if (s.visualDescription.isNotBlank()) appendLine("দৃশ্য: ${s.visualDescription}")
                        if (s.onScreenText.isNotBlank()) appendLine("স্ক্রিন লেখা: ${s.onScreenText}")
                        if (s.spokenExplanation.isNotBlank()) appendLine("আলোচনা: ${s.spokenExplanation}")
                    }
                }
                writePdfDocument(outFile, "${project.name} — Scene Index", sections)
            }

            ExportType.COVERAGE_REPORT_JSON -> {
                val root = JSONObject().apply {
                    put("projectName", project.name)
                    put("detectedCourseTitle", project.detectedCourseTitle)
                    put("status", project.status)
                    put("isPreliminaryReady", project.isPreliminaryReady)
                    put("totalZips", project.totalZips)
                    put("extractedZips", project.extractedZips)
                    put("totalFiles", project.totalFiles)
                    put("supportedFiles", project.supportedFiles)
                    put("analyzedFiles", project.analyzedFiles)
                    put("cachedHits", project.cachedHits)
                    put("duplicateFiles", project.duplicateFiles)
                    put("excludedFiles", project.excludedFiles)
                    put("savedBytesByCleaner", project.savedBytesByCleaner)
                    put("failedFiles", project.failedFiles)
                    put("unsupportedFiles", project.unsupportedFiles)
                    put("totalVideoDurationMs", project.totalVideoDurationMs)
                    put("analyzedAudioMs", project.analyzedAudioMs)
                    put("visualSampledCoverageMs", project.visualCoverageMs)
                    put("visualSampledFramesCount", project.visualSampledFramesCount)
                    put("transcriptCoveragePct", project.transcriptCoveragePct)
                    put("missingVideoRanges", project.missingVideoRanges)
                    put("remainingWork", project.remainingWork)
                    val fileArr = JSONArray()
                    files.forEach { f ->
                        fileArr.put(JSONObject().apply {
                            put("relativePath", f.relativePath)
                            put("category", f.fileCategory)
                            put("sizeBytes", f.sizeBytes)
                            put("extractionStatus", f.extractionStatus)
                            put("analysisStatus", f.analysisStatus)
                            put("cleanerDecision", f.cleanerDecision)
                            put("fromFingerprintCache", f.fromFingerprintCache)
                            put("sampledFramesCount", f.sampledFramesCount)
                            put("qualityWarning", f.qualityWarning)
                            put("errorReason", f.errorReason)
                            put("missingRanges", f.missingRangesText)
                        })
                    }
                    put("files", fileArr)
                }
                outFile.writeText(root.toString(2), Charsets.UTF_8)
            }

            ExportType.COVERAGE_REPORT_CSV -> {
                val csv = buildString {
                    appendLine("RelativePath,Category,SizeBytes,ExtractionStatus,AnalysisStatus,CleanerDecision,FromCache,DurationMs,AudioProcessedMs,VisualSampledMs,SampledFrames,MissingRanges,ErrorReason")
                    files.forEach { f ->
                        appendLine(
                            listOf(
                                csvEscape(f.relativePath),
                                f.fileCategory,
                                f.sizeBytes.toString(),
                                f.extractionStatus,
                                f.analysisStatus,
                                f.cleanerDecision,
                                f.fromFingerprintCache.toString(),
                                f.durationMs.toString(),
                                f.audioProcessedMs.toString(),
                                f.visualCoveredMs.toString(),
                                f.sampledFramesCount.toString(),
                                csvEscape(f.missingRangesText),
                                csvEscape(f.errorReason)
                            ).joinToString(",")
                        )
                    }
                }
                outFile.writeText(csv, Charsets.UTF_8)
            }

            ExportType.EXCLUSION_AUDIT_CSV -> {
                if (exclusionAudits.isEmpty()) error("No exclusion audit records found.")
                val csv = buildString {
                    appendLine("FileName,Category,SizeBytes,Decision,Reason,DuplicateOf,ApprovedAtMs")
                    exclusionAudits.forEach { a ->
                        appendLine(
                            listOf(
                                csvEscape(a.fileName),
                                a.fileCategory,
                                a.sizeBytes.toString(),
                                a.decision,
                                csvEscape(a.reason),
                                csvEscape(a.duplicateOf),
                                a.approvedAtMs.toString()
                            ).joinToString(",")
                        )
                    }
                }
                outFile.writeText(csv, Charsets.UTF_8)
            }

            ExportType.ARTIFACTS_NOTES_TXT -> {
                if (artifacts.isEmpty() && project.overview5MinBn.isBlank()) {
                    error("No generated AI notes or artifacts available yet.")
                }
                val text = buildString {
                    appendLine("AI SUPER LEARNING — STUDY NOTES & GENERATED TOOLS")
                    appendLine("Project: ${project.name}")
                    appendLine("=".repeat(50))
                    if (project.overview5MinBn.isNotBlank()) {
                        appendLine("\n[5-MINUTE OVERVIEW]")
                        appendLine(project.overview5MinBn)
                    }
                    artifacts.forEach { art ->
                        appendLine("\n[${art.artifactType}] ${art.title}")
                        appendLine(art.contentText)
                        if (art.imagePath.isNotBlank()) appendLine("Image saved: ${art.imagePath}")
                        appendLine("-".repeat(40))
                    }
                }
                outFile.writeText(text, Charsets.UTF_8)
            }
        }
        outFile
    }

    fun shareFileIntent(file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun writePdfDocument(
        outFile: File,
        headerTitle: String,
        sections: List<Pair<String, String>>
    ) {
        val pdf = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val margin = 40
            val contentW = pageW - margin * 2
            val typeface = bengaliTypeface()

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 18f
                this.typeface = Typeface.create(typeface, Typeface.BOLD)
            }
            val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#047857")
                textSize = 13.5f
                this.typeface = Typeface.create(typeface, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 11f
                this.typeface = typeface
            }

            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var y = margin.toFloat()

            fun newPage() {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                y = margin.toFloat()
            }

            fun drawStaticText(text: String, paint: TextPaint, extraGap: Float) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.25f)
                    .build()
                var startLine = 0
                while (startLine < layout.lineCount) {
                    val availableH = pageH - margin - y
                    if (availableH < 28f) {
                        newPage()
                        continue
                    }
                    var endLine = startLine
                    val topOffset = layout.getLineTop(startLine)
                    while (endLine < layout.lineCount &&
                        (layout.getLineBottom(endLine) - topOffset) <= availableH
                    ) {
                        endLine++
                    }
                    if (endLine == startLine) {
                        newPage()
                        continue
                    }
                    page.canvas.save()
                    page.canvas.translate(margin.toFloat(), y - topOffset)
                    page.canvas.clipRect(0, topOffset, contentW, layout.getLineBottom(endLine - 1))
                    layout.draw(page.canvas)
                    page.canvas.restore()
                    y += (layout.getLineBottom(endLine - 1) - topOffset)
                    startLine = endLine
                }
                y += extraGap
            }

            drawStaticText(headerTitle, titlePaint, 16f)
            for ((heading, body) in sections) {
                if (y > pageH - margin - 60) newPage()
                drawStaticText(heading, headingPaint, 6f)
                drawStaticText(body.ifBlank { "-" }, bodyPaint, 14f)
            }
            pdf.finishPage(page)
            FileOutputStream(outFile).use { pdf.writeTo(it) }
        } finally {
            runCatching { pdf.close() }
        }
    }

    private fun csvEscape(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
