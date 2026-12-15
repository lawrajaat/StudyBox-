package com.example.processing

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.GeminiLearningEngine
import com.example.data.LocalAppSettings
import com.example.data.LocalProjectRepository
import com.example.data.local.FileFingerprintCacheEntity
import com.example.model.AnalysisStatus
import com.example.model.BottleneckTelemetry
import com.example.model.CleanerDecision
import com.example.model.ExclusionAuditRecord
import com.example.model.ExtractionStatus
import com.example.model.FileCategory
import com.example.model.InAppNotification
import com.example.model.MediaChunkCheckpoint
import com.example.model.ProjectFileRecord
import com.example.model.ProjectStatus
import com.example.model.SceneIndexItem
import com.example.model.SelectedZipItem
import com.example.model.TranscriptSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.random.Random

private const val TAG = "ProcessingCoordinator"
private const val CHANNEL_ID = "ai_super_learning_jobs"

data class LiveJobProgress(
    val activeProjectId: String? = null,
    val stage: ProjectStatus = ProjectStatus.CREATED,
    val stageMessage: String = "",
    val filesProcessed: Int = 0,
    val totalSupportedFiles: Int = 0,
    val videoDurationProcessedMs: Long = 0L,
    val totalVideoDurationMs: Long = 0L,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false
)

