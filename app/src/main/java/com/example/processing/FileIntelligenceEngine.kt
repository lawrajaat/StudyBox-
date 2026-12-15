package com.example.processing

import android.graphics.BitmapFactory
import com.example.model.CleanerDecision
import com.example.model.ExtractionStatus
import com.example.model.FileCategory
import com.example.model.KnowledgeChapter
import com.example.model.LearningProject
import com.example.model.ProjectFileRecord
import com.example.model.SceneIndexItem
import com.example.model.TranscriptSegment
import java.io.File
import kotlin.math.ln

data class CourseStructureReport(
    val detectedCourseTitle: String,
    val moduleCount: Int,
    val orderedModules: List<String>,
    val hasMediaAndSubtitles: Boolean
)

data class CleanerScanResult(
    val enrichedFiles: List<ProjectFileRecord>,
    val pendingReviewCount: Int,
    val suggestedSaveBytes: Long,
    val courseReport: CourseStructureReport
)

data class IndexedSnippet(
    val projectId: String,
    val projectName: String,
    val sourceRef: String,
    val snippetText: String,
    val score: Double
)

object FileIntelligenceEngine {
    const val PROCESSING_VERSION = 2

    private val junkExactNames = setOf(
        ".ds_store", "thumbs.db", "desktop.ini", ".gitkeep", ".gitignore", "icon\r"
    )
    private val junkExtensions = setOf(
        "tmp", "temp", "log", "bak", "swp", "swo", "cache", "ini", "lnk", "ds_store"
    )

    /**
     * Runs Smart ZIP Cleaner, Smart Course Detector, File Dependency Detector, and Content Quality Checker.
     * Never auto-excludes genuine learning files; only flags duplicates, junk/empty, or unreadable items
     * and pauses for explicit user approval when reviewable items exist.
     */
    fun scanAndEnrich(
        projectName: String,
        files: List<ProjectFileRecord>,
        mediaEngine: MediaSegmentationEngine? = null
    ): CleanerScanResult {
        val depGroups = buildDependencyMap(files)
        val enriched = mutableListOf<ProjectFileRecord>()
        var pendingReview = 0
        var suggestedBytes = 0L

        for (file in files) {
            val lowerName = file.fileName.lowercase()
            val lowerPath = file.relativePath.lowercase()
            val isMacOsJunk = lowerPath.contains("__macosx/") ||
                lowerName.startsWith("._") ||
                lowerName in junkExactNames ||
                file.extension.lowercase() in junkExtensions

            val isEmptyFile = file.extractionStatus == ExtractionStatus.EXTRACTED.name &&
                file.sizeBytes == 0L &&
                file.fileCategory != FileCategory.ARCHIVE.name

            val isUnreadableStatus = file.extractionStatus in setOf(
                ExtractionStatus.CORRUPTED.name,
                ExtractionStatus.ENCRYPTED.name,
                ExtractionStatus.UNSAFE_PATH.name,
                ExtractionStatus.SKIPPED_LIMIT.name,
                ExtractionStatus.FAILED.name
            )

            val dependencyGroup = depGroups[dependencyKey(file)] ?: ""
            val qualityWarn = if (file.extractionStatus == ExtractionStatus.EXTRACTED.name) {
                inspectQualityWarning(file, mediaEngine)
            } else ""

            val updated = when {
                file.isDuplicate || file.extractionStatus == ExtractionStatus.DUPLICATE.name -> {
                    pendingReview++
                    suggestedBytes += file.sizeBytes
                    file.copy(
                        cleanerSuggestedExclude = true,
                        cleanerReason = file.cleanerReason.ifBlank {
                            "হুবহু ডুপ্লিকেট (মূল: ${file.duplicateOfPath})"
                        },
                        cleanerDecision = CleanerDecision.PENDING_REVIEW.name,
                        dependencyGroup = dependencyGroup,
                        qualityWarning = qualityWarn
                    )
                }

                isMacOsJunk || isEmptyFile -> {
                    pendingReview++
                    suggestedBytes += file.sizeBytes
                    file.copy(
                        cleanerSuggestedExclude = true,
                        cleanerReason = if (isEmptyFile) {
                            "০ বাইটের খালি ফাইল"
                        } else {
                            "সিস্টেম জাঙ্ক / টেম্প ফাইল (শেখার উপাদান নয়)"
                        },
                        cleanerDecision = CleanerDecision.PENDING_REVIEW.name,
                        dependencyGroup = dependencyGroup,
                        qualityWarning = qualityWarn
                    )
                }

                isUnreadableStatus || file.fileCategory == FileCategory.UNSUPPORTED.name -> {
                    file.copy(
                        cleanerSuggestedExclude = true,
                        cleanerReason = file.errorReason.ifBlank { "অসমর্থিত বা ক্ষতিগ্রস্ত ফাইল" },
                        cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                        dependencyGroup = dependencyGroup,
                        qualityWarning = qualityWarn
                    )
                }

                else -> {
                    file.copy(
                        cleanerSuggestedExclude = false,
                        cleanerReason = "",
                        cleanerDecision = CleanerDecision.KEEP.name,
                        dependencyGroup = dependencyGroup,
                        qualityWarning = qualityWarn
                    )
                }
            }
            enriched.add(updated)
        }

        val courseReport = detectCourseStructure(projectName, enriched)
        return CleanerScanResult(
            enrichedFiles = enriched,
            pendingReviewCount = pendingReview,
            suggestedSaveBytes = suggestedBytes,
            courseReport = courseReport
        )
    }

