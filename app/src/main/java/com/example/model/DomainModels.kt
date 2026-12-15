package com.example.model

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
}

enum class AppLanguage(val code: String) {
    BN("bn"),
    EN("en")
}

enum class ThemePreference(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark")
}

enum class LearningSpeed(val labelBn: String, val labelEn: String) {
    SLOW("ধীরে ও বিস্তারিত", "Slow & Thorough"),
    NORMAL("স্বাভাবিক", "Balanced"),
    FAST("দ্রুত সারসংক্ষেপ", "Fast Track")
}

enum class ProjectStatus {
    CREATED,
    UPLOADING,
    EXTRACTING,
    SCANNING,
    AWAITING_CLEANER_APPROVAL,
    READING_DOCS,
    PROCESSING_AUDIO,
    ANALYZING_VIDEO,
    GENERATING_TRANSCRIPT,
    INDEXING,
    BUILDING_KNOWLEDGE_BOOK,
    PREPARING_LESSONS,
    FULL_ANALYSIS_COMPLETE,
    PARTIAL_ANALYSIS,
    PAUSED,
    FAILED
}

enum class FileCategory {
    VIDEO,
    DOCUMENT,
    IMAGE,
    AUDIO,
    SUBTITLE,
    ARCHIVE,
    UNSUPPORTED
}

enum class ExtractionStatus {
    PENDING,
    EXTRACTED,
    DUPLICATE,
    CORRUPTED,
    ENCRYPTED,
    UNSAFE_PATH,
    SKIPPED_LIMIT,
    FAILED
}

enum class AnalysisStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    CACHED,
    PARTIAL,
    EXCLUDED_BY_USER,
    FAILED,
    UNSUPPORTED
}

enum class CleanerDecision {
    KEEP,
    EXCLUDE_FROM_ANALYSIS,
    PENDING_REVIEW
}

enum class LearningMode {
    QUICK,
    COMPLETE,
    DEEP,
    REVISION
}

enum class MasteryStatus {
    PENDING,
    UNDERSTOOD,
    DIFFICULT
}

enum class QuestionType {
    MCQ,
    TRUE_FALSE,
    SHORT_ANSWER,
    FILL_BLANK,
    EXPLAIN_OWN_WORDS
}

enum class TutorDifficulty {
    EASY,
    MEDIUM,
    DEEP
}

enum class ArtifactType {
    PODCAST_SCRIPT,
    MIND_MAP,
    KNOWLEDGE_GRAPH,
    EXAM_PAPER,
    AUTO_NOTES,
    LANGUAGE_BRIDGE,
    PRACTICAL_TRAINER,
    INFOGRAPHIC_IMAGE
}

