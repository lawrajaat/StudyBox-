package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.GeminiLearningEngine
import com.example.data.LocalAppSettings
import com.example.data.LocalProjectRepository
import com.example.data.UserPreferencesStore
import com.example.firebase.configureAppCheck
import com.example.processing.ExportEngine
import com.example.processing.ProjectProcessingCoordinator
import com.example.ui.MainViewModel
import com.example.ui.components.CupertinoBottomTabBar
import com.example.ui.components.CupertinoFloatingBanner
import com.example.ui.components.CupertinoTabItem
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LearningScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TutorScreen
import com.example.ui.theme.AiSuperLearningTheme
import com.example.ui.theme.cupertino

private enum class MainNavTab { HOME, LEARN, RESULTS, TUTOR }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val prefsStore = remember(applicationContext) { UserPreferencesStore(applicationContext) }
            val localSettings by prefsStore.settingsFlow.collectAsStateWithLifecycle(initialValue = LocalAppSettings())

            AiSuperLearningTheme(themePreference = localSettings.theme) {
                LearningWorkspace(prefsStore = prefsStore)
            }
        }
    }
}

@Composable
private fun LearningWorkspace(
    prefsStore: UserPreferencesStore
) {
    val context = LocalContext.current
    val cupertino = MaterialTheme.cupertino

    val viewModel: MainViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repo = LocalProjectRepository(app)
                val aiEngine = GeminiLearningEngine()
                val coordinator = ProjectProcessingCoordinator(app, repo, aiEngine)
                val exportEngine = ExportEngine(app)
                MainViewModel(
                    appContext = app,
                    repository = repo,
                    preferencesStore = prefsStore,
                    coordinator = coordinator,
                    aiEngine = aiEngine,
                    exportEngine = exportEngine
                )
            }
        }
    )

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val learnerStats by viewModel.learnerStats.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val selectedZips by viewModel.selectedZips.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    val activeFiles by viewModel.activeFiles.collectAsStateWithLifecycle()
    val activeTranscripts by viewModel.activeTranscripts.collectAsStateWithLifecycle()
    val activeScenes by viewModel.activeScenes.collectAsStateWithLifecycle()
    val activeChapters by viewModel.activeChapters.collectAsStateWithLifecycle()
    val activeLessons by viewModel.activeLessons.collectAsStateWithLifecycle()
    val activeFlashcards by viewModel.activeFlashcards.collectAsStateWithLifecycle()
    val activeQuizzes by viewModel.activeQuizzes.collectAsStateWithLifecycle()
    val activeTutorMessages by viewModel.activeTutorMessages.collectAsStateWithLifecycle()
    val activeExclusionAudits by viewModel.activeExclusionAudits.collectAsStateWithLifecycle()
    val activeArtifacts by viewModel.activeArtifacts.collectAsStateWithLifecycle()
    val activeStudyPlan by viewModel.activeStudyPlan.collectAsStateWithLifecycle()
    val bottleneckTelemetry by viewModel.bottleneckTelemetry.collectAsStateWithLifecycle()
    val toolState by viewModel.toolState.collectAsStateWithLifecycle()
    val tutorStreamingText by viewModel.tutorStreamingText.collectAsStateWithLifecycle()
    val liveProgress by viewModel.liveProgress.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val exportReadyFile by viewModel.exportReadyFile.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainNavTab.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(actionError) {
        val err = actionError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearError()
        }
    }

    LaunchedEffect(exportReadyFile) {
        val ready = exportReadyFile
        if (ready != null) {
            val (file, mime) = ready
            val shareIntent = viewModel.shareExportIntent(file, mime)
            context.startActivity(Intent.createChooser(shareIntent, file.name))
            viewModel.clearExportReady()
        }
    }

    if (showSettings) {
        SettingsScreen(
            settings = settings,
            onBack = { showSettings = false },
            onLanguageChange = viewModel::setLanguage,
            onThemeChange = viewModel::setTheme,
            onLearningSpeedChange = viewModel::setLearningSpeed,
            onAutomationChange = viewModel::setAutomationSettings,
            onProcessingSettingsChange = viewModel::updateProcessingSettings
        )
        return
    }

    val s = stringsFor(settings.language)
    val tabItems = listOf(
        CupertinoTabItem(MainNavTab.HOME, s.navHome, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
        CupertinoTabItem(MainNavTab.LEARN, s.navLearn, Icons.Rounded.School, Icons.Outlined.School, "nav_learn"),
        CupertinoTabItem(MainNavTab.RESULTS, s.navResults, Icons.Rounded.AutoStories, Icons.Outlined.AutoStories, "nav_results"),
        CupertinoTabItem(MainNavTab.TUTOR, s.navTutor, Icons.Rounded.SupportAgent, Icons.Outlined.SupportAgent, "nav_tutor")
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(cupertino.groupedBackground)
    ) {
        val useSidebar = maxWidth >= 600.dp

        Scaffold(
            containerColor = cupertino.groupedBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useSidebar) {
                    CupertinoBottomTabBar(
                        items = tabItems,
                        selected = currentTab,
                        onSelect = { currentTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useSidebar) {
                    CupertinoSidebar(
                        items = tabItems,
                        selected = currentTab,
                        onSelect = { currentTab = it }
                    )
                    VerticalDivider(
                        thickness = 0.5.dp,
                        color = cupertino.separator.copy(alpha = 0.65f)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MainNavTab.HOME -> HomeScreen(
                            language = settings.language,
                            autoStartOnUpload = settings.autoStartOnUpload,
                            isOnline = isOnline,
                            selectedZips = selectedZips,
                            projectsState = projectsState,
                            activeProject = activeProject,
                            activeFiles = activeFiles,
                            liveProgress = liveProgress,
                            onZipsPicked = { uris ->
                                viewModel.selectZipUris(uris) {
                                    currentTab = MainNavTab.RESULTS
                                }
                            },
                            onRemoveZip = viewModel::removeSelectedZip,
                            onStartAnalysis = {
                                viewModel.startAnalysis {
                                    currentTab = MainNavTab.RESULTS
                                }
                            },
                            onApproveCleaner = viewModel::approveCleanerDecisions,
                            onOpenProject = { pid ->
                                viewModel.selectProject(pid)
                                currentTab = MainNavTab.RESULTS
                            },
                            onRenameProject = viewModel::renameProject,
                            onDeleteProject = viewModel::deleteProject,
                            onOpenSettings = { showSettings = true }
                        )

                        MainNavTab.LEARN -> LearningScreen(
                            language = settings.language,
                            learningSpeed = settings.learningSpeed,
                            learnerStats = learnerStats,
                            project = activeProject,
                            lessons = activeLessons,
                            flashcards = activeFlashcards,
                            quizzes = activeQuizzes,
                            studyPlan = activeStudyPlan,
                            artifacts = activeArtifacts,
                            toolState = toolState,
                            isSpeaking = isSpeaking,
                            onSetLearningSpeed = viewModel::setLearningSpeed,
                            onUpdateLessonMastery = viewModel::updateLessonMastery,
                            onReviewFlashcard = viewModel::reviewFlashcard,
                            onSubmitQuizAnswer = viewModel::submitQuizAnswer,
                            onGenerateStudyPlan = viewModel::generateStudyPlan,
                            onToggleStudyPlanTask = viewModel::toggleStudyPlanTask,
                            onGenerateTool = viewModel::generateAdvancedTool,
                            onSpeakText = viewModel::speakText,
                            onStopSpeaking = viewModel::stopSpeaking
                        )

                        MainNavTab.RESULTS -> ResultsScreen(
                            language = settings.language,
                            project = activeProject,
                            files = activeFiles,
                            transcripts = activeTranscripts,
                            scenes = activeScenes,
                            chapters = activeChapters,
                            exclusionAudits = activeExclusionAudits,
                            bottleneck = bottleneckTelemetry,
                            liveProgress = liveProgress,
                            onApproveCleaner = viewModel::approveCleanerDecisions,
                            onPause = viewModel::pauseActiveProject,
                            onResumeOrRetry = viewModel::retryOrResumeActiveProject,
                            onCancel = viewModel::cancelActiveProject,
                            onExport = viewModel::exportArtifact
                        )

                        MainNavTab.TUTOR -> TutorScreen(
                            language = settings.language,
                            project = activeProject,
                            messages = activeTutorMessages,
                            streamingText = tutorStreamingText,
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            onAskTutor = viewModel::askTutor,
                            onStartVoiceInput = viewModel::startVoiceInput,
                            onStopVoiceInput = viewModel::stopVoiceInput,
                            onSpeakText = viewModel::speakText,
                            onStopSpeaking = viewModel::stopSpeaking
                        )
                    }

                    val topNotif = notifications.firstOrNull()
                    Box(modifier = Modifier.align(Alignment.TopCenter)) {
                        CupertinoFloatingBanner(
                            visible = topNotif != null,
                            title = topNotif?.title.orEmpty(),
                            message = topNotif?.message.orEmpty(),
                            isError = topNotif?.isError == true,
                            onDismiss = { topNotif?.let { viewModel.dismissNotification(it.id) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> CupertinoSidebar(
    items: List<CupertinoTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    Surface(
        color = cupertino.cardSurface,
        modifier = Modifier
            .width(196.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.forEach { item ->
                val isSelected = item.id == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) cupertino.systemBlueSoft else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onSelect(item.id) }
                        .padding(horizontal = 12.dp)
                        .testTag(item.testTag),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isSelected) item.activeIcon else item.inactiveIcon,
                        contentDescription = item.label,
                        tint = if (isSelected) cupertino.systemBlue else cupertino.labelSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) cupertino.systemBlue else cupertino.labelPrimary
                    )
                }
            }
        }
    }
}
