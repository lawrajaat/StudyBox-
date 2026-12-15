package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiLearningEngine
import com.example.data.LocalAppSettings
import com.example.data.LocalProjectRepository
import com.example.data.UserPreferencesStore
import com.example.model.AppLanguage
import com.example.model.ArtifactType
import com.example.model.BottleneckTelemetry
import com.example.model.CleanerDecision
import com.example.model.ExclusionAuditRecord
import com.example.model.FlashcardItem
import com.example.model.GeneratedArtifactItem
import com.example.model.InAppNotification
import com.example.model.KnowledgeChapter
import com.example.model.LearnerStats
import com.example.model.LearningLesson
import com.example.model.LearningProject
import com.example.model.LearningSpeed
import com.example.model.MasteryStatus
import com.example.model.ProjectFileRecord
import com.example.model.QuestionType
import com.example.model.QuizQuestionItem
import com.example.model.SceneIndexItem
import com.example.model.SelectedZipItem
import com.example.model.StudyPlanTask
import com.example.model.ThemePreference
import com.example.model.TranscriptSegment
import com.example.model.TutorDifficulty
import com.example.model.TutorMessage
import com.example.processing.ExportEngine
import com.example.processing.ExportType
import com.example.processing.FileIntelligenceEngine
import com.example.processing.LiveJobProgress
import com.example.processing.NetworkMonitor
import com.example.processing.ProjectProcessingCoordinator
import com.example.processing.VoiceBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "MainViewModel"

sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>
    data class Ready<T>(val value: T) : DataState<T>
    data class Error(val message: String) : DataState<Nothing>
}