class ProjectProcessingCoordinator(
    private val context: Context,
    private val repository: LocalProjectRepository,
    private val aiEngine: GeminiLearningEngine = GeminiLearningEngine()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val zipEngine = ZipExtractionEngine(context)
    private val mediaEngine = MediaSegmentationEngine(context)

    private val _liveProgress = MutableStateFlow(LiveJobProgress())
    val liveProgress: StateFlow<LiveJobProgress> = _liveProgress.asStateFlow()

    private val _notifications = MutableStateFlow<List<InAppNotification>>(emptyList())
    val notifications: StateFlow<List<InAppNotification>> = _notifications.asStateFlow()

    private val _bottleneck = MutableStateFlow(BottleneckTelemetry())
    val bottleneck: StateFlow<BottleneckTelemetry> = _bottleneck.asStateFlow()

    private val activeJobs = mutableMapOf<String, Job>()
    private val telemetryMutex = Mutex()
    private val corpusMutex = Mutex()

    @Volatile
    private var pausedProjectIds = mutableSetOf<String>()

    init {
        ensureNotificationChannel()
    }

    fun startNewProject(
        userId: String = "local_user",
        projectName: String,
        zips: List<SelectedZipItem>,
        settings: LocalAppSettings,
        onCreated: (String) -> Unit
    ) {
        val projectId = "proj_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val totalBytes = zips.sumOf { it.sizeBytes }
        val job = scope.launch {
            val createRes = repository.createProject(
                userId = userId,
                projectId = projectId,
                name = projectName,
                zipNames = zips.map { it.displayName },
                totalBytes = totalBytes,
                originalZipUris = zips.map { it.uriString }
            )
            if (createRes.isFailure) {
                emitNotification(
                    "Project creation failed",
                    createRes.exceptionOrNull()?.localizedMessage ?: "Local storage error",
                    isError = true
                )
                return@launch
            }
            onCreated(projectId)

            try {
                emitNotification("Auto-Analysis Started", "${zips.size} ZIP archive(s) extracting...")
                updateStage(userId, projectId, ProjectStatus.EXTRACTING, "Extracting ZIP archives...")

                val extraction = zipEngine.extractAll(
                    projectId = projectId,
                    userId = userId,
                    zips = zips,
                    config = ZipExtractionConfig(maxNestedDepth = settings.maxNestedZipDepth)
                ) { idx, total, name ->
                    updateStage(
                        userId,
                        projectId,
                        ProjectStatus.EXTRACTING,
                        "Extracting ($idx/$total): $name"
                    )
                }

                updateStage(userId, projectId, ProjectStatus.SCANNING, "Running Smart ZIP Cleaner & Course Detector...")
                val scanResult = FileIntelligenceEngine.scanAndEnrich(
                    projectName = projectName,
                    files = extraction.discoveredFiles,
                    mediaEngine = mediaEngine
                )

                for (rec in scanResult.enrichedFiles) {
                    repository.upsertFileRecord(userId, projectId, rec)
                }

                val supportedCount = scanResult.enrichedFiles.count {
                    it.extractionStatus == ExtractionStatus.EXTRACTED.name &&
                        it.fileCategory != FileCategory.UNSUPPORTED.name &&
                        it.fileCategory != FileCategory.ARCHIVE.name
                }
                val unsupportedCount = scanResult.enrichedFiles.count {
                    it.fileCategory == FileCategory.UNSUPPORTED.name
                }
                val duplicateCount = scanResult.enrichedFiles.count { it.isDuplicate }
                val extractionFailedCount = scanResult.enrichedFiles.count {
                    it.extractionStatus in listOf(
                        ExtractionStatus.CORRUPTED.name,
                        ExtractionStatus.ENCRYPTED.name,
                        ExtractionStatus.UNSAFE_PATH.name,
                        ExtractionStatus.SKIPPED_LIMIT.name,
                        ExtractionStatus.FAILED.name
                    )
                }

                repository.updateProjectFields(
                    userId, projectId, mapOf(
                        "extractedZips" to extraction.extractedZips.toLong(),
                        "totalFiles" to scanResult.enrichedFiles.size.toLong(),
                        "supportedFiles" to supportedCount.toLong(),
                        "duplicateFiles" to duplicateCount.toLong(),
                        "unsupportedFiles" to unsupportedCount.toLong(),
                        "failedFiles" to extractionFailedCount.toLong(),
                        "detectedCourseTitle" to scanResult.courseReport.detectedCourseTitle
                    )
                )

                // Pause for mandatory user approval whenever Smart ZIP Cleaner flags duplicates or junk files
                if (scanResult.pendingReviewCount > 0) {
                    repository.updateProjectFields(
                        userId, projectId, mapOf(
                            "status" to ProjectStatus.AWAITING_CLEANER_APPROVAL.name,
                            "stageMessage" to "Smart ZIP Cleaner found ${scanResult.pendingReviewCount} item(s) to review"
                        )
                    )
                    _liveProgress.value = LiveJobProgress(
                        activeProjectId = projectId,
                        stage = ProjectStatus.AWAITING_CLEANER_APPROVAL,
                        stageMessage = "${scanResult.pendingReviewCount} ফাইল ক্লিনার অনুমোদনের অপেক্ষায়",
                        isRunning = false,
                        isPaused = false
                    )
                    emitNotification(
                        "Smart Cleaner Review Ready",
                        "${scanResult.pendingReviewCount} duplicate/junk file(s) need your Keep or Exclude approval."
                    )
                    return@launch
                }

                emitNotification(
                    "Extraction Finished",
                    "${extraction.extractedZips}/${extraction.totalZips} ZIPs extracted, $supportedCount supported files ready.",
                    isError = extraction.failedZips > 0
                )

                processDiscoveredFiles(
                    userId = userId,
                    projectId = projectId,
                    projectName = scanResult.courseReport.detectedCourseTitle.ifBlank { projectName },
                    allFiles = scanResult.enrichedFiles,
                    settings = settings
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Project pipeline error", e)
                repository.updateProjectFields(
                    userId, projectId, mapOf(
                        "status" to ProjectStatus.FAILED.name,
                        "stageMessage" to (e.localizedMessage ?: "Pipeline failed").take(480)
                    )
                )
                _liveProgress.value = _liveProgress.value.copy(isRunning = false, stage = ProjectStatus.FAILED)
                emitNotification("Processing Failed", e.localizedMessage ?: "Error", isError = true)
            }
        }
        activeJobs[projectId] = job
    }

    /**
     * Records user's explicit Smart ZIP Cleaner Keep/Exclude decisions into the ExclusionAudit table,
     * never deletes original ZIPs, optionally frees scratch copies of excluded files, and starts AI analysis.
     */
    fun submitCleanerDecisions(
        userId: String = "local_user",
        projectId: String,
        decisions: Map<String, CleanerDecision>,
        settings: LocalAppSettings
    ) {
        activeJobs[projectId]?.cancel()
        val job = scope.launch {
            val files = repository.getFilesOnce(projectId)
            val project = repository.getProjectOnce(projectId)
            var savedBytes = 0L
            var excludedCount = 0L
            val now = System.currentTimeMillis()

            for (f in files) {
                val chosen = decisions[f.id] ?: run {
                    if (f.cleanerDecision == CleanerDecision.PENDING_REVIEW.name) {
                        CleanerDecision.EXCLUDE_FROM_ANALYSIS
                    } else {
                        CleanerDecision.entries.firstOrNull { it.name == f.cleanerDecision } ?: CleanerDecision.KEEP
                    }
                }
                if (chosen == CleanerDecision.EXCLUDE_FROM_ANALYSIS) {
                    excludedCount++
                    savedBytes += f.sizeBytes
                    // Clean extracted scratch file copy if user approved exclusion (original ZIP is NEVER touched)
                    if (f.localPath.isNotBlank()) {
                        runCatching {
                            val scratch = File(f.localPath)
                            if (scratch.exists() && scratch.absolutePath.contains("projects/$projectId/extracted")) {
                                scratch.delete()
                            }
                        }
                    }
                    repository.updateFileStatus(
                        userId, projectId, f.id, mapOf(
                            "cleanerDecision" to CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                            "analysisStatus" to AnalysisStatus.EXCLUDED_BY_USER.name
                        )
                    )
                    repository.addExclusionAudit(
                        ExclusionAuditRecord(
                            projectId = projectId,
                            fileId = f.id,
                            fileName = f.fileName,
                            fileCategory = f.fileCategory,
                            sizeBytes = f.sizeBytes,
                            decision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                            reason = f.cleanerReason.ifBlank { "Excluded by user review" },
                            duplicateOf = f.duplicateOfPath,
                            approvedAtMs = now
                        )
                    )
                } else {
                    val newStatus = if (f.extractionStatus == ExtractionStatus.DUPLICATE.name ||
                        f.extractionStatus == ExtractionStatus.EXTRACTED.name
                    ) {
                        if (f.analysisStatus == AnalysisStatus.EXCLUDED_BY_USER.name) AnalysisStatus.PENDING.name else f.analysisStatus
                    } else f.analysisStatus
                    repository.updateFileStatus(
                        userId, projectId, f.id, mapOf(
                            "cleanerDecision" to CleanerDecision.KEEP.name,
                            "analysisStatus" to newStatus
                        )
                    )
                }
            }

            repository.updateProjectFields(
                userId, projectId, mapOf(
                    "excludedFiles" to excludedCount,
                    "savedBytesByCleaner" to savedBytes
                )
            )
            emitNotification("Cleaner Approved", "$excludedCount file(s) audited & excluded from analysis.")

            val updatedFiles = repository.getFilesOnce(projectId)
            processDiscoveredFiles(
                userId = userId,
                projectId = projectId,
                projectName = project?.detectedCourseTitle?.ifBlank { project.name } ?: "Course",
                allFiles = updatedFiles,
                settings = settings
            )
        }
        activeJobs[projectId] = job
    }

    suspend fun autoResumeInterruptedProjects(
        userId: String = "local_user",
        settings: LocalAppSettings
    ): String? {
        val interrupted = runCatching { repository.getInterruptedProjects() }.getOrDefault(emptyList())
        val latest = interrupted.firstOrNull { activeJobs[it.id]?.isActive != true } ?: return null
        val files = runCatching { repository.getFilesOnce(latest.id) }.getOrDefault(emptyList())
        if (files.isEmpty()) {
            repository.updateProjectFields(
                userId, latest.id, mapOf(
                    "status" to ProjectStatus.FAILED.name,
                    "stageMessage" to "Interrupted during ZIP extraction"
                )
            )
            return null
        }
        retryFailedOrResume(
            userId = userId,
            projectId = latest.id,
            projectName = latest.name,
            files = files,
            settings = settings,
            isAutoResume = true
        )
        return latest.id
    }

    fun retryFailedOrResume(
        userId: String = "local_user",
        projectId: String,
        projectName: String = "Project",
        files: List<ProjectFileRecord>,
        settings: LocalAppSettings,
        isAutoResume: Boolean = false
    ) {
        pausedProjectIds.remove(projectId)
        activeJobs[projectId]?.cancel()
        val job = scope.launch {
            try {
                emitNotification(
                    if (isAutoResume) "Auto-Resumed Project" else "Resuming Project",
                    if (isAutoResume) "Continuing \"$projectName\" automatically..." else "Retrying pending or failed files..."
                )
                processDiscoveredFiles(
                    userId = userId,
                    projectId = projectId,
                    projectName = projectName,
                    allFiles = files,
                    settings = settings
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Resume failed", e)
                repository.updateProjectFields(
                    userId, projectId, mapOf(
                        "status" to ProjectStatus.FAILED.name,
                        "stageMessage" to (e.localizedMessage ?: "Resume failed").take(480)
                    )
                )
                _liveProgress.value = _liveProgress.value.copy(isRunning = false, stage = ProjectStatus.FAILED)
            }
        }
        activeJobs[projectId] = job
    }

    fun pauseProject(userId: String = "local_user", projectId: String) {
        pausedProjectIds.add(projectId)
        activeJobs[projectId]?.cancel()
        scope.launch {
            repository.updateProjectFields(
                userId, projectId, mapOf(
                    "status" to ProjectStatus.PAUSED.name,
                    "stageMessage" to "Paused by user"
                )
            )
        }
        _liveProgress.value = _liveProgress.value.copy(isRunning = false, isPaused = true, stage = ProjectStatus.PAUSED)
    }

    fun cancelProject(userId: String = "local_user", projectId: String) {
        pausedProjectIds.remove(projectId)
        activeJobs[projectId]?.cancel()
        scope.launch {
            repository.updateProjectFields(
                userId, projectId, mapOf(
                    "status" to ProjectStatus.PARTIAL_ANALYSIS.name,
                    "stageMessage" to "Cancelled by user"
                )
            )
        }
        _liveProgress.value = _liveProgress.value.copy(isRunning = false, isPaused = false)
    }

    fun dismissNotification(id: String) {
        _notifications.value = _notifications.value.filterNot { it.id == id }
    }

    private suspend fun computeAdaptiveConcurrency(settings: LocalAppSettings): Int {
        val powerSave = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        }.getOrDefault(false)
        val lowBattery = runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
            pct in 1..15
        }.getOrDefault(false)

        val current = _bottleneck.value
        val throttled = settings.batteryAwareThrottling && (powerSave || lowBattery)
        val limit = when {
            throttled -> 1
            current.recentTransientErrors >= 2 || current.avgAiLatencyMs > 18_000L -> 1
            current.avgAiLatencyMs in 1..8_000L && current.recentTransientErrors == 0 -> 3
            else -> 2
        }
        val reason = when {
            throttled -> "ব্যাটারি সেভার সক্রিয় — স্থিতিশীল ১টি থ্রেড"
            current.recentTransientErrors >= 2 -> "সার্ভার রেট লিমিট বটলনেক — থ্রটল করা হয়েছে"
            current.avgAiLatencyMs > 18_000L -> "উচ্চ ল্যাটেন্সি (${current.avgAiLatencyMs}ms) — সমান্তরালতা কমানো হয়েছে"
            else -> "সর্বোচ্চ গতি ($limit সমান্তরাল ওয়ার্কার)"
        }
        telemetryMutex.withLock {
            _bottleneck.value = current.copy(
                concurrencyLimit = limit,
                batteryThrottled = throttled,
                reason = reason
            )
        }
        return limit
    }

    private suspend fun <T> retryTransientAi(
        enabled: Boolean,
        maxRetries: Int = 3,
        block: suspend () -> T
    ): T {
        val attempts = if (enabled) (maxRetries + 1) else 1
        var lastError: Throwable? = null
        for (attempt in 0 until attempts) {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val res = block()
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                telemetryMutex.withLock {
                    val prev = _bottleneck.value
                    val smoothed = if (prev.avgAiLatencyMs == 0L) elapsed else (prev.avgAiLatencyMs * 2 + elapsed) / 3
                    _bottleneck.value = prev.copy(
                        avgAiLatencyMs = smoothed,
                        recentTransientErrors = (prev.recentTransientErrors - 1).coerceAtLeast(0)
                    )
                }
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
                telemetryMutex.withLock {
                    val prev = _bottleneck.value
                    _bottleneck.value = prev.copy(recentTransientErrors = prev.recentTransientErrors + 1)
                }
                if (attempt < attempts - 1) {
                    val jitter = Random.nextLong(200L, 700L)
                    val backoffMs = (1000L * (1 shl attempt)) + jitter
                    Log.w(TAG, "Transient AI error on attempt ${attempt + 1}, exponential backoff ${backoffMs}ms", t)
                    delay(backoffMs)
                }
            }
        }
        throw lastError ?: IllegalStateException("Unknown AI failure")
    }

    private suspend fun processDiscoveredFiles(
        userId: String,
        projectId: String,
        projectName: String,
        allFiles: List<ProjectFileRecord>,
        settings: LocalAppSettings
    ) {
        // Respect Cleaner exclusions & unsupported/corrupted records strictly
        val keptAll = allFiles.filter {
            it.extractionStatus == ExtractionStatus.EXTRACTED.name &&
                it.fileCategory != FileCategory.UNSUPPORTED.name &&
                it.fileCategory != FileCategory.ARCHIVE.name &&
                it.cleanerDecision != CleanerDecision.EXCLUDE_FROM_ANALYSIS.name &&
                it.analysisStatus != AnalysisStatus.EXCLUDED_BY_USER.name
        }
        val actionable = keptAll.filter {
            it.analysisStatus != AnalysisStatus.COMPLETED.name &&
                it.analysisStatus != AnalysisStatus.CACHED.name
        }
        val alreadyDoneCount = keptAll.count {
            it.analysisStatus == AnalysisStatus.COMPLETED.name ||
                it.analysisStatus == AnalysisStatus.CACHED.name
        }

        val corpusBuilder = StringBuilder()
        var analyzedCount = alreadyDoneCount
        var cachedHits = allFiles.count { it.fromFingerprintCache }.toLong()
        var failedCount = allFiles.count {
            it.extractionStatus in listOf("CORRUPTED", "ENCRYPTED", "UNSAFE_PATH", "SKIPPED_LIMIT", "FAILED")
        }
        var totalVideoDurationMs = 0L
        var totalAnalyzedAudioMs = 0L
        var totalVisualCoveredMs = 0L
        var totalSampledFrames = 0L
        val missingRangesAll = mutableListOf<String>()

        keptAll.filter {
            (it.analysisStatus == AnalysisStatus.COMPLETED.name || it.analysisStatus == AnalysisStatus.CACHED.name) &&
                it.extractedPreview.isNotBlank()
        }.forEach { f ->
            corpusBuilder.appendLine("=== Source: ${f.relativePath} ===")
            corpusBuilder.appendLine(f.extractedPreview.take(4000))
        }

        val totalSupported = keptAll.size
        _liveProgress.value = LiveJobProgress(
            activeProjectId = projectId,
            stage = ProjectStatus.READING_DOCS,
            stageMessage = "Starting prioritized analysis...",
            filesProcessed = analyzedCount,
            totalSupportedFiles = totalSupported,
            isRunning = true,
            isPaused = false
        )

        // Priority Processing: Lightweight subtitles, documents & images first so early 5-Min Overview renders fast!
        val fastFiles = actionable.filter {
            it.fileCategory in listOf(FileCategory.SUBTITLE.name, FileCategory.DOCUMENT.name, FileCategory.IMAGE.name)
        }
        val mediaFiles = actionable.filter {
            it.fileCategory == FileCategory.AUDIO.name || it.fileCategory == FileCategory.VIDEO.name
        }

        val initialParallelism = computeAdaptiveConcurrency(settings)
        val fastSemaphore = Semaphore(initialParallelism)

        coroutineScope {
            val fastJobs = fastFiles.map { fileRec ->
                async(Dispatchers.IO) {
                    fastSemaphore.withPermit {
                        if (pausedProjectIds.contains(projectId)) return@withPermit
                        processFastFile(
                            userId = userId,
                            projectId = projectId,
                            fileRec = fileRec,
                            settings = settings,
                            corpusBuilder = corpusBuilder,
                            onDone = { hitCache ->
                                analyzedCount++
                                if (hitCache) cachedHits++
                            },
                            onFail = { failedCount++ },
                            totalSupported = totalSupported,
                            currentAnalyzed = { analyzedCount }
                        )
                    }
                }
            }
            fastJobs.awaitAll()
        }

        // Priority 5-Minute Course Overview generated immediately before long video chunks finish!
        val earlyCorpus = corpusMutex.withLock { corpusBuilder.toString().trim() }
        if (earlyCorpus.isNotBlank()) {
            runCatching {
                val quickOverview = retryTransientAi(settings.autoRetryTransient, maxRetries = 1) {
                    aiEngine.generate5MinOverview(projectName, earlyCorpus)
                }
                repository.updateProjectFields(
                    userId, projectId, mapOf(
                        "overview5MinBn" to quickOverview.take(12000),
                        "isPreliminaryReady" to true
                    )
                )
                emitNotification("5-Min Preview Ready", "প্রাথমিক কোর্স সংক্ষিপ্তসার প্রস্তুত — মিডিয়া বিশ্লেষণ চলছে।")
            }
        }

        // Heavy Media Processing with Persistent Checkpoints + Adaptive Concurrency + Battery Throttling
        for (fileRec in mediaFiles) {
            if (pausedProjectIds.contains(projectId)) return
            val localFile = File(fileRec.localPath)
            if (!localFile.exists()) {
                failedCount++
                repository.updateFileStatus(
                    userId, projectId, fileRec.id, mapOf(
                        "analysisStatus" to AnalysisStatus.FAILED.name,
                        "errorReason" to "Extracted local file missing on device storage."
                    )
                )
                continue
            }

            val isVideo = fileRec.fileCategory == FileCategory.VIDEO.name
            val stage = if (isVideo) ProjectStatus.ANALYZING_VIDEO else ProjectStatus.PROCESSING_AUDIO
            updateStage(userId, projectId, stage, "Inspecting ${fileRec.fileName}...", analyzedCount, totalSupported)

            // Check Fingerprint Cache first for incremental analysis
            val cached = repository.getFingerprintCache(fileRec.sha256, FileIntelligenceEngine.PROCESSING_VERSION)
            if (cached != null && cached.extractedPreview.isNotBlank()) {
                cachedHits++
                analyzedCount++
                val restoredDur = cached.durationMs
                totalVideoDurationMs += if (isVideo) restoredDur else 0L
                totalAnalyzedAudioMs += restoredDur
                totalVisualCoveredMs += if (isVideo) restoredDur else 0L
                restoreCachedMediaToProject(userId, projectId, fileRec, cached, corpusBuilder)
                repository.updateFileStatus(
                    userId, projectId, fileRec.id, mapOf(
                        "analysisStatus" to AnalysisStatus.CACHED.name,
                        "fromFingerprintCache" to true,
                        "durationMs" to restoredDur,
                        "audioProcessedMs" to restoredDur,
                        "visualCoveredMs" to (if (isVideo) restoredDur else 0L),
                        "extractedPreview" to cached.extractedPreview,
                        "errorReason" to ""
                    )
                )
                continue
            }

            repository.updateFileStatus(
                userId, projectId, fileRec.id, mapOf("analysisStatus" to AnalysisStatus.PROCESSING.name)
            )

            val meta = mediaEngine.inspectMedia(localFile)
            val durationMs = meta.durationMs
            totalVideoDurationMs += if (isVideo) durationMs else 0L
            val segments = mediaEngine.buildSegments(durationMs, settings.chunkDurationSec, overlapSec = 5)
            val existingCheckpoints = repository.getChunkCheckpointsOnce(projectId, fileRec.id)
                .associateBy { it.segmentIndex }

            var completedSegs = 0L
            var failedSegs = 0L
            var audioCoveredMs = 0L
            var visualCoveredMs = 0L
            var fileSampledFrames = 0L
            val missingRanges = mutableListOf<String>()
            val fileNotes = StringBuilder()
            val fileTranscriptsForCache = mutableListOf<TranscriptSegment>()
            val fileScenesForCache = mutableListOf<SceneIndexItem>()

            val mediaConcurrency = computeAdaptiveConcurrency(settings)
            val mediaSemaphore = Semaphore(mediaConcurrency)

            coroutineScope {
                val chunkJobs = segments.map { seg ->
                    async(Dispatchers.IO) {
                        mediaSemaphore.withPermit {
                            if (pausedProjectIds.contains(projectId)) return@withPermit
                            val windowLabel = "${formatTimeMs(seg.startMs)}-${formatTimeMs(seg.endMs)}"
                            val cp = existingCheckpoints[seg.index]
                            if (cp != null && cp.status == AnalysisStatus.COMPLETED.name) {
                                corpusMutex.withLock {
                                    completedSegs++
                                    val segDur = (seg.endMs - seg.startMs).coerceAtLeast(0L)
                                    if (cp.audioDone) audioCoveredMs += segDur
                                    if (cp.visualFramesSampled > 0) {
                                        visualCoveredMs += segDur
                                        fileSampledFrames += cp.visualFramesSampled
                                    }
                                    if (cp.summaryNote.isNotBlank()) fileNotes.appendLine("[$windowLabel] ${cp.summaryNote}")
                                }
                                return@withPermit
                            }

                            updateStage(
                                userId, projectId, stage,
                                "${fileRec.fileName} ($windowLabel)",
                                analyzedCount, totalSupported,
                                totalAnalyzedAudioMs + audioCoveredMs,
                                totalVideoDurationMs
                            )

                            var tempAudioSlice: File? = null
                            var frames: List<TimestampedFrame> = emptyList()
                            try {
                                val audioMime: String
                                if (meta.hasAudio) {
                                    val directOk = !isVideo && localFile.length() <= 18L * 1024L * 1024L && segments.size == 1
                                    if (directOk) {
                                        tempAudioSlice = localFile
                                        audioMime = audioMimeForExtension(fileRec.extension)
                                    } else {
                                        tempAudioSlice = mediaEngine.extractAudioSliceToM4a(
                                            localFile, seg.startMs, seg.endMs, "${fileRec.id.take(8)}_${seg.index}"
                                        )
                                        audioMime = "audio/mp4"
                                    }
                                } else {
                                    audioMime = "audio/mp4"
                                }

                                if (isVideo) {
                                    frames = mediaEngine.sampleDistinctFrames(
                                        videoFile = localFile,
                                        startMs = seg.startMs,
                                        endMs = seg.endMs,
                                        intervalSec = settings.frameIntervalSec
                                    )
                                }

                                val segRes = retryTransientAi(settings.autoRetryTransient) {
                                    aiEngine.analyzeMediaSegment(
                                        userId = userId,
                                        fileId = fileRec.id,
                                        fileName = fileRec.fileName,
                                        segmentStartMs = seg.startMs,
                                        segmentEndMs = seg.endMs,
                                        audioFile = tempAudioSlice,
                                        audioMimeType = audioMime,
                                        frames = frames
                                    )
                                }

                                for (t in segRes.transcripts) {
                                    repository.addTranscriptSegment(userId, projectId, t)
                                    corpusMutex.withLock {
                                        fileTranscriptsForCache.add(t)
                                        corpusBuilder.appendLine("[${fileRec.fileName} ${formatTimeMs(t.startMs)}] ${t.textOriginal} | বাংলা: ${t.textBengali}")
                                    }
                                }
                                for (s in segRes.scenes) {
                                    repository.addSceneItem(userId, projectId, s)
                                    corpusMutex.withLock {
                                        fileScenesForCache.add(s)
                                        corpusBuilder.appendLine("[Scene ${fileRec.fileName} ${formatTimeMs(s.startMs)}] ${s.title}: ${s.visualDescription}")
                                    }
                                }

                                val segDur = (seg.endMs - seg.startMs).coerceAtLeast(0L)
                                val hasAudioDone = tempAudioSlice != null
                                val sampledCount = frames.size
                                corpusMutex.withLock {
                                    completedSegs++
                                    if (hasAudioDone) audioCoveredMs += segDur
                                    if (isVideo && sampledCount > 0) {
                                        visualCoveredMs += segDur
                                        fileSampledFrames += sampledCount
                                    }
                                    if (segRes.summaryNote.isNotBlank()) fileNotes.appendLine("[$windowLabel] ${segRes.summaryNote}")
                                }

                                repository.upsertChunkCheckpoint(
                                    MediaChunkCheckpoint(
                                        id = "${fileRec.id}_seg_${seg.index}",
                                        projectId = projectId,
                                        fileId = fileRec.id,
                                        segmentIndex = seg.index,
                                        startMs = seg.startMs,
                                        endMs = seg.endMs,
                                        status = AnalysisStatus.COMPLETED.name,
                                        audioDone = hasAudioDone,
                                        visualFramesSampled = sampledCount,
                                        summaryNote = segRes.summaryNote
                                    )
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                corpusMutex.withLock {
                                    failedSegs++
                                    missingRanges.add(windowLabel)
                                }
                                Log.e(TAG, "Segment $windowLabel failed for ${fileRec.fileName}", e)
                                repository.upsertChunkCheckpoint(
                                    MediaChunkCheckpoint(
                                        id = "${fileRec.id}_seg_${seg.index}",
                                        projectId = projectId,
                                        fileId = fileRec.id,
                                        segmentIndex = seg.index,
                                        startMs = seg.startMs,
                                        endMs = seg.endMs,
                                        status = AnalysisStatus.FAILED.name,
                                        errorReason = e.localizedMessage ?: "Retry required"
                                    )
                                )
                                repository.addTranscriptSegment(
                                    userId, projectId,
                                    TranscriptSegment(
                                        userId = userId,
                                        fileId = fileRec.id,
                                        fileName = fileRec.fileName,
                                        startMs = seg.startMs,
                                        endMs = seg.endMs,
                                        textOriginal = "Segment failed: ${e.localizedMessage ?: "Retry required"}",
                                        available = false
                                    )
                                )
                            } finally {
                                frames.forEach { it.bitmap.recycle() }
                                if (tempAudioSlice != null && tempAudioSlice != localFile) {
                                    tempAudioSlice.delete()
                                }
                            }
                        }
                    }
                }
                chunkJobs.awaitAll()
            }

            if (pausedProjectIds.contains(projectId)) return

            totalAnalyzedAudioMs += audioCoveredMs.coerceAtMost(durationMs.takeIf { it > 0L } ?: audioCoveredMs)
            totalVisualCoveredMs += visualCoveredMs.coerceAtMost(durationMs.takeIf { it > 0L } ?: visualCoveredMs)
            totalSampledFrames += fileSampledFrames
            missingRanges.forEach { missingRangesAll.add("${fileRec.fileName} ($it)") }

            val finalFileStatus = when {
                failedSegs == 0L && completedSegs > 0L -> {
                    analyzedCount++
                    AnalysisStatus.COMPLETED
                }
                completedSegs > 0L -> {
                    failedCount++
                    AnalysisStatus.PARTIAL
                }
                else -> {
                    failedCount++
                    AnalysisStatus.FAILED
                }
            }

            val preview = fileNotes.toString().take(10000)
            repository.updateFileStatus(
                userId, projectId, fileRec.id, mapOf(
                    "analysisStatus" to finalFileStatus.name,
                    "durationMs" to durationMs,
                    "audioProcessedMs" to audioCoveredMs.coerceAtMost(durationMs.takeIf { it > 0L } ?: audioCoveredMs),
                    "visualCoveredMs" to visualCoveredMs.coerceAtMost(durationMs.takeIf { it > 0L } ?: visualCoveredMs),
                    "sampledFramesCount" to fileSampledFrames,
                    "completedSegments" to completedSegs,
                    "failedSegments" to failedSegs,
                    "missingRangesText" to missingRanges.joinToString(", ").take(950),
                    "extractedPreview" to preview,
                    "errorReason" to if (missingRanges.isNotEmpty()) {
                        "Unprocessed segments: ${missingRanges.joinToString(", ")}".take(950)
                    } else ""
                )
            )

            if (finalFileStatus == AnalysisStatus.COMPLETED && fileRec.sha256.isNotBlank() && preview.isNotBlank()) {
                repository.saveFingerprintCache(
                    FileFingerprintCacheEntity(
                        cacheKey = "${fileRec.sha256}:${FileIntelligenceEngine.PROCESSING_VERSION}",
                        sha256 = fileRec.sha256,
                        processingVersion = FileIntelligenceEngine.PROCESSING_VERSION,
                        fileCategory = fileRec.fileCategory,
                        extractedPreview = preview,
                        durationMs = durationMs,
                        transcriptJson = serializeTranscripts(fileTranscriptsForCache),
                        sceneJson = serializeScenes(fileScenesForCache),
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }

        // Clean temporary audio scratch slices automatically after media chunking
        zipEngine.cleanupScratchFiles()

        val corpusText = corpusBuilder.toString().trim()
        if (corpusText.isNotBlank()) {
            updateStage(userId, projectId, ProjectStatus.INDEXING, "Indexing knowledge corpus...", analyzedCount, totalSupported)

            updateStage(userId, projectId, ProjectStatus.BUILDING_KNOWLEDGE_BOOK, "Building Bengali Knowledge Book...", analyzedCount, totalSupported)
            runCatching {
                val book = retryTransientAi(settings.autoRetryTransient) {
                    aiEngine.generateKnowledgeBook(userId, projectName, corpusText)
                }
                repository.updateProjectFields(
                    userId, projectId, mapOf(
                        "knowledgeOverviewBn" to book.overviewBn.take(14500),
                        "finalSummaryBn" to book.finalSummaryBn.take(14500),
                        "isPreliminaryReady" to true
                    )
                )
                book.chapters.forEach { repository.addChapter(userId, projectId, it) }
            }.onFailure { Log.e(TAG, "Knowledge book failed", it) }

            updateStage(userId, projectId, ProjectStatus.PREPARING_LESSONS, "Preparing Teach Me Fast, Flashcards & Quiz...", analyzedCount, totalSupported)
            runCatching {
                val bundle = retryTransientAi(settings.autoRetryTransient) {
                    aiEngine.generateLessonsAndFlashcards(userId, projectName, corpusText)
                }
                bundle.lessons.forEach { repository.addLesson(userId, projectId, it) }
                bundle.flashcards.forEach { repository.addFlashcard(userId, projectId, it) }
            }.onFailure { Log.e(TAG, "Lessons generation failed", it) }

            runCatching {
                val quizzes = retryTransientAi(settings.autoRetryTransient) {
                    aiEngine.generateQuizzes(userId, projectName, corpusText)
                }
                quizzes.forEach { repository.addQuizQuestion(userId, projectId, it) }
            }.onFailure { Log.e(TAG, "Quiz generation failed", it) }
        }

        val finalStatus = if (failedCount == 0 && missingRangesAll.isEmpty() && analyzedCount >= totalSupported && totalSupported > 0) {
            ProjectStatus.FULL_ANALYSIS_COMPLETE
        } else if (analyzedCount > 0) {
            ProjectStatus.PARTIAL_ANALYSIS
        } else {
            ProjectStatus.FAILED
        }

        val transcriptCoveragePct = if (totalVideoDurationMs > 0L) {
            ((totalAnalyzedAudioMs * 100L) / totalVideoDurationMs).toInt().coerceIn(0, 100)
        } else if (totalSupported > 0) {
            ((analyzedCount * 100) / totalSupported).coerceIn(0, 100)
        } else 0

        val remainingWorkText = buildString {
            if (failedCount > 0) append("$failedCount file(s) failed or incomplete. ")
            if (missingRangesAll.isNotEmpty()) append("Missing video/audio ranges: ${missingRangesAll.take(5).joinToString("; ")}")
            if (isEmpty() && totalSupported == 0) append("No supported active files after exclusions.")
        }

        repository.updateProjectFields(
            userId, projectId, mapOf(
                "status" to finalStatus.name,
                "stageMessage" to if (finalStatus == ProjectStatus.FULL_ANALYSIS_COMPLETE) {
                    "Full analysis complete"
                } else {
                    "Partial analysis — retry available for failed items"
                },
                "isPreliminaryReady" to (analyzedCount > 0),
                "analyzedFiles" to analyzedCount.toLong(),
                "cachedHits" to cachedHits,
                "failedFiles" to failedCount.toLong(),
                "totalVideoDurationMs" to totalVideoDurationMs,
                "analyzedAudioMs" to totalAnalyzedAudioMs,
                "visualCoverageMs" to totalVisualCoveredMs,
                "visualSampledFramesCount" to totalSampledFrames,
                "transcriptCoveragePct" to transcriptCoveragePct,
                "missingVideoRanges" to missingRangesAll.joinToString("; ").take(1900),
                "remainingWork" to remainingWorkText.take(950)
            )
        )

        _liveProgress.value = LiveJobProgress(
            activeProjectId = projectId,
            stage = finalStatus,
            stageMessage = if (finalStatus == ProjectStatus.FULL_ANALYSIS_COMPLETE) "Complete" else "Partial",
            filesProcessed = analyzedCount,
            totalSupportedFiles = totalSupported,
            videoDurationProcessedMs = totalAnalyzedAudioMs,
            totalVideoDurationMs = totalVideoDurationMs,
            isRunning = false,
            isPaused = false
        )

        val doneTitle = if (finalStatus == ProjectStatus.FULL_ANALYSIS_COMPLETE) {
            "Analysis Complete"
        } else {
            "Partial Analysis Finished"
        }
        val doneMsg = "$analyzedCount/$totalSupported files analyzed ($cachedHits cached)."
        emitNotification(doneTitle, doneMsg, isError = finalStatus == ProjectStatus.FAILED)
        if (settings.notificationsEnabled) {
            postSystemNotification(doneTitle, doneMsg)
        }
    }

    private suspend fun processFastFile(
        userId: String,
        projectId: String,
        fileRec: ProjectFileRecord,
        settings: LocalAppSettings,
        corpusBuilder: StringBuilder,
        onDone: (hitCache: Boolean) -> Unit,
        onFail: () -> Unit,
        totalSupported: Int,
        currentAnalyzed: () -> Int
    ) {
        val localFile = File(fileRec.localPath)
        if (!localFile.exists()) {
            onFail()
            repository.updateFileStatus(
                userId, projectId, fileRec.id, mapOf(
                    "analysisStatus" to AnalysisStatus.FAILED.name,
                    "errorReason" to "Extracted local file missing on device storage."
                )
            )
            return
        }

        // Check Fingerprint Cache first
        val cached = repository.getFingerprintCache(fileRec.sha256, FileIntelligenceEngine.PROCESSING_VERSION)
        if (cached != null && cached.extractedPreview.isNotBlank()) {
            corpusMutex.withLock {
                onDone(true)
                corpusBuilder.appendLine("=== Cached (${fileRec.fileCategory}): ${fileRec.relativePath} ===")
                corpusBuilder.appendLine(cached.extractedPreview.take(5000))
            }
            if (fileRec.fileCategory == FileCategory.SUBTITLE.name) {
                restoreCachedMediaToProject(userId, projectId, fileRec, cached, corpusBuilder)
            }
            repository.updateFileStatus(
                userId, projectId, fileRec.id, mapOf(
                    "analysisStatus" to AnalysisStatus.CACHED.name,
                    "fromFingerprintCache" to true,
                    "extractedPreview" to cached.extractedPreview,
                    "errorReason" to ""
                )
            )
            return
        }

        repository.updateFileStatus(
            userId, projectId, fileRec.id, mapOf("analysisStatus" to AnalysisStatus.PROCESSING.name)
        )

        when (FileCategory.entries.firstOrNull { it.name == fileRec.fileCategory }) {
            FileCategory.DOCUMENT -> {
                updateStage(userId, projectId, ProjectStatus.READING_DOCS, "Reading ${fileRec.fileName}...", currentAnalyzed(), totalSupported)
                val parsed = DocumentAndSubtitleParser.parseDocument(localFile, fileRec.extension)
                if (parsed.error != null && parsed.extractedText.isBlank() && parsed.pageBitmaps.isEmpty()) {
                    corpusMutex.withLock { onFail() }
                    repository.updateFileStatus(
                        userId, projectId, fileRec.id, mapOf(
                            "analysisStatus" to AnalysisStatus.FAILED.name,
                            "errorReason" to parsed.error.take(950)
                        )
                    )
                } else {
                    val aiRes = runCatching {
                        retryTransientAi(settings.autoRetryTransient) {
                            aiEngine.analyzeDocumentAndPages(
                                fileName = fileRec.fileName,
                                relativePath = fileRec.relativePath,
                                extractedText = parsed.extractedText,
                                pageBitmaps = parsed.pageBitmaps
                            )
                        }
                    }
                    parsed.pageBitmaps.forEach { it.recycle() }
                    if (aiRes.isSuccess) {
                        val summary = aiRes.getOrThrow().take(10000)
                        corpusMutex.withLock {
                            onDone(false)
                            corpusBuilder.appendLine("=== Document: ${fileRec.relativePath} ===")
                            corpusBuilder.appendLine(summary.take(5000))
                        }
                        repository.updateFileStatus(
                            userId, projectId, fileRec.id, mapOf(
                                "analysisStatus" to AnalysisStatus.COMPLETED.name,
                                "extractedPreview" to summary,
                                "errorReason" to ""
                            )
                        )
                        if (fileRec.sha256.isNotBlank()) {
                            repository.saveFingerprintCache(
                                FileFingerprintCacheEntity(
                                    cacheKey = "${fileRec.sha256}:${FileIntelligenceEngine.PROCESSING_VERSION}",
                                    sha256 = fileRec.sha256,
                                    processingVersion = FileIntelligenceEngine.PROCESSING_VERSION,
                                    fileCategory = fileRec.fileCategory,
                                    extractedPreview = summary,
                                    durationMs = 0L,
                                    transcriptJson = "",
                                    sceneJson = "",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        }
                    } else {
                        corpusMutex.withLock { onFail() }
                        val err = aiRes.exceptionOrNull()?.localizedMessage ?: "AI document analysis failed"
                        repository.updateFileStatus(
                            userId, projectId, fileRec.id, mapOf(
                                "analysisStatus" to AnalysisStatus.FAILED.name,
                                "errorReason" to err.take(950)
                            )
                        )
                    }
                }
            }

            FileCategory.IMAGE -> {
                updateStage(userId, projectId, ProjectStatus.READING_DOCS, "OCR & Vision: ${fileRec.fileName}...", currentAnalyzed(), totalSupported)
                val bmp = mediaEngine.decodeSampledImage(localFile)
                if (bmp == null) {
                    corpusMutex.withLock { onFail() }
                    repository.updateFileStatus(
                        userId, projectId, fileRec.id, mapOf(
                            "analysisStatus" to AnalysisStatus.FAILED.name,
                            "errorReason" to "Unable to decode image file."
                        )
                    )
                } else {
                    val aiRes = runCatching {
                        retryTransientAi(settings.autoRetryTransient) {
                            aiEngine.analyzeImage(fileRec.fileName, fileRec.relativePath, bmp)
                        }
                    }
                    bmp.recycle()
                    if (aiRes.isSuccess) {
                        val summary = aiRes.getOrThrow().take(10000)
                        corpusMutex.withLock {
                            onDone(false)
                            corpusBuilder.appendLine("=== Image: ${fileRec.relativePath} ===")
                            corpusBuilder.appendLine(summary.take(3000))
                        }
                        repository.updateFileStatus(
                            userId, projectId, fileRec.id, mapOf(
                                "analysisStatus" to AnalysisStatus.COMPLETED.name,
                                "extractedPreview" to summary,
                                "errorReason" to ""
                            )
                        )
                        if (fileRec.sha256.isNotBlank()) {
                            repository.saveFingerprintCache(
                                FileFingerprintCacheEntity(
                                    cacheKey = "${fileRec.sha256}:${FileIntelligenceEngine.PROCESSING_VERSION}",
                                    sha256 = fileRec.sha256,
                                    processingVersion = FileIntelligenceEngine.PROCESSING_VERSION,
                                    fileCategory = fileRec.fileCategory,
                                    extractedPreview = summary,
                                    durationMs = 0L,
                                    transcriptJson = "",
                                    sceneJson = "",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        }
                    } else {
                        corpusMutex.withLock { onFail() }
                        repository.updateFileStatus(
                            userId, projectId, fileRec.id, mapOf(
                                "analysisStatus" to AnalysisStatus.FAILED.name,
                                "errorReason" to (aiRes.exceptionOrNull()?.localizedMessage ?: "Image AI failed").take(950)
                            )
                        )
                    }
                }
            }

            FileCategory.SUBTITLE -> {
                updateStage(userId, projectId, ProjectStatus.GENERATING_TRANSCRIPT, "Parsing subtitles: ${fileRec.fileName}...", currentAnalyzed(), totalSupported)
                val cues = DocumentAndSubtitleParser.parseSubtitles(
                    localFile, fileRec.extension, userId, fileRec.id, fileRec.fileName
                )
                if (cues.isEmpty()) {
                    corpusMutex.withLock { onFail() }
                    repository.updateFileStatus(
                        userId, projectId, fileRec.id, mapOf(
                            "analysisStatus" to AnalysisStatus.FAILED.name,
                            "errorReason" to "No valid subtitle cues found."
                        )
                    )
                } else {
                    val grouped = cues.chunked(25)
                    val builtSegments = mutableListOf<TranscriptSegment>()
                    for (grp in grouped) {
                        val combinedText = grp.joinToString(" ") { it.textOriginal }
                        val seg = TranscriptSegment(
                            userId = userId,
                            fileId = fileRec.id,
                            fileName = fileRec.fileName,
                            startMs = grp.first().startMs,
                            endMs = grp.last().endMs,
                            speaker = grp.firstOrNull { it.speaker.isNotBlank() }?.speaker.orEmpty(),
                            textOriginal = combinedText,
                            available = true
                        )
                        builtSegments.add(seg)
                        repository.addTranscriptSegment(userId, projectId, seg)
                        corpusMutex.withLock {
                            corpusBuilder.appendLine("[${fileRec.fileName} ${formatTimeMs(grp.first().startMs)}] $combinedText")
                        }
                    }
                    val preview = cues.take(15).joinToString("\n") { "[${formatTimeMs(it.startMs)}] ${it.textOriginal}" }
                    corpusMutex.withLock { onDone(false) }
                    repository.updateFileStatus(
                        userId, projectId, fileRec.id, mapOf(
                            "analysisStatus" to AnalysisStatus.COMPLETED.name,
                            "extractedPreview" to preview,
                            "errorReason" to ""
                        )
                    )
                    if (fileRec.sha256.isNotBlank()) {
                        repository.saveFingerprintCache(
                            FileFingerprintCacheEntity(
                                cacheKey = "${fileRec.sha256}:${FileIntelligenceEngine.PROCESSING_VERSION}",
                                sha256 = fileRec.sha256,
                                processingVersion = FileIntelligenceEngine.PROCESSING_VERSION,
                                fileCategory = fileRec.fileCategory,
                                extractedPreview = preview,
                                durationMs = 0L,
                                transcriptJson = serializeTranscripts(builtSegments),
                                sceneJson = "",
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            else -> Unit
        }
    }

    private suspend fun restoreCachedMediaToProject(
        userId: String,
        projectId: String,
        fileRec: ProjectFileRecord,
        cached: FileFingerprintCacheEntity,
        corpusBuilder: StringBuilder
    ) {
        if (cached.transcriptJson.isNotBlank()) {
            runCatching {
                val arr = JSONArray(cached.transcriptJson)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val seg = TranscriptSegment(
                        userId = userId,
                        fileId = fileRec.id,
                        fileName = fileRec.fileName,
                        startMs = o.optLong("startMs", 0L),
                        endMs = o.optLong("endMs", 0L),
                        speaker = o.optString("speaker", ""),
                        topicHeading = o.optString("topicHeading", ""),
                        textOriginal = o.optString("textOriginal", ""),
                        textBengali = o.optString("textBengali", ""),
                        available = o.optBoolean("available", true)
                    )
                    repository.addTranscriptSegment(userId, projectId, seg)
                    corpusMutex.withLock {
                        corpusBuilder.appendLine("[${fileRec.fileName} ${formatTimeMs(seg.startMs)}] ${seg.textOriginal} | ${seg.textBengali}")
                    }
                }
            }
        }
        if (cached.sceneJson.isNotBlank()) {
            runCatching {
                val arr = JSONArray(cached.sceneJson)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val scn = SceneIndexItem(
                        userId = userId,
                        fileId = fileRec.id,
                        fileName = fileRec.fileName,
                        startMs = o.optLong("startMs", 0L),
                        endMs = o.optLong("endMs", 0L),
                        title = o.optString("title", ""),
                        visualDescription = o.optString("visualDescription", ""),
                        spokenExplanation = o.optString("spokenExplanation", ""),
                        onScreenText = o.optString("onScreenText", "")
                    )
                    repository.addSceneItem(userId, projectId, scn)
                }
            }
        }
    }

    private fun serializeTranscripts(items: List<TranscriptSegment>): String {
        val arr = JSONArray()
        items.take(80).forEach {
            arr.put(JSONObject().apply {
                put("startMs", it.startMs)
                put("endMs", it.endMs)
                put("speaker", it.speaker)
                put("topicHeading", it.topicHeading)
                put("textOriginal", it.textOriginal.take(1500))
                put("textBengali", it.textBengali.take(1500))
                put("available", it.available)
            })
        }
        return arr.toString()
    }

    private fun serializeScenes(items: List<SceneIndexItem>): String {
        val arr = JSONArray()
        items.take(60).forEach {
            arr.put(JSONObject().apply {
                put("startMs", it.startMs)
                put("endMs", it.endMs)
                put("title", it.title)
                put("visualDescription", it.visualDescription.take(600))
                put("spokenExplanation", it.spokenExplanation.take(600))
                put("onScreenText", it.onScreenText.take(600))
            })
        }
        return arr.toString()
    }

    private suspend fun updateStage(
        userId: String,
        projectId: String,
        stage: ProjectStatus,
        message: String,
        filesProcessed: Int = _liveProgress.value.filesProcessed,
        totalSupported: Int = _liveProgress.value.totalSupportedFiles,
        audioMs: Long = _liveProgress.value.videoDurationProcessedMs,
        totalVideoMs: Long = _liveProgress.value.totalVideoDurationMs
    ) {
        _liveProgress.value = LiveJobProgress(
            activeProjectId = projectId,
            stage = stage,
            stageMessage = message,
            filesProcessed = filesProcessed,
            totalSupportedFiles = totalSupported,
            videoDurationProcessedMs = audioMs,
            totalVideoDurationMs = totalVideoMs,
            isRunning = true,
            isPaused = false
        )
        repository.updateProjectFields(
            userId, projectId, mapOf(
                "status" to stage.name,
                "stageMessage" to message.take(480),
                "analyzedFiles" to filesProcessed.toLong()
            )
        )
    }

    private fun audioMimeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        else -> "audio/mp4"
    }

    private fun emitNotification(title: String, message: String, isError: Boolean = false) {
        val item = InAppNotification(
            id = UUID.randomUUID().toString(),
            title = title,
            message = message,
            isError = isError
        )
        _notifications.value = (listOf(item) + _notifications.value).take(12)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI Super Learning Jobs",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            mgr.createNotificationChannel(channel)
        }
    }

    private fun postSystemNotification(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
        NotificationManagerCompat.from(context).notify(1001, builder.build())
    }
}