data class LearningProject(
    val id: String = "",
    val userId: String = "local_user",
    val name: String = "",
    val status: String = ProjectStatus.CREATED.name,
    val stageMessage: String = "",
    val isPreliminaryReady: Boolean = false,
    val detectedCourseTitle: String = "",
    val totalZips: Long = 0L,
    val extractedZips: Long = 0L,
    val totalFiles: Long = 0L,
    val supportedFiles: Long = 0L,
    val analyzedFiles: Long = 0L,
    val cachedHits: Long = 0L,
    val duplicateFiles: Long = 0L,
    val excludedFiles: Long = 0L,
    val failedFiles: Long = 0L,
    val unsupportedFiles: Long = 0L,
    val totalBytes: Long = 0L,
    val savedBytesByCleaner: Long = 0L,
    val totalVideoDurationMs: Long = 0L,
    val analyzedAudioMs: Long = 0L,
    val visualCoverageMs: Long = 0L,
    val visualSampledFramesCount: Long = 0L,
    val transcriptCoveragePct: Int = 0,
    val missingVideoRanges: String = "",
    val remainingWork: String = "",
    val overview5MinBn: String = "",
    val knowledgeOverviewBn: String = "",
    val finalSummaryBn: String = "",
    val zipNames: List<String> = emptyList(),
    val originalZipUris: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ProjectFileRecord(
    val id: String = "",
    val userId: String = "local_user",
    val fileName: String = "",
    val relativePath: String = "",
    val sourceZipName: String = "",
    val fileCategory: String = FileCategory.UNSUPPORTED.name,
    val extension: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val localPath: String = "",
    val extractionStatus: String = ExtractionStatus.PENDING.name,
    val analysisStatus: String = AnalysisStatus.PENDING.name,
    val cleanerSuggestedExclude: Boolean = false,
    val cleanerReason: String = "",
    val cleanerDecision: String = CleanerDecision.KEEP.name,
    val isDuplicate: Boolean = false,
    val duplicateOfPath: String = "",
    val qualityWarning: String = "",
    val dependencyGroup: String = "",
    val fromFingerprintCache: Boolean = false,
    val errorReason: String = "",
    val durationMs: Long = 0L,
    val audioProcessedMs: Long = 0L,
    val visualCoveredMs: Long = 0L,
    val sampledFramesCount: Long = 0L,
    val completedSegments: Long = 0L,
    val failedSegments: Long = 0L,
    val missingRangesText: String = "",
    val extractedPreview: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ExclusionAuditRecord(
    val id: String = "",
    val projectId: String = "",
    val fileId: String = "",
    val fileName: String = "",
    val fileCategory: String = "",
    val sizeBytes: Long = 0L,
    val decision: String = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
    val reason: String = "",
    val duplicateOf: String = "",
    val approvedAtMs: Long = System.currentTimeMillis()
)

data class MediaChunkCheckpoint(
    val id: String = "",
    val projectId: String = "",
    val fileId: String = "",
    val segmentIndex: Int = 0,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val status: String = AnalysisStatus.PENDING.name,
    val audioDone: Boolean = false,
    val visualFramesSampled: Int = 0,
    val summaryNote: String = "",
    val errorReason: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class TranscriptSegment(
    val id: String = "",
    val userId: String = "local_user",
    val fileId: String = "",
    val fileName: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val speaker: String = "",
    val topicHeading: String = "",
    val textOriginal: String = "",
    val textBengali: String = "",
    val importantTerms: List<String> = emptyList(),
    val available: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class SceneIndexItem(
    val id: String = "",
    val userId: String = "local_user",
    val fileId: String = "",
    val fileName: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val title: String = "",
    val visualDescription: String = "",
    val spokenExplanation: String = "",
    val onScreenText: String = "",
    val keyPoints: List<String> = emptyList(),
    val relatedTranscriptRef: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class KnowledgeChapter(
    val id: String = "",
    val userId: String = "local_user",
    val orderIndex: Long = 0L,
    val title: String = "",
    val explanationBn: String = "",
    val concepts: List<String> = emptyList(),
    val definitions: List<String> = emptyList(),
    val keyFacts: List<String> = emptyList(),
    val examples: List<String> = emptyList(),
    val stepByStep: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val diagramDescriptions: List<String> = emptyList(),
    val practicalApps: List<String> = emptyList(),
    val faqs: List<String> = emptyList(),
    val sourceReferences: List<String> = emptyList(),
    val epistemicLabel: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class LearningLesson(
    val id: String = "",
    val userId: String = "local_user",
    val orderIndex: Long = 0L,
    val priority: Long = 1L,
    val mode: String = LearningMode.QUICK.name,
    val title: String = "",
    val explanationBn: String = "",
    val practicalExample: String = "",
    val essentialFacts: List<String> = emptyList(),
    val checkQuestion: String = "",
    val checkAnswer: String = "",
    val mnemonic: String = "",
    val feynmanPrompt: String = "",
    val storyHook: String = "",
    val memoryPalaceCue: String = "",
    val masteryStatus: String = MasteryStatus.PENDING.name,
    val reviewCount: Long = 0L,
    val nextReviewAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class FlashcardItem(
    val id: String = "",
    val userId: String = "local_user",
    val topic: String = "",
    val front: String = "",
    val backBn: String = "",
    val sourceRef: String = "",
    val intervalDays: Long = 1L,
    val correctCount: Long = 0L,
    val incorrectCount: Long = 0L,
    val nextReviewAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class QuizQuestionItem(
    val id: String = "",
    val userId: String = "local_user",
    val topic: String = "",
    val questionType: String = QuestionType.MCQ.name,
    val question: String = "",
    val options: List<String> = emptyList(),
    val correctAnswer: String = "",
    val explanationBn: String = "",
    val userAnswer: String = "",
    val attempted: Boolean = false,
    val answeredCorrectly: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class TutorMessage(
    val id: String = "",
    val userId: String = "local_user",
    val role: String = "user",
    val text: String = "",
    val sourceRefs: List<String> = emptyList(),
    val difficulty: String = TutorDifficulty.EASY.name,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class GeneratedArtifactItem(
    val id: String = "",
    val projectId: String = "",
    val artifactType: String = ArtifactType.AUTO_NOTES.name,
    val title: String = "",
    val contentText: String = "",
    val imagePath: String = "",
    val sourceRefs: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class StudyPlanTask(
    val id: String = "",
    val projectId: String = "",
    val dayNumber: Int = 1,
    val titleBn: String = "",
    val focusTopic: String = "",
    val estimatedMinutes: Int = 15,
    val completed: Boolean = false,
    val dueAtMs: Long = System.currentTimeMillis()
)

data class LearnerStats(
    val totalXp: Int = 0,
    val streakDays: Int = 1,
    val lessonsMastered: Int = 0,
    val cardsReviewed: Int = 0,
    val quizzesCorrect: Int = 0,
    val lastActiveDateKey: String = ""
)

data class SelectedZipItem(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long
)

data class InAppNotification(
    val id: String,
    val title: String,
    val message: String,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class BottleneckTelemetry(
    val concurrencyLimit: Int = 2,
    val avgAiLatencyMs: Long = 0L,
    val recentTransientErrors: Int = 0,
    val batteryThrottled: Boolean = false,
    val reason: String = ""
)