sealed interface ToolGenerationState {
    data object Idle : ToolGenerationState
    data class Loading(val label: String) : ToolGenerationState
    data class Error(val message: String) : ToolGenerationState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val appContext: Context,
    private val repository: LocalProjectRepository,
    private val preferencesStore: UserPreferencesStore,
    private val coordinator: ProjectProcessingCoordinator,
    private val aiEngine: GeminiLearningEngine,
    private val exportEngine: ExportEngine,
    private val networkMonitor: NetworkMonitor = NetworkMonitor(appContext),
    private val voiceBridge: VoiceBridge = VoiceBridge(appContext),
    val currentUserId: String = "local_user"
) : ViewModel() {

    val settings: StateFlow<LocalAppSettings> = preferencesStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalAppSettings())

    val learnerStats: StateFlow<LearnerStats> = preferencesStore.learnerStatsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LearnerStats())

    val liveProgress: StateFlow<LiveJobProgress> = coordinator.liveProgress
    val notifications: StateFlow<List<InAppNotification>> = coordinator.notifications
    val bottleneckTelemetry: StateFlow<BottleneckTelemetry> = coordinator.bottleneck
    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val isSpeaking: StateFlow<Boolean> = voiceBridge.isSpeaking
    val isListening: StateFlow<Boolean> = voiceBridge.isListening

    private val _selectedZips = MutableStateFlow<List<SelectedZipItem>>(emptyList())
    val selectedZips: StateFlow<List<SelectedZipItem>> = _selectedZips.asStateFlow()

    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _tutorStreamingText = MutableStateFlow<String?>(null)
    val tutorStreamingText: StateFlow<String?> = _tutorStreamingText.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _exportReadyFile = MutableStateFlow<Pair<File, String>?>(null)
    val exportReadyFile: StateFlow<Pair<File, String>?> = _exportReadyFile.asStateFlow()

    private val _toolState = MutableStateFlow<ToolGenerationState>(ToolGenerationState.Idle)
    val toolState: StateFlow<ToolGenerationState> = _toolState.asStateFlow()

    val projectsState: StateFlow<DataState<List<LearningProject>>> =
        repository.observeProjects(currentUserId)
            .toSafeDataState("projects")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    val activeProject: StateFlow<LearningProject?> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(null)
            else repository.observeProject(currentUserId, pid).catch { e ->
                if (e is CancellationException) throw e
                Log.w(TAG, "observeProject error", e)
                emit(null)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val activeFiles: StateFlow<List<ProjectFileRecord>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeFiles(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeTranscripts: StateFlow<List<TranscriptSegment>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeTranscripts(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeScenes: StateFlow<List<SceneIndexItem>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeScenes(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeChapters: StateFlow<List<KnowledgeChapter>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeChapters(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeLessons: StateFlow<List<LearningLesson>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeLessons(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeFlashcards: StateFlow<List<FlashcardItem>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeFlashcards(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeQuizzes: StateFlow<List<QuizQuestionItem>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeQuizzes(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeTutorMessages: StateFlow<List<TutorMessage>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeTutorMessages(currentUserId, pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeExclusionAudits: StateFlow<List<ExclusionAuditRecord>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeExclusionAudit(pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeArtifacts: StateFlow<List<GeneratedArtifactItem>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeArtifacts(pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeStudyPlan: StateFlow<List<StudyPlanTask>> = _activeProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeStudyPlan(pid).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        viewModelScope.launch {
            val initialSettings = runCatching { preferencesStore.settingsFlow.first() }
                .getOrDefault(LocalAppSettings())
            val resumedId = coordinator.autoResumeInterruptedProjects(currentUserId, initialSettings)
            if (resumedId != null && _activeProjectId.value == null) {
                _activeProjectId.value = resumedId
            }
        }
        viewModelScope.launch {
            projectsState.collect { state ->
                if (state is DataState.Ready && state.value.isNotEmpty() && _activeProjectId.value == null) {
                    _activeProjectId.value = state.value.first().id
                }
            }
        }
        viewModelScope.launch {
            voiceBridge.voiceError.collect { err ->
                if (!err.isNullOrBlank()) {
                    _actionError.value = err
                    voiceBridge.clearError()
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.release()
        voiceBridge.release()
    }

    private fun <T> Flow<T>.toSafeDataState(label: String): Flow<DataState<T>> =
        this.map<T, DataState<T>> { DataState.Ready(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing $label", error)
                emit(DataState.Error(error.localizedMessage ?: "Failed to load $label"))
            }

    fun selectZipUris(uris: List<Uri>, onAutoStarted: ((String) -> Unit)? = null) {
        if (uris.isEmpty()) return
        val resolved = uris.mapNotNull { uri ->
            runCatching {
                var name = "archive.zip"
                var size = 0L
                appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
                SelectedZipItem(uri.toString(), name, size.coerceAtLeast(0L))
            }.getOrNull()
        }
        if (resolved.isEmpty()) return
        _selectedZips.value = (_selectedZips.value + resolved).distinctBy { it.uriString }

        if (settings.value.autoStartOnUpload && onAutoStarted != null) {
            startAnalysis(onAutoStarted)
        }
    }

    fun removeSelectedZip(uriString: String) {
        _selectedZips.value = _selectedZips.value.filterNot { it.uriString == uriString }
    }

    fun selectProject(projectId: String) {
        _activeProjectId.value = projectId
    }

    fun startAnalysis(onProjectStarted: (String) -> Unit) {
        val zips = _selectedZips.value
        if (zips.isEmpty()) return
        val defaultName = if (zips.size == 1) {
            zips.first().displayName.removeSuffix(".zip")
        } else {
            "${zips.first().displayName.removeSuffix(".zip")} (+${zips.size - 1})"
        }
        _selectedZips.value = emptyList()
        coordinator.startNewProject(
            userId = currentUserId,
            projectName = defaultName,
            zips = zips,
            settings = settings.value
        ) { pid ->
            _activeProjectId.value = pid
            onProjectStarted(pid)
        }
    }

    fun approveCleanerDecisions(projectId: String, decisions: Map<String, CleanerDecision>) {
        coordinator.submitCleanerDecisions(currentUserId, projectId, decisions, settings.value)
    }

    fun pauseActiveProject() {
        val pid = _activeProjectId.value ?: return
        coordinator.pauseProject(currentUserId, pid)
    }

    fun cancelActiveProject() {
        val pid = _activeProjectId.value ?: return
        coordinator.cancelProject(currentUserId, pid)
    }

    fun retryOrResumeActiveProject() {
        val pid = _activeProjectId.value ?: return
        val name = activeProject.value?.name ?: "Project"
        coordinator.retryFailedOrResume(currentUserId, pid, name, activeFiles.value, settings.value)
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.renameProject(currentUserId, projectId, newName).onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to rename project"
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProjectCompletely(appContext, currentUserId, projectId).onSuccess {
                if (_activeProjectId.value == projectId) _activeProjectId.value = null
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to delete project"
            }
        }
    }

    fun updateLessonMastery(lesson: LearningLesson, status: MasteryStatus) {
        val pid = _activeProjectId.value ?: return
        val nextDays = if (status == MasteryStatus.UNDERSTOOD) {
            when (lesson.reviewCount) {
                0L -> 1L
                1L -> 3L
                2L -> 7L
                else -> 14L
            }
        } else 0L
        val nextAt = System.currentTimeMillis() + nextDays * 86_400_000L
        viewModelScope.launch {
            repository.updateLessonMastery(
                currentUserId, pid, lesson.id, status, lesson.reviewCount + 1L, nextAt
            )
            if (status == MasteryStatus.UNDERSTOOD) {
                preferencesStore.recordLearningActivity(xpDelta = 15, lessonMasteredDelta = 1)
            }
        }
    }

    fun reviewFlashcard(card: FlashcardItem, remembered: Boolean) {
        val pid = _activeProjectId.value ?: return
        val newInterval = if (remembered) (card.intervalDays.coerceAtLeast(1L) * 2L).coerceAtMost(30L) else 1L
        val nextAt = System.currentTimeMillis() + newInterval * 86_400_000L
        viewModelScope.launch {
            repository.updateFlashcardReview(
                userId = currentUserId,
                projectId = pid,
                cardId = card.id,
                intervalDays = newInterval,
                correctCount = card.correctCount + if (remembered) 1L else 0L,
                incorrectCount = card.incorrectCount + if (remembered) 0L else 1L,
                nextReviewAtMs = nextAt
            )
            preferencesStore.recordLearningActivity(
                xpDelta = if (remembered) 10 else 3,
                cardReviewedDelta = 1
            )
        }
    }

    fun submitQuizAnswer(quiz: QuizQuestionItem, userAnswer: String) {
        val pid = _activeProjectId.value ?: return
        val trimmed = userAnswer.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val isCorrect = when (quiz.questionType) {
                QuestionType.MCQ.name, QuestionType.TRUE_FALSE.name, QuestionType.FILL_BLANK.name ->
                    trimmed.equals(quiz.correctAnswer.trim(), ignoreCase = true)
                else -> runCatching {
                    aiEngine.evaluateOpenAnswer(quiz.question, quiz.correctAnswer, trimmed).first
                }.getOrElse {
                    trimmed.contains(quiz.correctAnswer.trim(), ignoreCase = true)
                }
            }
            repository.submitQuizAnswer(currentUserId, pid, quiz.id, trimmed, isCorrect)
                .onSuccess {
                    preferencesStore.recordLearningActivity(
                        xpDelta = if (isCorrect) 20 else 5,
                        quizCorrectDelta = if (isCorrect) 1 else 0
                    )
                }
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun askTutor(question: String, difficulty: TutorDifficulty, askAllFiles: Boolean = false) {
        val pid = _activeProjectId.value ?: return
        val trimmed = question.trim()
        if (trimmed.isBlank()) return
        if (!isOnline.value) {
            _actionError.value = "অফলাইন মোডে আছেন — আপনার সেভ করা জ্ঞান বই, নোট, ফ্ল্যাশকার্ড ও কুইজ পড়তে পারবেন।"
            return
        }
        viewModelScope.launch {
            val weakTopics = activeQuizzes.value
                .filter { it.attempted && !it.answeredCorrectly }
                .map { it.topic }
                .distinct()

            val projectsMap = (projectsState.value as? DataState.Ready)?.value?.associateBy { it.id } ?: emptyMap()
            val snippets = withContext(Dispatchers.IO) {
                if (askAllFiles) {
                    FileIntelligenceEngine.retrieveRelevantSnippets(
                        query = trimmed,
                        projectsById = projectsMap,
                        transcripts = repository.getAllTranscriptsOnce(),
                        scenes = repository.getAllScenesOnce(),
                        chapters = repository.getAllChaptersOnce(),
                        files = activeFiles.value,
                        maxResults = 14
                    )
                } else {
                    FileIntelligenceEngine.retrieveRelevantSnippets(
                        query = trimmed,
                        projectsById = projectsMap,
                        transcripts = activeTranscripts.value,
                        scenes = activeScenes.value,
                        chapters = activeChapters.value,
                        files = activeFiles.value,
                        maxResults = 12
                    )
                }
            }

            val contextCorpus = buildString {
                activeProject.value?.let {
                    if (it.overview5MinBn.isNotBlank()) appendLine("5-Min Overview: ${it.overview5MinBn}")
                    if (it.knowledgeOverviewBn.isNotBlank()) appendLine("Overview: ${it.knowledgeOverviewBn}")
                }
                activeChapters.value.take(6).forEach { ch ->
                    appendLine("Chapter ${ch.title}: ${ch.explanationBn.take(1500)}")
                    if (ch.sourceReferences.isNotEmpty()) appendLine("Sources: ${ch.sourceReferences.joinToString(", ")}")
                }
            }
            val history = activeTutorMessages.value.map { it.role to it.text }
            repository.addTutorMessage(currentUserId, pid, "user", trimmed, emptyList(), difficulty)

            _tutorStreamingText.value = ""
            try {
                val reply = aiEngine.askPersonalTutorStream(
                    question = trimmed,
                    difficulty = difficulty,
                    learningSpeed = settings.value.learningSpeed,
                    weakTopics = weakTopics,
                    indexedSnippets = snippets,
                    projectContext = contextCorpus,
                    recentHistory = history,
                    onChunk = { partial -> _tutorStreamingText.value = partial }
                )
                _tutorStreamingText.value = null
                val refs = snippets.map { it.sourceRef }.distinct().take(5)
                    .ifEmpty { activeFiles.value.take(4).map { it.fileName } }
                repository.addTutorMessage(currentUserId, pid, "model", reply, refs, difficulty)
            } catch (e: CancellationException) {
                _tutorStreamingText.value = null
                throw e
            } catch (e: Exception) {
                _tutorStreamingText.value = null
                _actionError.value = e.localizedMessage ?: "Tutor failed to respond"
            }
        }
    }

    fun generateStudyPlan() {
        val proj = activeProject.value ?: return
        if (!isOnline.value) {
            _actionError.value = "স্টাডি প্ল্যান তৈরির জন্য ইন্টারনেট সংযোগ প্রয়োজন।"
            return
        }
        viewModelScope.launch {
            _toolState.value = ToolGenerationState.Loading("AI স্টাডি প্ল্যান তৈরি হচ্ছে...")
            val weakTopics = activeQuizzes.value
                .filter { it.attempted && !it.answeredCorrectly }
                .map { it.topic }
                .distinct()
            val corpus = buildCorpusSummary(proj)
            runCatching {
                val tasks = aiEngine.generateStudyPlan(proj.id, proj.name, weakTopics, corpus)
                repository.replaceStudyPlanTasks(proj.id, tasks)
            }.onSuccess {
                _toolState.value = ToolGenerationState.Idle
            }.onFailure { err ->
                _toolState.value = ToolGenerationState.Error(err.localizedMessage ?: "Study plan failed")
            }
        }
    }

    fun toggleStudyPlanTask(taskId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleStudyPlanTask(taskId, completed)
            if (completed) {
                preferencesStore.recordLearningActivity(xpDelta = 12)
            }
        }
    }

    fun generateAdvancedTool(type: ArtifactType) {
        val proj = activeProject.value ?: return
        if (!isOnline.value) {
            _actionError.value = "এই AI টুল চালাতে ইন্টারনেট সংযোগ প্রয়োজন।"
            return
        }
        viewModelScope.launch {
            val corpus = buildCorpusSummary(proj)
            if (corpus.isBlank()) {
                _actionError.value = "আগে প্রজেক্টের ফাইল বিশ্লেষণ সম্পূর্ণ হতে দিন।"
                return@launch
            }
            _toolState.value = ToolGenerationState.Loading(
                when (type) {
                    ArtifactType.PODCAST_SCRIPT -> "বাংলা অডিও পডকাস্ট তৈরি হচ্ছে..."
                    ArtifactType.MIND_MAP, ArtifactType.KNOWLEDGE_GRAPH -> "মাইন্ড ম্যাপ ও নলেজ গ্রাফ তৈরি হচ্ছে..."
                    ArtifactType.EXAM_PAPER -> "মডেল পরীক্ষার প্রশ্নপত্র তৈরি হচ্ছে..."
                    ArtifactType.AUTO_NOTES, ArtifactType.LANGUAGE_BRIDGE -> "AI নোটস ও শব্দকোষ তৈরি হচ্ছে..."
                    ArtifactType.PRACTICAL_TRAINER -> "হাতে-কলমে অনুশীলন গাইড তৈরি হচ্ছে..."
                    ArtifactType.INFOGRAPHIC_IMAGE -> "Gemini AI ইনফোগ্রাফিক আঁকছে (৩০-৬০ সেকেন্ড)..."
                }
            )

            runCatching {
                when (type) {
                    ArtifactType.INFOGRAPHIC_IMAGE -> {
                        val bmp = aiEngine.generateInfographicBitmap(proj.name, corpus.take(800))
                        val outDir = File(appContext.filesDir, "projects/${proj.id}/artifacts").apply { mkdirs() }
                        val outFile = File(outDir, "infographic_${System.currentTimeMillis()}.png")
                        withContext(Dispatchers.IO) {
                            FileOutputStream(outFile).use { fos ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                            }
                            bmp.recycle()
                        }
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = ArtifactType.INFOGRAPHIC_IMAGE.name,
                                title = "${proj.name} — Visual Infographic",
                                contentText = "Generated educational summary infographic for ${proj.name}",
                                imagePath = outFile.absolutePath,
                                sourceRefs = activeFiles.value.take(3).map { it.fileName }
                            )
                        )
                    }

                    ArtifactType.PODCAST_SCRIPT -> {
                        val txt = aiEngine.generateCoursePodcastScript(proj.name, corpus)
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = type.name,
                                title = "অডিও পডকাস্ট স্ক্রিপ্ট (বাংলা)",
                                contentText = txt,
                                sourceRefs = activeChapters.value.take(4).map { it.title }
                            )
                        )
                    }

                    ArtifactType.MIND_MAP, ArtifactType.KNOWLEDGE_GRAPH -> {
                        val txt = aiEngine.generateMindMapAndGraph(proj.name, corpus)
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = ArtifactType.MIND_MAP.name,
                                title = "মাইন্ড ম্যাপ ও নলেজ গ্রাফ",
                                contentText = txt,
                                sourceRefs = activeChapters.value.take(4).map { it.title }
                            )
                        )
                    }

                    ArtifactType.EXAM_PAPER -> {
                        val txt = aiEngine.generateExamPaper(proj.name, corpus)
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = type.name,
                                title = "মডেল পরীক্ষার প্রশ্নপত্র ও উত্তর",
                                contentText = txt,
                                sourceRefs = activeChapters.value.take(4).map { it.title }
                            )
                        )
                    }

                    ArtifactType.AUTO_NOTES, ArtifactType.LANGUAGE_BRIDGE -> {
                        val txt = aiEngine.generateNotesAndLanguageBridge(proj.name, corpus)
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = ArtifactType.AUTO_NOTES.name,
                                title = "AI নোটস ও বাংলা শব্দকোষ",
                                contentText = txt,
                                sourceRefs = activeFiles.value.take(4).map { it.fileName }
                            )
                        )
                    }

                    ArtifactType.PRACTICAL_TRAINER -> {
                        val txt = aiEngine.generatePracticalTrainer(proj.name, corpus)
                        repository.saveGeneratedArtifact(
                            GeneratedArtifactItem(
                                projectId = proj.id,
                                artifactType = type.name,
                                title = "ব্যবহারিক দক্ষতা ট্রেইনার",
                                contentText = txt,
                                sourceRefs = activeChapters.value.take(4).map { it.title }
                            )
                        )
                    }
                }
            }.onSuccess {
                _toolState.value = ToolGenerationState.Idle
            }.onFailure { err ->
                _toolState.value = ToolGenerationState.Error(err.localizedMessage ?: "টুল জেনারেশন ব্যর্থ হয়েছে")
            }
        }
    }

    fun clearToolState() {
        _toolState.value = ToolGenerationState.Idle
    }

    fun speakText(text: String) {
        val rate = when (settings.value.learningSpeed) {
            LearningSpeed.SLOW -> 0.85f
            LearningSpeed.NORMAL -> 1.0f
            LearningSpeed.FAST -> 1.2f
        }
        voiceBridge.speak(text, preferBengali = settings.value.language == AppLanguage.BN, rate = rate)
    }

    fun stopSpeaking() = voiceBridge.stopSpeaking()

    fun startVoiceInput(onRecognized: (String) -> Unit) {
        voiceBridge.startListening(
            preferBengali = settings.value.language == AppLanguage.BN,
            onResult = onRecognized
        )
    }

    fun stopVoiceInput() = voiceBridge.stopListening()

    private fun buildCorpusSummary(project: LearningProject): String = buildString {
        if (project.overview5MinBn.isNotBlank()) appendLine(project.overview5MinBn)
        if (project.knowledgeOverviewBn.isNotBlank()) appendLine(project.knowledgeOverviewBn)
        activeChapters.value.take(8).forEach { ch ->
            appendLine("## ${ch.title}\n${ch.explanationBn.take(1500)}")
        }
        if (isBlank()) {
            activeFiles.value.filter { it.extractedPreview.isNotBlank() }.take(8).forEach { f ->
                appendLine("### ${f.fileName}\n${f.extractedPreview.take(1200)}")
            }
        }
    }

    fun exportArtifact(type: ExportType) {
        val proj = activeProject.value ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                exportEngine.generateExport(
                    type = type,
                    project = proj,
                    files = activeFiles.value,
                    transcripts = activeTranscripts.value,
                    scenes = activeScenes.value,
                    chapters = activeChapters.value,
                    lessons = activeLessons.value,
                    flashcards = activeFlashcards.value,
                    quizzes = activeQuizzes.value,
                    exclusionAudits = activeExclusionAudits.value,
                    artifacts = activeArtifacts.value
                )
            }
            result.onSuccess { file ->
                _exportReadyFile.value = file to type.mimeType
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Export failed"
            }
        }
    }

    fun shareExportIntent(file: File, mimeType: String) = exportEngine.shareFileIntent(file, mimeType)

    fun clearExportReady() { _exportReadyFile.value = null }
    fun clearError() { _actionError.value = null }
    fun dismissNotification(id: String) = coordinator.dismissNotification(id)

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { preferencesStore.setLanguage(lang) }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { preferencesStore.setTheme(theme) }
    }

    fun setLearningSpeed(speed: LearningSpeed) {
        viewModelScope.launch { preferencesStore.setLearningSpeed(speed) }
    }

    fun setAutomationSettings(autoStartOnUpload: Boolean, autoRetryTransient: Boolean) {
        viewModelScope.launch {
            preferencesStore.updateAutomationSettings(autoStartOnUpload, autoRetryTransient)
        }
    }

    fun updateProcessingSettings(
        depth: Int,
        frameSec: Int,
        chunkSec: Int,
        notify: Boolean,
        batteryAware: Boolean = settings.value.batteryAwareThrottling
    ) {
        viewModelScope.launch {
            preferencesStore.updateProcessingSettings(depth, frameSec, chunkSec, notify, batteryAware)
        }
    }
}
