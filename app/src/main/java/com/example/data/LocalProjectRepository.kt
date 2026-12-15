package com.example.data

import android.content.Context
import com.example.data.local.AppRoomDatabase
import com.example.data.local.ChapterEntity
import com.example.data.local.ExclusionAuditEntity
import com.example.data.local.FileFingerprintCacheEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.GeneratedArtifactEntity
import com.example.data.local.LearningDao
import com.example.data.local.LessonEntity
import com.example.data.local.MediaChunkCheckpointEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.QuizEntity
import com.example.data.local.SceneEntity
import com.example.data.local.StudyPlanTaskEntity
import com.example.data.local.TranscriptEntity
import com.example.data.local.TutorMessageEntity
import com.example.model.ExclusionAuditRecord
import com.example.model.FlashcardItem
import com.example.model.GeneratedArtifactItem
import com.example.model.KnowledgeChapter
import com.example.model.LearningLesson
import com.example.model.LearningProject
import com.example.model.MasteryStatus
import com.example.model.MediaChunkCheckpoint
import com.example.model.ProjectFileRecord
import com.example.model.ProjectStatus
import com.example.model.QuizQuestionItem
import com.example.model.SceneIndexItem
import com.example.model.StudyPlanTask
import com.example.model.TranscriptSegment
import com.example.model.TutorDifficulty
import com.example.model.TutorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