    fun detectCourseStructure(projectName: String, files: List<ProjectFileRecord>): CourseStructureReport {
        val cleanFiles = files.filter {
            it.extractionStatus == ExtractionStatus.EXTRACTED.name &&
                it.fileCategory != FileCategory.UNSUPPORTED.name &&
                !it.isDuplicate
        }
        val folderCounts = mutableMapOf<String, Int>()
        cleanFiles.forEach { f ->
            val segs = f.relativePath.split('/').filter { it.isNotBlank() }
            if (segs.size >= 2) {
                val top = segs.first()
                folderCounts[top] = (folderCounts[top] ?: 0) + 1
            }
        }
        val detectedTitle = folderCounts.maxByOrNull { it.value }?.key
            ?.replace('_', ' ')
            ?.replace('-', ' ')
            ?.trim()
            ?.takeIf { it.length >= 3 }
            ?: projectName

        val modules = cleanFiles.mapNotNull { f ->
            val dir = f.relativePath.substringBeforeLast('/', "")
            dir.takeIf { it.isNotBlank() }
        }.distinct().sorted()

        val hasVideo = cleanFiles.any { it.fileCategory == FileCategory.VIDEO.name }
        val hasSub = cleanFiles.any { it.fileCategory == FileCategory.SUBTITLE.name }

        return CourseStructureReport(
            detectedCourseTitle = detectedTitle,
            moduleCount = modules.size.coerceAtLeast(1),
            orderedModules = modules.take(25),
            hasMediaAndSubtitles = hasVideo && hasSub
        )
    }

    private fun buildDependencyMap(files: List<ProjectFileRecord>): Map<String, String> {
        val groups = mutableMapOf<String, MutableList<ProjectFileRecord>>()
        for (f in files) {
            if (f.extractionStatus != ExtractionStatus.EXTRACTED.name) continue
            val key = dependencyKey(f)
            if (key.isNotBlank()) {
                groups.getOrPut(key) { mutableListOf() }.add(f)
            }
        }
        val result = mutableMapOf<String, String>()
        groups.forEach { (key, list) ->
            if (list.size >= 2) {
                result[key] = "একত্রিত গ্রুপ: ${list.joinToString(" + ") { it.fileName }.take(120)}"
            }
        }
        return result
    }

    private fun dependencyKey(file: ProjectFileRecord): String {
        val dir = file.relativePath.substringBeforeLast('/', "")
        val stem = file.fileName.substringBeforeLast('.').lowercase().trim()
        return "$dir/$stem".trim('/')
    }

