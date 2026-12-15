package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Checkbox
import com.example.model.AppLanguage
import com.example.model.ArtifactType
import com.example.model.FlashcardItem
import com.example.model.GeneratedArtifactItem
import com.example.model.LearnerStats
import com.example.model.LearningLesson
import com.example.model.LearningMode
import com.example.model.LearningProject
import com.example.model.LearningSpeed
import com.example.model.MasteryStatus
import com.example.model.QuestionType
import com.example.model.QuizQuestionItem
import com.example.model.StudyPlanTask
import com.example.ui.ToolGenerationState
import com.example.ui.components.AdvancedToolsSheet
import com.example.ui.components.CupertinoHairlineDivider
import com.example.ui.components.CupertinoIconBadge
import com.example.ui.components.CupertinoPrimaryButton
import com.example.ui.components.CupertinoSegmentedControl
import com.example.ui.components.CupertinoTintedButton
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.cupertino

private enum class LearningTab { TEACH_FAST, MEMORY, QUIZ, REVISION }

@Composable
fun LearningScreen(
    language: AppLanguage,
    learningSpeed: LearningSpeed,
    learnerStats: LearnerStats,
    project: LearningProject?,
    lessons: List<LearningLesson>,
    flashcards: List<FlashcardItem>,
    quizzes: List<QuizQuestionItem>,
    studyPlan: List<StudyPlanTask>,
    artifacts: List<GeneratedArtifactItem>,
    toolState: ToolGenerationState,
    isSpeaking: Boolean,
    onSetLearningSpeed: (LearningSpeed) -> Unit,
    onUpdateLessonMastery: (LearningLesson, MasteryStatus) -> Unit,
    onReviewFlashcard: (FlashcardItem, Boolean) -> Unit,
    onSubmitQuizAnswer: (QuizQuestionItem, String) -> Unit,
    onGenerateStudyPlan: () -> Unit,
    onToggleStudyPlanTask: (String, Boolean) -> Unit,
    onGenerateTool: (ArtifactType) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit
) {
    val s = stringsFor(language)
    val cupertino = MaterialTheme.cupertino
    if (project == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cupertino.groupedBackground)
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = s.noDataNotice,
                style = MaterialTheme.typography.bodyLarge,
                color = cupertino.labelSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    var activeTab by remember { mutableStateOf(LearningTab.TEACH_FAST) }
    var selectedMode by remember { mutableStateOf<LearningMode?>(null) }
    var showToolsSheet by remember { mutableStateOf(false) }

    val completedLessons = lessons.count { it.masteryStatus == MasteryStatus.UNDERSTOOD.name }
    val difficultLessons = lessons.filter { it.masteryStatus == MasteryStatus.DIFFICULT.name }
    val attemptedQuizzes = quizzes.filter { it.attempted }
    val correctQuizzes = attemptedQuizzes.count { it.answeredCorrectly }
    val weakTopics = attemptedQuizzes.filter { !it.answeredCorrectly }.map { it.topic }.distinct()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cupertino.groupedBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // iOS Inset Summary Header + Learning Speed + AI Tools CTA
            Surface(
                color = cupertino.cardSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${project.name} • সম্পন্ন: $completedLessons/${lessons.size}",
                                style = MaterialTheme.typography.titleMedium,
                                color = cupertino.labelPrimary
                            )
                            Text(
                                text = "XP ${learnerStats.totalXp} • স্ট্রিক ${learnerStats.streakDays} দিন",
                                style = MaterialTheme.typography.labelMedium,
                                color = cupertino.systemGreen
                            )
                        }
                        Surface(
                            onClick = { showToolsSheet = true },
                            color = cupertino.systemBlueSoft,
                            shape = CircleShape,
                            modifier = Modifier.testTag("open_ai_tools_button")
                        ) {
                            Text(
                                text = if (language == AppLanguage.BN) "AI টুলস" else "AI Tools",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = cupertino.systemBlue,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LearningSpeed.entries.forEach { sp ->
                            val selected = learningSpeed == sp
                            Surface(
                                onClick = { onSetLearningSpeed(sp) },
                                color = if (selected) cupertino.systemBlue else cupertino.groupedBackground,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = if (language == AppLanguage.BN) sp.labelBn else sp.labelEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) androidx.compose.ui.graphics.Color.White else cupertino.labelSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (attemptedQuizzes.isNotEmpty()) {
                        Text(
                            text = "${s.scoreLabel}: $correctQuizzes/${attemptedQuizzes.size} (${(correctQuizzes * 100) / attemptedQuizzes.size}%)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.systemBlue
                        )
                    }
                    if (weakTopics.isNotEmpty()) {
                        Text(
                            text = "${s.weakTopics}: ${weakTopics.joinToString(", ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.systemRed
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            CupertinoSegmentedControl(
                options = listOf(
                    LearningTab.TEACH_FAST to s.teachMeFast,
                    LearningTab.MEMORY to s.memoryTraining,
                    LearningTab.QUIZ to s.quizzes,
                    LearningTab.REVISION to s.revision
                ),
                selected = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "learning_tab"
            )

            Spacer(Modifier.height(12.dp))

            when (activeTab) {
                LearningTab.TEACH_FAST -> {
                    val filtered = if (selectedMode == null) lessons else lessons.filter { it.mode == selectedMode?.name }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ModePill("সব", selectedMode == null) { selectedMode = null }
                                LearningMode.entries.forEach { mode ->
                                    ModePill(mode.name, selectedMode == mode) { selectedMode = mode }
                                }
                            }
                        }
                        if (filtered.isEmpty()) {
                            item {
                                Text(
                                    text = "এখনো কোনো পাঠ তৈরি হয়নি।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.labelSecondary
                                )
                            }
                        } else {
                            items(filtered, key = { it.id }) { lesson ->
                                LessonCard(
                                    lesson = lesson,
                                    understoodLabel = s.understoodBtn,
                                    difficultLabel = s.difficultBtn,
                                    onUnderstood = { onUpdateLessonMastery(lesson, MasteryStatus.UNDERSTOOD) },
                                    onDifficult = { onUpdateLessonMastery(lesson, MasteryStatus.DIFFICULT) }
                                )
                            }
                        }
                    }
                }

                LearningTab.MEMORY -> {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (flashcards.isNotEmpty()) {
                            item {
                                Text(
                                    text = "ACTIVE RECALL FLASHCARDS",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cupertino.labelSecondary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                            items(flashcards, key = { it.id }) { card ->
                                FlashcardView(
                                    card = card,
                                    flipLabel = s.flipCard,
                                    knewLabel = s.knewIt,
                                    againLabel = s.reviewAgain,
                                    onReviewed = { ok -> onReviewFlashcard(card, ok) }
                                )
                            }
                        }
                        if (lessons.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "FEYNMAN, MNEMONIC, STORY & MEMORY PALACE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cupertino.labelSecondary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                            items(lessons, key = { "mem_${it.id}" }) { lesson ->
                                Surface(
                                    color = cupertino.cardSurface,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CupertinoIconBadge(
                                                icon = Icons.Rounded.Psychology,
                                                backgroundColor = cupertino.systemIndigo
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = lesson.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = cupertino.labelPrimary
                                            )
                                        }
                                        if (lesson.mnemonic.isNotBlank()) {
                                            Text("Mnemonic: ${lesson.mnemonic}", style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (lesson.feynmanPrompt.isNotBlank()) {
                                            Text("Feynman কৌশল: ${lesson.feynmanPrompt}", style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (lesson.storyHook.isNotBlank()) {
                                            Text("গল্পের সূত্র: ${lesson.storyHook}", style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (lesson.memoryPalaceCue.isNotBlank()) {
                                            Text("Memory Palace: ${lesson.memoryPalaceCue}", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LearningTab.QUIZ -> {
                    val drafts = remember { mutableStateMapOf<String, String>() }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (quizzes.isEmpty()) {
                            item {
                                Text(
                                    text = "এখনো কোনো কুইজ তৈরি হয়নি।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.labelSecondary
                                )
                            }
                        } else {
                            items(quizzes, key = { it.id }) { quiz ->
                                QuizCard(
                                    quiz = quiz,
                                    draftAnswer = drafts[quiz.id] ?: quiz.userAnswer,
                                    submitLabel = s.submitAnswer,
                                    onAnswerChanged = { drafts[quiz.id] = it },
                                    onSubmit = { onSubmitQuizAnswer(quiz, drafts[quiz.id] ?: "") }
                                )
                            }
                        }
                    }
                }

                LearningTab.REVISION -> {
                    val wrongQuizzes = quizzes.filter { it.attempted && !it.answeredCorrectly }
                    val now = System.currentTimeMillis()
                    val dueCards = flashcards.filter { it.nextReviewAtMs <= now || it.incorrectCount > it.correctCount }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(16.dp)) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (language == AppLanguage.BN) "AI স্টাডি প্ল্যানার" else "AI Study Planner",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cupertino.labelPrimary
                                        )
                                        CupertinoTintedButton(onClick = onGenerateStudyPlan) {
                                            Text(
                                                text = if (studyPlan.isEmpty()) "প্ল্যান তৈরি" else "আপডেট",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                        }
                                    }
                                    if (studyPlan.isEmpty()) {
                                        Text(
                                            text = "দুর্বল টপিক অনুযায়ী দৈনিক পড়ার রুটিন তৈরি করতে 'প্ল্যান তৈরি' চাপুন।",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cupertino.labelSecondary
                                        )
                                    } else {
                                        studyPlan.forEach { task ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onToggleStudyPlanTask(task.id, !task.completed) },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = task.completed,
                                                    onCheckedChange = { onToggleStudyPlanTask(task.id, it) }
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "দিন ${task.dayNumber}: ${task.titleBn}",
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = cupertino.labelPrimary
                                                    )
                                                    Text(
                                                        text = "${task.focusTopic} • ${task.estimatedMinutes} মিনিট",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = cupertino.labelSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = "দুর্বল ও রিভিশনযোগ্য বিষয়",
                                style = MaterialTheme.typography.titleMedium,
                                color = cupertino.labelPrimary
                            )
                        }
                        if (difficultLessons.isEmpty() && wrongQuizzes.isEmpty() && dueCards.isEmpty()) {
                            item {
                                Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(14.dp)) {
                                    Text(
                                        text = "এখন কোনো জরুরি রিভিশন বাকি নেই। পাঠ বা কুইজ অনুশীলন চালিয়ে যান।",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cupertino.labelSecondary,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                        items(difficultLessons, key = { "rev_l_${it.id}" }) { l ->
                            LessonCard(
                                lesson = l,
                                understoodLabel = s.understoodBtn,
                                difficultLabel = s.difficultBtn,
                                onUnderstood = { onUpdateLessonMastery(l, MasteryStatus.UNDERSTOOD) },
                                onDifficult = { onUpdateLessonMastery(l, MasteryStatus.DIFFICULT) }
                            )
                        }
                        items(dueCards, key = { "rev_c_${it.id}" }) { card ->
                            FlashcardView(
                                card = card,
                                flipLabel = s.flipCard,
                                knewLabel = s.knewIt,
                                againLabel = s.reviewAgain,
                                onReviewed = { ok -> onReviewFlashcard(card, ok) }
                            )
                        }
                        items(wrongQuizzes, key = { "rev_q_${it.id}" }) { q ->
                            Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(14.dp)) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "ভুল উত্তর পুনরায় দেখুন • ${q.topic}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cupertino.systemRed
                                    )
                                    Text(q.question, style = MaterialTheme.typography.titleMedium)
                                    Text("সঠিক উত্তর: ${q.correctAnswer}", color = cupertino.systemGreen)
                                    if (q.explanationBn.isNotBlank()) {
                                        Text(q.explanationBn, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showToolsSheet) {
        AdvancedToolsSheet(
            language = language,
            artifacts = artifacts,
            toolState = toolState,
            isSpeaking = isSpeaking,
            onGenerateTool = onGenerateTool,
            onSpeakText = onSpeakText,
            onStopSpeaking = onStopSpeaking,
            onDismiss = { showToolsSheet = false }
        )
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    val cupertino = MaterialTheme.cupertino
    Surface(
        onClick = onClick,
        color = if (selected) cupertino.systemBlue else cupertino.cardSurface,
        shape = CircleShape,
        modifier = Modifier.defaultMinSize(minHeight = 36.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) androidx.compose.ui.graphics.Color.White else cupertino.labelSecondary
            )
        }
    }
}

@Composable
private fun LessonCard(
    lesson: LearningLesson,
    understoodLabel: String,
    difficultLabel: String,
    onUnderstood: () -> Unit,
    onDifficult: () -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    var showCheckAnswer by remember { mutableStateOf(false) }

    Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = cupertino.systemBlueSoft, shape = CircleShape) {
                    Text(
                        text = "অগ্রাধিকার ${lesson.priority} • ${lesson.mode}",
                        style = MaterialTheme.typography.labelMedium,
                        color = cupertino.systemBlue,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = lesson.masteryStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = cupertino.labelSecondary
                )
            }
            Text(lesson.title, style = MaterialTheme.typography.titleMedium, color = cupertino.labelPrimary)
            Text(lesson.explanationBn, style = MaterialTheme.typography.bodyLarge, color = cupertino.labelPrimary)
            if (lesson.practicalExample.isNotBlank()) {
                Surface(color = cupertino.groupedBackground, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = "উদাহরণ: ${lesson.practicalExample}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cupertino.labelPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            if (lesson.essentialFacts.isNotEmpty()) {
                Text(
                    text = "মূল তথ্য:\n• ${lesson.essentialFacts.joinToString("\n• ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cupertino.labelPrimary
                )
            }
            if (lesson.checkQuestion.isNotBlank()) {
                Text(
                    text = "ছোট প্রশ্ন: ${lesson.checkQuestion}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cupertino.labelSecondary
                )
                TextButton(onClick = { showCheckAnswer = !showCheckAnswer }) {
                    Text(
                        text = if (showCheckAnswer) "উত্তর লুকান" else "উত্তর দেখুন",
                        color = cupertino.systemBlue
                    )
                }
                if (showCheckAnswer) {
                    Text("উত্তর: ${lesson.checkAnswer}", color = cupertino.systemGreen)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CupertinoTintedButton(
                    onClick = onUnderstood,
                    tint = cupertino.systemGreen,
                    backgroundColor = cupertino.systemGreenSoft,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(understoodLabel, fontWeight = FontWeight.SemiBold)
                }
                CupertinoTintedButton(
                    onClick = onDifficult,
                    tint = cupertino.systemOrange,
                    backgroundColor = cupertino.systemOrangeSoft,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Flag, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(difficultLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FlashcardView(
    card: FlashcardItem,
    flipLabel: String,
    knewLabel: String,
    againLabel: String,
    onReviewed: (Boolean) -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    val haptic = LocalHapticFeedback.current
    var flipped by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (flipped) 1.01f else 1f,
        animationSpec = spring(),
        label = "flashScale"
    )

    Surface(
        color = cupertino.cardSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                flipped = !flipped
            }
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(card.topic, style = MaterialTheme.typography.labelMedium, color = cupertino.systemBlue)
                Text("✓${card.correctCount} ✗${card.incorrectCount}", style = MaterialTheme.typography.labelMedium, color = cupertino.labelSecondary)
            }
            Text(
                text = if (!flipped) card.front else card.backBn,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (flipped) FontWeight.Medium else FontWeight.SemiBold),
                color = if (flipped) cupertino.systemBlue else cupertino.labelPrimary
            )
            if (flipped && card.sourceRef.isNotBlank()) {
                Text("উৎস: ${card.sourceRef}", style = MaterialTheme.typography.labelMedium, color = cupertino.labelSecondary)
            }
            CupertinoHairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    flipped = !flipped
                }) {
                    Icon(Icons.Rounded.Flip, null, tint = cupertino.systemBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(flipLabel, color = cupertino.systemBlue)
                }
                Spacer(Modifier.weight(1f))
                CupertinoTintedButton(
                    onClick = { onReviewed(false) },
                    tint = cupertino.systemOrange,
                    backgroundColor = cupertino.systemOrangeSoft
                ) {
                    Text(againLabel, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                }
                CupertinoTintedButton(
                    onClick = { onReviewed(true) },
                    tint = cupertino.systemGreen,
                    backgroundColor = cupertino.systemGreenSoft
                ) {
                    Text(knewLabel, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}

@Composable
private fun QuizCard(
    quiz: QuizQuestionItem,
    draftAnswer: String,
    submitLabel: String,
    onAnswerChanged: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "${quiz.questionType} • ${quiz.topic}",
                style = MaterialTheme.typography.labelMedium,
                color = cupertino.systemBlue
            )
            Text(quiz.question, style = MaterialTheme.typography.titleMedium, color = cupertino.labelPrimary)

            if (quiz.questionType in listOf(QuestionType.MCQ.name, QuestionType.TRUE_FALSE.name) &&
                quiz.options.isNotEmpty()
            ) {
                Surface(
                    color = cupertino.groupedBackground,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        quiz.options.forEachIndexed { idx, opt ->
                            val selected = draftAnswer == opt
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(enabled = !quiz.attempted) { onAnswerChanged(opt) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) cupertino.systemBlue else cupertino.labelSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(opt, style = MaterialTheme.typography.bodyMedium, color = cupertino.labelPrimary)
                            }
                            if (idx < quiz.options.lastIndex) {
                                CupertinoHairlineDivider(startIndent = 42.dp)
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = draftAnswer,
                    onValueChange = { if (!quiz.attempted) onAnswerChanged(it) },
                    enabled = !quiz.attempted,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("আপনার উত্তর লিখুন...") }
                )
            }

            if (!quiz.attempted) {
                CupertinoPrimaryButton(
                    onClick = onSubmit,
                    enabled = draftAnswer.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = submitLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
            } else {
                Surface(
                    color = if (quiz.answeredCorrectly) cupertino.systemGreenSoft else cupertino.systemRedSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (quiz.answeredCorrectly) "সঠিক উত্তর!" else "সঠিক নয় • সঠিক উত্তর: ${quiz.correctAnswer}",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (quiz.answeredCorrectly) cupertino.systemGreen else cupertino.systemRed
                        )
                        if (quiz.explanationBn.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(quiz.explanationBn, style = MaterialTheme.typography.bodyMedium, color = cupertino.labelPrimary)
                        }
                    }
                }
            }
        }
    }
}