class LocalProjectRepository(
    private val dao: LearningDao,
    private val context: Context? = null
) {
    constructor(context: Context) : this(AppRoomDatabase.getInstance(context).learningDao(), context.applicationContext)

    fun observeProjects(userId: String = "local_user"): Flow<List<LearningProject>> =
        dao.observeProjects().map { list -> list.map { it.toDomain() } }

    fun observeProject(userId: String = "local_user", projectId: String): Flow<LearningProject?> =
        dao.observeProject(projectId).map { it?.toDomain() }

    fun observeFiles(userId: String = "local_user", projectId: String): Flow<List<ProjectFileRecord>> =
        dao.observeFiles(projectId).map { list -> list.map { it.toDomain() } }

    fun observeTranscripts(userId: String = "local_user", projectId: String): Flow<List<TranscriptSegment>> =
        dao.observeTranscripts(projectId).map { list -> list.map { it.toDomain() } }

    fun observeScenes(userId: String = "local_user", projectId: String): Flow<List<SceneIndexItem>> =
        dao.observeScenes(projectId).map { list -> list.map { it.toDomain() } }

    fun observeChapters(userId: String = "local_user", projectId: String): Flow<List<KnowledgeChapter>> =
        dao.observeChapters(projectId).map { list -> list.map { it.toDomain() } }

    fun observeLessons(userId: String = "local_user", projectId: String): Flow<List<LearningLesson>> =
        dao.observeLessons(projectId).map { list -> list.map { it.toDomain() } }

    fun observeFlashcards(userId: String = "local_user", projectId: String): Flow<List<FlashcardItem>> =
        dao.observeFlashcards(projectId).map { list -> list.map { it.toDomain() } }

    fun observeQuizzes(userId: String = "local_user", projectId: String): Flow<List<QuizQuestionItem>> =
        dao.observeQuizzes(projectId).map { list -> list.map { it.toDomain() } }

    fun observeTutorMessages(userId: String = "local_user", projectId: String): Flow<List<TutorMessage>> =
        dao.observeTutorMessages(projectId).map { list -> list.map { it.toDomain() } }

    fun observeExclusionAudit(projectId: String): Flow<List<ExclusionAuditRecord>> =
        dao.observeExclusionAudit(projectId).map { list -> list.map { it.toDomain() } }

    fun observeProjectCheckpoints(projectId: String): Flow<List<MediaChunkCheckpoint>> =
        dao.observeProjectCheckpoints(projectId).map { list -> list.map { it.toDomain() } }

    fun observeArtifacts(projectId: String): Flow<List<GeneratedArtifactItem>> =
        dao.observeArtifacts(projectId).map { list -> list.map { it.toDomain(context) } }

    fun observeStudyPlan(projectId: String): Flow<List<StudyPlanTask>> =
        dao.observeStudyPlan(projectId).map { list -> list.map { it.toDomain() } }

    suspend fun getInterruptedProjects(): List<LearningProject> =
        dao.getInterruptedProjects().map { it.toDomain() }

    suspend fun getFilesOnce(projectId: String): List<ProjectFileRecord> =
        dao.getFilesOnce(projectId).map { it.toDomain() }

    suspend fun getProjectOnce(projectId: String): LearningProject? =
        dao.getProjectOnce(projectId)?.toDomain()

    suspend fun getAllTranscriptsOnce(): List<TranscriptSegment> =
        dao.getAllTranscriptsOnce().map { it.toDomain() }

    suspend fun getAllScenesOnce(): List<SceneIndexItem> =
        dao.getAllScenesOnce().map { it.toDomain() }

    suspend fun getAllChaptersOnce(): List<KnowledgeChapter> =
        dao.getAllChaptersOnce().map { it.toDomain() }

    suspend fun getExclusionAuditOnce(projectId: String): List<ExclusionAuditRecord> =
        dao.getExclusionAuditOnce(projectId).map { it.toDomain() }

    suspend fun getArtifactsOnce(projectId: String): List<GeneratedArtifactItem> =
        dao.getArtifactsOnce(projectId).map { it.toDomain(context) }

    suspend fun getChunkCheckpointsOnce(projectId: String, fileId: String): List<MediaChunkCheckpoint> =
        dao.getChunkCheckpointsOnce(projectId, fileId).map { it.toDomain() }

    suspend fun getFingerprintCache(sha256: String, processingVersion: Int): FileFingerprintCacheEntity? {
        if (sha256.isBlank()) return null
        return dao.getFingerprintCache("$sha256:$processingVersion")
    }

    suspend fun saveFingerprintCache(entity: FileFingerprintCacheEntity): Result<Unit> = safeWrite {
        dao.upsertFingerprintCache(entity)
    }

    suspend fun addExclusionAudit(record: ExclusionAuditRecord): Result<Unit> = safeWrite {
        val auditId = record.id.ifBlank { "aud_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        dao.upsertExclusionAudit(
            ExclusionAuditEntity(
                id = auditId,
                projectId = record.projectId,
                fileId = record.fileId,
                fileName = record.fileName.take(300),
                fileCategory = record.fileCategory.take(40),
                sizeBytes = record.sizeBytes.coerceAtLeast(0L),
                decision = record.decision,
                reason = record.reason.take(500),
                duplicateOf = record.duplicateOf.take(500),
                approvedAtMs = record.approvedAtMs
            )
        )
    }

    suspend fun upsertChunkCheckpoint(checkpoint: MediaChunkCheckpoint): Result<Unit> = safeWrite {
        val cpId = checkpoint.id.ifBlank { "${checkpoint.fileId}_seg_${checkpoint.segmentIndex}" }
        dao.upsertChunkCheckpoint(
            MediaChunkCheckpointEntity(
                id = cpId,
                projectId = checkpoint.projectId,
                fileId = checkpoint.fileId,
                segmentIndex = checkpoint.segmentIndex,
                startMs = checkpoint.startMs,
                endMs = checkpoint.endMs,
                status = checkpoint.status,
                audioDone = checkpoint.audioDone,
                visualFramesSampled = checkpoint.visualFramesSampled,
                summaryNote = checkpoint.summaryNote.take(4000),
                errorReason = checkpoint.errorReason.take(900),
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveGeneratedArtifact(item: GeneratedArtifactItem): Result<String> = safeWrite {
        val artId = item.id.ifBlank { "art_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        val storedText = if (item.contentText.isNotBlank()) {
            SecureStorageHelper.encryptString(item.contentText.take(32000))
        } else {
            ""
        }
        dao.upsertArtifact(
            GeneratedArtifactEntity(
                id = artId,
                projectId = item.projectId,
                artifactType = item.artifactType,
                title = item.title.take(240),
                contentText = storedText,
                imagePath = item.imagePath.take(1000),
                sourceRefs = item.sourceRefs.take(30),
                createdAtMs = item.createdAtMs.takeIf { it > 0L } ?: now,
                updatedAtMs = now
            )
        )
        artId
    }

    suspend fun replaceStudyPlanTasks(projectId: String, tasks: List<StudyPlanTask>): Result<Unit> = safeWrite {
        for (task in tasks) {
            val id = task.id.ifBlank { "sp_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
            dao.upsertStudyPlanTask(
                StudyPlanTaskEntity(
                    id = id,
                    projectId = projectId,
                    dayNumber = task.dayNumber.coerceAtLeast(1),
                    titleBn = task.titleBn.take(300),
                    focusTopic = task.focusTopic.take(200),
                    estimatedMinutes = task.estimatedMinutes.coerceIn(5, 240),
                    completed = task.completed,
                    dueAtMs = task.dueAtMs
                )
            )
        }
    }

    suspend fun toggleStudyPlanTask(taskId: String, completed: Boolean): Result<Unit> = safeWrite {
        dao.toggleStudyPlanTask(taskId, completed)
    }

    suspend fun createProject(
        userId: String,
        projectId: String,
        name: String,
        zipNames: List<String>,
        totalBytes: Long,
        originalZipUris: List<String> = emptyList()
    ): Result<String> = safeWrite {
        val now = System.currentTimeMillis()
        dao.upsertProject(
            ProjectEntity(
                id = projectId,
                userId = userId,
                name = name.trim().take(120).ifBlank { "New Learning Project" },
                status = ProjectStatus.CREATED.name,
                stageMessage = "Queued",
                totalZips = zipNames.size.toLong(),
                extractedZips = 0L,
                totalFiles = 0L,
                supportedFiles = 0L,
                analyzedFiles = 0L,
                failedFiles = 0L,
                unsupportedFiles = 0L,
                totalBytes = totalBytes.coerceAtLeast(0L),
                totalVideoDurationMs = 0L,
                analyzedAudioMs = 0L,
                visualCoverageMs = 0L,
                missingVideoRanges = "",
                remainingWork = "",
                knowledgeOverviewBn = "",
                finalSummaryBn = "",
                zipNames = zipNames.take(30),
                createdAtMs = now,
                updatedAtMs = now,
                originalZipUris = originalZipUris.take(30)
            )
        )
        projectId
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun updateProjectFields(
        userId: String,
        projectId: String,
        updates: Map<String, Any?>
    ): Result<Unit> = safeWrite {
        val existing = dao.getProjectOnce(projectId) ?: return@safeWrite
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            name = (updates["name"] as? String) ?: existing.name,
            status = (updates["status"] as? String) ?: existing.status,
            stageMessage = (updates["stageMessage"] as? String) ?: existing.stageMessage,
            isPreliminaryReady = (updates["isPreliminaryReady"] as? Boolean) ?: existing.isPreliminaryReady,
            detectedCourseTitle = (updates["detectedCourseTitle"] as? String) ?: existing.detectedCourseTitle,
            totalZips = (updates["totalZips"] as? Number)?.toLong() ?: existing.totalZips,
            extractedZips = (updates["extractedZips"] as? Number)?.toLong() ?: existing.extractedZips,
            totalFiles = (updates["totalFiles"] as? Number)?.toLong() ?: existing.totalFiles,
            supportedFiles = (updates["supportedFiles"] as? Number)?.toLong() ?: existing.supportedFiles,
            analyzedFiles = (updates["analyzedFiles"] as? Number)?.toLong() ?: existing.analyzedFiles,
            cachedHits = (updates["cachedHits"] as? Number)?.toLong() ?: existing.cachedHits,
            duplicateFiles = (updates["duplicateFiles"] as? Number)?.toLong() ?: existing.duplicateFiles,
            excludedFiles = (updates["excludedFiles"] as? Number)?.toLong() ?: existing.excludedFiles,
            failedFiles = (updates["failedFiles"] as? Number)?.toLong() ?: existing.failedFiles,
            unsupportedFiles = (updates["unsupportedFiles"] as? Number)?.toLong() ?: existing.unsupportedFiles,
            totalBytes = (updates["totalBytes"] as? Number)?.toLong() ?: existing.totalBytes,
            savedBytesByCleaner = (updates["savedBytesByCleaner"] as? Number)?.toLong() ?: existing.savedBytesByCleaner,
            totalVideoDurationMs = (updates["totalVideoDurationMs"] as? Number)?.toLong() ?: existing.totalVideoDurationMs,
            analyzedAudioMs = (updates["analyzedAudioMs"] as? Number)?.toLong() ?: existing.analyzedAudioMs,
            visualCoverageMs = (updates["visualCoverageMs"] as? Number)?.toLong() ?: existing.visualCoverageMs,
            visualSampledFramesCount = (updates["visualSampledFramesCount"] as? Number)?.toLong() ?: existing.visualSampledFramesCount,
            transcriptCoveragePct = (updates["transcriptCoveragePct"] as? Number)?.toInt() ?: existing.transcriptCoveragePct,
            missingVideoRanges = (updates["missingVideoRanges"] as? String) ?: existing.missingVideoRanges,
            remainingWork = (updates["remainingWork"] as? String) ?: existing.remainingWork,
            overview5MinBn = (updates["overview5MinBn"] as? String) ?: existing.overview5MinBn,
            knowledgeOverviewBn = (updates["knowledgeOverviewBn"] as? String) ?: existing.knowledgeOverviewBn,
            finalSummaryBn = (updates["finalSummaryBn"] as? String) ?: existing.finalSummaryBn,
            updatedAtMs = now
        )
        dao.upsertProject(updated)
    }

    suspend fun renameProject(userId: String, projectId: String, newName: String): Result<Unit> {
        val trimmed = newName.trim().take(120)
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("Project name cannot be blank"))
        return safeWrite {
            dao.renameProject(projectId, trimmed, System.currentTimeMillis())
        }
    }

    suspend fun upsertFileRecord(
        userId: String,
        projectId: String,
        record: ProjectFileRecord
    ): Result<String> = safeWrite {
        val fileId = record.id.ifBlank { "file_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertFile(
            ProjectFileEntity(
                id = fileId,
                projectId = projectId,
                userId = userId,
                fileName = record.fileName.take(300).ifBlank { "unknown" },
                relativePath = record.relativePath.take(600).ifBlank { "unknown" },
                sourceZipName = record.sourceZipName.take(300),
                fileCategory = record.fileCategory,
                extension = record.extension.take(20),
                sizeBytes = record.sizeBytes.coerceAtLeast(0L),
                sha256 = record.sha256.take(128),
                localPath = record.localPath.take(1000),
                extractionStatus = record.extractionStatus,
                analysisStatus = record.analysisStatus,
                errorReason = record.errorReason.take(1000),
                durationMs = record.durationMs.coerceAtLeast(0L),
                audioProcessedMs = record.audioProcessedMs.coerceAtLeast(0L),
                visualCoveredMs = record.visualCoveredMs.coerceAtLeast(0L),
                completedSegments = record.completedSegments.coerceAtLeast(0L),
                failedSegments = record.failedSegments.coerceAtLeast(0L),
                missingRangesText = record.missingRangesText.take(1000),
                extractedPreview = record.extractedPreview.take(11500),
                createdAtMs = now,
                updatedAtMs = now,
                cleanerSuggestedExclude = record.cleanerSuggestedExclude,
                cleanerReason = record.cleanerReason.take(500),
                cleanerDecision = record.cleanerDecision,
                isDuplicate = record.isDuplicate,
                duplicateOfPath = record.duplicateOfPath.take(600),
                qualityWarning = record.qualityWarning.take(400),
                dependencyGroup = record.dependencyGroup.take(200),
                fromFingerprintCache = record.fromFingerprintCache,
                sampledFramesCount = record.sampledFramesCount.coerceAtLeast(0L)
            )
        )
        fileId
    }

    suspend fun updateFileStatus(
        userId: String,
        projectId: String,
        fileId: String,
        updates: Map<String, Any?>
    ): Result<Unit> = safeWrite {
        val existing = dao.getFileOnce(fileId) ?: return@safeWrite
        dao.upsertFile(
            existing.copy(
                extractionStatus = (updates["extractionStatus"] as? String) ?: existing.extractionStatus,
                analysisStatus = (updates["analysisStatus"] as? String) ?: existing.analysisStatus,
                cleanerSuggestedExclude = (updates["cleanerSuggestedExclude"] as? Boolean) ?: existing.cleanerSuggestedExclude,
                cleanerReason = (updates["cleanerReason"] as? String) ?: existing.cleanerReason,
                cleanerDecision = (updates["cleanerDecision"] as? String) ?: existing.cleanerDecision,
                isDuplicate = (updates["isDuplicate"] as? Boolean) ?: existing.isDuplicate,
                duplicateOfPath = (updates["duplicateOfPath"] as? String) ?: existing.duplicateOfPath,
                qualityWarning = (updates["qualityWarning"] as? String) ?: existing.qualityWarning,
                dependencyGroup = (updates["dependencyGroup"] as? String) ?: existing.dependencyGroup,
                fromFingerprintCache = (updates["fromFingerprintCache"] as? Boolean) ?: existing.fromFingerprintCache,
                sampledFramesCount = (updates["sampledFramesCount"] as? Number)?.toLong() ?: existing.sampledFramesCount,
                errorReason = (updates["errorReason"] as? String) ?: existing.errorReason,
                durationMs = (updates["durationMs"] as? Number)?.toLong() ?: existing.durationMs,
                audioProcessedMs = (updates["audioProcessedMs"] as? Number)?.toLong() ?: existing.audioProcessedMs,
                visualCoveredMs = (updates["visualCoveredMs"] as? Number)?.toLong() ?: existing.visualCoveredMs,
                completedSegments = (updates["completedSegments"] as? Number)?.toLong() ?: existing.completedSegments,
                failedSegments = (updates["failedSegments"] as? Number)?.toLong() ?: existing.failedSegments,
                missingRangesText = (updates["missingRangesText"] as? String) ?: existing.missingRangesText,
                extractedPreview = (updates["extractedPreview"] as? String) ?: existing.extractedPreview,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun addTranscriptSegment(
        userId: String,
        projectId: String,
        segment: TranscriptSegment
    ): Result<Unit> = safeWrite {
        val segId = segment.id.ifBlank { "seg_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertTranscript(
            TranscriptEntity(
                id = segId,
                projectId = projectId,
                userId = userId,
                fileId = segment.fileId.take(128).ifBlank { "unknown" },
                fileName = segment.fileName.take(300).ifBlank { "unknown" },
                startMs = segment.startMs.coerceAtLeast(0L),
                endMs = segment.endMs.coerceAtLeast(0L),
                speaker = segment.speaker.take(120),
                topicHeading = segment.topicHeading.take(300),
                textOriginal = segment.textOriginal.take(14500),
                textBengali = segment.textBengali.take(14500),
                importantTerms = segment.importantTerms.take(30),
                available = segment.available,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun addSceneItem(
        userId: String,
        projectId: String,
        scene: SceneIndexItem
    ): Result<Unit> = safeWrite {
        val sceneId = scene.id.ifBlank { "scn_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertScene(
            SceneEntity(
                id = sceneId,
                projectId = projectId,
                userId = userId,
                fileId = scene.fileId.take(128).ifBlank { "unknown" },
                fileName = scene.fileName.take(300).ifBlank { "unknown" },
                startMs = scene.startMs.coerceAtLeast(0L),
                endMs = scene.endMs.coerceAtLeast(0L),
                title = scene.title.take(240).ifBlank { "Scene" },
                visualDescription = scene.visualDescription.take(4900),
                spokenExplanation = scene.spokenExplanation.take(4900),
                onScreenText = scene.onScreenText.take(4900),
                keyPoints = scene.keyPoints.take(20),
                relatedTranscriptRef = scene.relatedTranscriptRef.take(300),
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun addChapter(
        userId: String,
        projectId: String,
        chapter: KnowledgeChapter
    ): Result<Unit> = safeWrite {
        val chId = chapter.id.ifBlank { "ch_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertChapter(
            ChapterEntity(
                id = chId,
                projectId = projectId,
                userId = userId,
                orderIndex = chapter.orderIndex.coerceAtLeast(0L),
                title = chapter.title.take(240).ifBlank { "Chapter" },
                explanationBn = chapter.explanationBn.take(19500),
                concepts = chapter.concepts.take(30),
                definitions = chapter.definitions.take(30),
                keyFacts = chapter.keyFacts.take(30),
                examples = chapter.examples.take(20),
                stepByStep = chapter.stepByStep.take(25),
                formulas = chapter.formulas.take(20),
                diagramDescriptions = chapter.diagramDescriptions.take(20),
                practicalApps = chapter.practicalApps.take(20),
                faqs = chapter.faqs.take(20),
                sourceReferences = chapter.sourceReferences.take(40),
                epistemicLabel = chapter.epistemicLabel.take(120),
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun addLesson(
        userId: String,
        projectId: String,
        lesson: LearningLesson
    ): Result<Unit> = safeWrite {
        val lessonId = lesson.id.ifBlank { "lsn_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertLesson(
            LessonEntity(
                id = lessonId,
                projectId = projectId,
                userId = userId,
                orderIndex = lesson.orderIndex.coerceAtLeast(0L),
                priority = lesson.priority.coerceIn(1L, 10L),
                mode = lesson.mode,
                title = lesson.title.take(240).ifBlank { "Lesson" },
                explanationBn = lesson.explanationBn.take(11500),
                practicalExample = lesson.practicalExample.take(4900),
                essentialFacts = lesson.essentialFacts.take(20),
                checkQuestion = lesson.checkQuestion.take(1400),
                checkAnswer = lesson.checkAnswer.take(2900),
                mnemonic = lesson.mnemonic.take(1900),
                feynmanPrompt = lesson.feynmanPrompt.take(1900),
                storyHook = lesson.storyHook.take(2400),
                memoryPalaceCue = lesson.memoryPalaceCue.take(1900),
                masteryStatus = lesson.masteryStatus,
                reviewCount = lesson.reviewCount.coerceAtLeast(0L),
                nextReviewAtMs = lesson.nextReviewAtMs.coerceAtLeast(0L),
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun updateLessonMastery(
        userId: String,
        projectId: String,
        lessonId: String,
        status: MasteryStatus,
        reviewCount: Long,
        nextReviewAtMs: Long
    ): Result<Unit> = safeWrite {
        dao.updateLessonMastery(
            lessonId = lessonId,
            status = status.name,
            reviewCount = reviewCount.coerceAtLeast(0L),
            nextReviewAtMs = nextReviewAtMs.coerceAtLeast(0L),
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun addFlashcard(
        userId: String,
        projectId: String,
        card: FlashcardItem
    ): Result<Unit> = safeWrite {
        val cardId = card.id.ifBlank { "fc_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertFlashcard(
            FlashcardEntity(
                id = cardId,
                projectId = projectId,
                userId = userId,
                topic = card.topic.take(200).ifBlank { "General" },
                front = card.front.take(1950).ifBlank { "Question" },
                backBn = card.backBn.take(3950).ifBlank { "Answer" },
                sourceRef = card.sourceRef.take(300),
                intervalDays = card.intervalDays.coerceAtLeast(0L),
                correctCount = card.correctCount.coerceAtLeast(0L),
                incorrectCount = card.incorrectCount.coerceAtLeast(0L),
                nextReviewAtMs = card.nextReviewAtMs.coerceAtLeast(0L),
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun updateFlashcardReview(
        userId: String,
        projectId: String,
        cardId: String,
        intervalDays: Long,
        correctCount: Long,
        incorrectCount: Long,
        nextReviewAtMs: Long
    ): Result<Unit> = safeWrite {
        dao.updateFlashcardReview(
            cardId = cardId,
            intervalDays = intervalDays.coerceAtLeast(0L),
            correctCount = correctCount.coerceAtLeast(0L),
            incorrectCount = incorrectCount.coerceAtLeast(0L),
            nextReviewAtMs = nextReviewAtMs.coerceAtLeast(0L),
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun addQuizQuestion(
        userId: String,
        projectId: String,
        quiz: QuizQuestionItem
    ): Result<Unit> = safeWrite {
        val quizId = quiz.id.ifBlank { "qz_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        val now = System.currentTimeMillis()
        dao.upsertQuiz(
            QuizEntity(
                id = quizId,
                projectId = projectId,
                userId = userId,
                topic = quiz.topic.take(200).ifBlank { "Topic" },
                questionType = quiz.questionType,
                question = quiz.question.take(2450).ifBlank { "Question" },
                options = quiz.options.take(10),
                correctAnswer = quiz.correctAnswer.take(2450).ifBlank { "Answer" },
                explanationBn = quiz.explanationBn.take(4950),
                userAnswer = quiz.userAnswer.take(2450),
                attempted = quiz.attempted,
                answeredCorrectly = quiz.answeredCorrectly,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun submitQuizAnswer(
        userId: String,
        projectId: String,
        quizId: String,
        userAnswer: String,
        answeredCorrectly: Boolean
    ): Result<Unit> = safeWrite {
        dao.submitQuizAnswer(
            quizId = quizId,
            userAnswer = userAnswer.take(2450),
            answeredCorrectly = answeredCorrectly,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun addTutorMessage(
        userId: String,
        projectId: String,
        role: String,
        text: String,
        sourceRefs: List<String>,
        difficulty: TutorDifficulty
    ): Result<Unit> = safeWrite {
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val now = System.currentTimeMillis()
        dao.upsertTutorMessage(
            TutorMessageEntity(
                id = msgId,
                projectId = projectId,
                userId = userId,
                role = role,
                text = text.take(24500).ifBlank { "..." },
                sourceRefs = sourceRefs.take(20),
                difficulty = difficulty.name,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun deleteProjectCompletely(
        context: Context,
        userId: String,
        projectId: String
    ): Result<Unit> = safeWrite {
        dao.deleteProject(projectId)
        val localDir = File(context.filesDir, "projects/$projectId")
        if (localDir.exists()) {
            localDir.deleteRecursively()
        }
    }

    private suspend fun <T> safeWrite(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

private fun ProjectEntity.toDomain() = LearningProject(
    id = id, userId = userId, name = name, status = status, stageMessage = stageMessage,
    isPreliminaryReady = isPreliminaryReady, detectedCourseTitle = detectedCourseTitle,
    totalZips = totalZips, extractedZips = extractedZips, totalFiles = totalFiles,
    supportedFiles = supportedFiles, analyzedFiles = analyzedFiles, cachedHits = cachedHits,
    duplicateFiles = duplicateFiles, excludedFiles = excludedFiles,
    failedFiles = failedFiles, unsupportedFiles = unsupportedFiles, totalBytes = totalBytes,
    savedBytesByCleaner = savedBytesByCleaner,
    totalVideoDurationMs = totalVideoDurationMs, analyzedAudioMs = analyzedAudioMs,
    visualCoverageMs = visualCoverageMs, visualSampledFramesCount = visualSampledFramesCount,
    transcriptCoveragePct = transcriptCoveragePct,
    missingVideoRanges = missingVideoRanges, remainingWork = remainingWork,
    overview5MinBn = overview5MinBn,
    knowledgeOverviewBn = knowledgeOverviewBn, finalSummaryBn = finalSummaryBn,
    zipNames = zipNames, originalZipUris = originalZipUris,
    createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun ProjectFileEntity.toDomain() = ProjectFileRecord(
    id = id, userId = userId, fileName = fileName, relativePath = relativePath,
    sourceZipName = sourceZipName, fileCategory = fileCategory, extension = extension,
    sizeBytes = sizeBytes, sha256 = sha256, localPath = localPath,
    extractionStatus = extractionStatus, analysisStatus = analysisStatus,
    cleanerSuggestedExclude = cleanerSuggestedExclude, cleanerReason = cleanerReason,
    cleanerDecision = cleanerDecision, isDuplicate = isDuplicate,
    duplicateOfPath = duplicateOfPath, qualityWarning = qualityWarning,
    dependencyGroup = dependencyGroup, fromFingerprintCache = fromFingerprintCache,
    errorReason = errorReason, durationMs = durationMs, audioProcessedMs = audioProcessedMs,
    visualCoveredMs = visualCoveredMs, sampledFramesCount = sampledFramesCount,
    completedSegments = completedSegments, failedSegments = failedSegments,
    missingRangesText = missingRangesText, extractedPreview = extractedPreview,
    createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun ExclusionAuditEntity.toDomain() = ExclusionAuditRecord(
    id = id, projectId = projectId, fileId = fileId, fileName = fileName,
    fileCategory = fileCategory, sizeBytes = sizeBytes, decision = decision,
    reason = reason, duplicateOf = duplicateOf, approvedAtMs = approvedAtMs
)

private fun MediaChunkCheckpointEntity.toDomain() = MediaChunkCheckpoint(
    id = id, projectId = projectId, fileId = fileId, segmentIndex = segmentIndex,
    startMs = startMs, endMs = endMs, status = status, audioDone = audioDone,
    visualFramesSampled = visualFramesSampled, summaryNote = summaryNote,
    errorReason = errorReason, updatedAtMs = updatedAtMs
)

private fun GeneratedArtifactEntity.toDomain(context: Context?): GeneratedArtifactItem {
    val decrypted = if (contentText.isNotBlank()) {
        SecureStorageHelper.decryptString(contentText)
    } else contentText
    return GeneratedArtifactItem(
        id = id, projectId = projectId, artifactType = artifactType, title = title,
        contentText = decrypted, imagePath = imagePath, sourceRefs = sourceRefs,
        createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
    )
}

private fun StudyPlanTaskEntity.toDomain() = StudyPlanTask(
    id = id, projectId = projectId, dayNumber = dayNumber, titleBn = titleBn,
    focusTopic = focusTopic, estimatedMinutes = estimatedMinutes,
    completed = completed, dueAtMs = dueAtMs
)

private fun TranscriptEntity.toDomain() = TranscriptSegment(
    id = id, userId = userId, fileId = fileId, fileName = fileName,
    startMs = startMs, endMs = endMs, speaker = speaker, topicHeading = topicHeading,
    textOriginal = textOriginal, textBengali = textBengali, importantTerms = importantTerms,
    available = available, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun SceneEntity.toDomain() = SceneIndexItem(
    id = id, userId = userId, fileId = fileId, fileName = fileName,
    startMs = startMs, endMs = endMs, title = title, visualDescription = visualDescription,
    spokenExplanation = spokenExplanation, onScreenText = onScreenText, keyPoints = keyPoints,
    relatedTranscriptRef = relatedTranscriptRef, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun ChapterEntity.toDomain() = KnowledgeChapter(
    id = id, userId = userId, orderIndex = orderIndex, title = title,
    explanationBn = explanationBn, concepts = concepts, definitions = definitions,
    keyFacts = keyFacts, examples = examples, stepByStep = stepByStep, formulas = formulas,
    diagramDescriptions = diagramDescriptions, practicalApps = practicalApps, faqs = faqs,
    sourceReferences = sourceReferences, epistemicLabel = epistemicLabel,
    createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun LessonEntity.toDomain() = LearningLesson(
    id = id, userId = userId, orderIndex = orderIndex, priority = priority, mode = mode,
    title = title, explanationBn = explanationBn, practicalExample = practicalExample,
    essentialFacts = essentialFacts, checkQuestion = checkQuestion, checkAnswer = checkAnswer,
    mnemonic = mnemonic, feynmanPrompt = feynmanPrompt, storyHook = storyHook,
    memoryPalaceCue = memoryPalaceCue, masteryStatus = masteryStatus,
    reviewCount = reviewCount, nextReviewAtMs = nextReviewAtMs,
    createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun FlashcardEntity.toDomain() = FlashcardItem(
    id = id, userId = userId, topic = topic, front = front, backBn = backBn,
    sourceRef = sourceRef, intervalDays = intervalDays, correctCount = correctCount,
    incorrectCount = incorrectCount, nextReviewAtMs = nextReviewAtMs,
    createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun QuizEntity.toDomain() = QuizQuestionItem(
    id = id, userId = userId, topic = topic, questionType = questionType,
    question = question, options = options, correctAnswer = correctAnswer,
    explanationBn = explanationBn, userAnswer = userAnswer, attempted = attempted,
    answeredCorrectly = answeredCorrectly, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)

private fun TutorMessageEntity.toDomain() = TutorMessage(
    id = id, userId = userId, role = role, text = text, sourceRefs = sourceRefs,
    difficulty = difficulty, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs
)