    private fun inspectQualityWarning(file: ProjectFileRecord, mediaEngine: MediaSegmentationEngine?): String {
        val local = File(file.localPath)
        if (!local.exists()) return ""
        return when (file.fileCategory) {
            FileCategory.VIDEO.name -> {
                if (mediaEngine == null) return ""
                val meta = mediaEngine.inspectMedia(local)
                when {
                    !meta.hasAudio && !meta.hasVideo -> "ভিডিও মেটাডেটা পড়া যায়নি"
                    !meta.hasAudio -> "অডিও ট্র্যাক নেই — শুধু ভিজ্যুয়াল ফ্রেম বিশ্লেষণ হবে"
                    meta.width in 1..479 -> "নিম্ন রেজোলিউশন (${meta.width}x${meta.height})"
                    else -> ""
                }
            }
            FileCategory.IMAGE.name -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(local.absolutePath, opts)
                if (opts.outWidth in 1..149 || opts.outHeight in 1..149) {
                    "খুব ছোট ছবি (${opts.outWidth}x${opts.outHeight}) — OCR কম হতে পারে"
                } else ""
            }
            FileCategory.DOCUMENT.name -> {
                if (file.sizeBytes in 1L..20L) "খুব সংক্ষিপ্ত ডকুমেন্ট" else ""
            }
            else -> ""
        }
    }

    /**
     * BM25-inspired multi-project & single-project grounded retriever for "Ask All Files" & Personal AI Tutor.
     */
    fun retrieveRelevantSnippets(
        query: String,
        projectsById: Map<String, LearningProject>,
        transcripts: List<TranscriptSegment>,
        scenes: List<SceneIndexItem>,
        chapters: List<KnowledgeChapter>,
        files: List<ProjectFileRecord>,
        projectIdByEntityLookup: Map<String, String> = emptyMap(),
        maxResults: Int = 12
    ): List<IndexedSnippet> {
        val tokens = tokenize(query)
        val candidates = mutableListOf<IndexedSnippet>()

        transcripts.filter { it.available && (it.textOriginal.isNotBlank() || it.textBengali.isNotBlank()) }
            .forEach { t ->
                val text = "${t.topicHeading} ${t.textBengali} ${t.textOriginal}".trim()
                val score = scoreText(tokens, text)
                val pId = projectIdByEntityLookup[t.id] ?: ""
                val pName = projectsById[pId]?.name ?: ""
                candidates.add(
                    IndexedSnippet(
                        projectId = pId,
                        projectName = pName,
                        sourceRef = "${t.fileName} @ ${formatTimeMs(t.startMs)}",
                        snippetText = text.take(450),
                        score = score + 0.15
                    )
                )
            }

        scenes.forEach { s ->
            val text = "${s.title} ${s.visualDescription} ${s.onScreenText} ${s.spokenExplanation}".trim()
            val score = scoreText(tokens, text)
            val pId = projectIdByEntityLookup[s.id] ?: ""
            candidates.add(
                IndexedSnippet(
                    projectId = pId,
                    projectName = projectsById[pId]?.name ?: "",
                    sourceRef = "Scene: ${s.fileName} @ ${formatTimeMs(s.startMs)}",
                    snippetText = text.take(450),
                    score = score + 0.1
                )
            )
        }

        chapters.forEach { c ->
            val text = "${c.title}\n${c.explanationBn}\n${c.keyFacts.joinToString("; ")}"
            val score = scoreText(tokens, text)
            val pId = projectIdByEntityLookup[c.id] ?: ""
            candidates.add(
                IndexedSnippet(
                    projectId = pId,
                    projectName = projectsById[pId]?.name ?: "",
                    sourceRef = "অধ্যায়: ${c.title} (${c.sourceReferences.firstOrNull().orEmpty()})",
                    snippetText = text.take(600),
                    score = score + 0.25
                )
            )
        }

        files.filter { it.extractedPreview.isNotBlank() }.forEach { f ->
            val score = scoreText(tokens, "${f.fileName} ${f.extractedPreview}")
            candidates.add(
                IndexedSnippet(
                    projectId = "",
                    projectName = "",
                    sourceRef = f.fileName,
                    snippetText = f.extractedPreview.take(450),
                    score = score
                )
            )
        }

        return candidates
            .sortedByDescending { it.score }
            .take(maxResults)
    }

    private fun tokenize(raw: String): List<String> =
        raw.lowercase()
            .split(Regex("[\\s,.;:!?()\\[\\]{}\"']+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

    private fun scoreText(queryTokens: List<String>, doc: String): Double {
        if (queryTokens.isEmpty() || doc.isBlank()) return 0.1
        val lower = doc.lowercase()
        var score = 0.0
        for (tok in queryTokens) {
            var idx = lower.indexOf(tok)
            var count = 0
            while (idx >= 0 && count < 6) {
                count++
                idx = lower.indexOf(tok, idx + tok.length)
            }
            if (count > 0) {
                score += 1.0 + ln(1.0 + count)
            }
        }
        return score
    }
}
