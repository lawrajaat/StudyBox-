package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppLanguage
import com.example.model.BottleneckTelemetry
import com.example.model.CleanerDecision
import com.example.model.ExclusionAuditRecord
import com.example.model.KnowledgeChapter
import com.example.model.LearningProject
import com.example.model.ProjectFileRecord
import com.example.model.ProjectStatus
import com.example.model.SceneIndexItem
import com.example.model.TranscriptSegment
import com.example.model.safeEnumValueOf
import com.example.processing.ExportType
import com.example.processing.LiveJobProgress
import com.example.processing.formatTimeMs
import com.example.ui.components.CupertinoGroupedSection
import com.example.ui.components.CupertinoHairlineDivider
import com.example.ui.components.CupertinoIconBadge
import com.example.ui.components.CupertinoSearchBar
import com.example.ui.components.CupertinoSectionRow
import com.example.ui.components.CupertinoTintedButton
import com.example.ui.components.SmartCleanerApprovalSheet
import com.example.ui.i18n.statusDisplayLabel
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.cupertino

private enum class ResultsSubTab { LEARN, TRANSCRIPT, SCENES, FILES, EXPORT }

@Composable
fun ResultsScreen(
    language: AppLanguage,
    project: LearningProject?,
    files: List<ProjectFileRecord>,
    transcripts: List<TranscriptSegment>,
    scenes: List<SceneIndexItem>,
    chapters: List<KnowledgeChapter>,
    exclusionAudits: List<ExclusionAuditRecord>,
    bottleneck: BottleneckTelemetry,
    liveProgress: LiveJobProgress,
    onApproveCleaner: (String, Map<String, CleanerDecision>) -> Unit,
    onPause: () -> Unit,
    onResumeOrRetry: () -> Unit,
    onCancel: () -> Unit,
    onExport: (ExportType) -> Unit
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

    var selectedTab by remember { mutableStateOf(ResultsSubTab.LEARN) }
    var searchQuery by remember { mutableStateOf("") }
    var showCleanerModal by remember { mutableStateOf(false) }
    val status = safeEnumValueOf(project.status, ProjectStatus.CREATED)
    val isActive = liveProgress.isRunning && liveProgress.activeProjectId == project.id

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
            // iOS Project Header + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.headlineLarge,
                        color = cupertino.labelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusDisplayLabel(status, language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cupertino.systemBlue
                    )
                }
                Spacer(Modifier.width(8.dp))
                val (badgeBg, badgeFg, badgeText) = when (status) {
                    ProjectStatus.FULL_ANALYSIS_COMPLETE -> Triple(cupertino.systemGreenSoft, cupertino.systemGreen, s.fullCompleteBadge)
                    ProjectStatus.PARTIAL_ANALYSIS -> Triple(cupertino.systemOrangeSoft, cupertino.systemOrange, s.partialBadge)
                    ProjectStatus.FAILED -> Triple(cupertino.systemRedSoft, cupertino.systemRed, status.name)
                    else -> Triple(cupertino.systemBlueSoft, cupertino.systemBlue, statusDisplayLabel(status, language))
                }
                Surface(color = badgeBg, shape = CircleShape) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (isActive) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = cupertino.systemBlue,
                    trackColor = cupertino.secondaryFill,
                    strokeCap = StrokeCap.Round
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CupertinoTintedButton(onClick = onPause) {
                        Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.pause, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    CupertinoTintedButton(
                        onClick = onCancel,
                        tint = cupertino.systemRed,
                        backgroundColor = cupertino.systemRedSoft
                    ) {
                        Icon(Icons.Rounded.Cancel, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.cancel, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            } else if (status == ProjectStatus.AWAITING_CLEANER_APPROVAL) {
                Spacer(Modifier.height(10.dp))
                CupertinoTintedButton(
                    onClick = { showCleanerModal = true },
                    tint = cupertino.systemOrange,
                    backgroundColor = cupertino.systemOrangeSoft
                ) {
                    Text(
                        text = if (language == AppLanguage.BN) {
                            "স্মার্ট ZIP ক্লিনার রিভিউ করুন"
                        } else {
                            "Review Smart ZIP Cleaner Suggestions"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            } else if (status in listOf(ProjectStatus.PAUSED, ProjectStatus.PARTIAL_ANALYSIS, ProjectStatus.FAILED) ||
                project.failedFiles > 0L
            ) {
                Spacer(Modifier.height(10.dp))
                CupertinoTintedButton(onClick = onResumeOrRetry) {
                    Icon(
                        imageVector = if (status == ProjectStatus.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (status == ProjectStatus.PAUSED) s.resume else s.retryFailed,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // iOS Search Bar
            CupertinoSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = s.searchPlaceholder,
                modifier = Modifier.testTag("results_search_input")
            )

            Spacer(Modifier.height(10.dp))

            // iOS Pill Strip Sub-navigation
            Surface(
                color = cupertino.secondaryFill.copy(alpha = 0.78f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        ResultsSubTab.LEARN to s.knowledgeBook,
                        ResultsSubTab.TRANSCRIPT to s.transcript,
                        ResultsSubTab.SCENES to s.scenes,
                        ResultsSubTab.FILES to s.files,
                        ResultsSubTab.EXPORT to s.exports
                    ).forEach { (tab, label) ->
                        val selected = selectedTab == tab
                        Surface(
                            color = if (selected) {
                                if (cupertino.isDark) cupertino.tertiaryFill else cupertino.cardSurface
                            } else {
                                androidx.compose.ui.graphics.Color.Transparent
                            },
                            shape = RoundedCornerShape(9.dp),
                            shadowElevation = if (selected && !cupertino.isDark) 2.dp else 0.dp,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { selectedTab = tab }
                                .testTag("results_tab_${tab.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) cupertino.labelPrimary else cupertino.labelSecondary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            val q = searchQuery.trim().lowercase()

            when (selectedTab) {
                ResultsSubTab.LEARN -> {
                    val filteredChapters = if (q.isBlank()) chapters else chapters.filter {
                        it.title.lowercase().contains(q) ||
                            it.explanationBn.lowercase().contains(q) ||
                            it.keyFacts.any { f -> f.lowercase().contains(q) }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (project.overview5MinBn.isNotBlank()) {
                            item {
                                Surface(
                                    color = cupertino.systemBlueSoft,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(
                                            text = if (project.status != ProjectStatus.FULL_ANALYSIS_COMPLETE.name) {
                                                "৫-মিনিটের দ্রুত ওভারভিউ (Preliminary Preview)"
                                            } else {
                                                "৫-মিনিটের দ্রুত ওভারভিউ"
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cupertino.systemBlue
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = project.overview5MinBn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cupertino.labelPrimary
                                        )
                                    }
                                }
                            }
                        }
                        if (project.knowledgeOverviewBn.isNotBlank()) {
                            item {
                                Surface(
                                    color = cupertino.cardSurface,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(
                                            text = "সামগ্রিক সারসংক্ষেপ",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cupertino.systemBlue
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = project.knowledgeOverviewBn,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = cupertino.labelPrimary
                                        )
                                    }
                                }
                            }
                        }
                        if (filteredChapters.isEmpty()) {
                            item {
                                Text(
                                    text = "জ্ঞান বইয়ের অধ্যায় এখনো তৈরি হয়নি বা অনুসন্ধানে মেলেনি।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.labelSecondary,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            items(filteredChapters, key = { it.id }) { ch ->
                                KnowledgeChapterCard(ch)
                            }
                        }
                        if (project.finalSummaryBn.isNotBlank()) {
                            item {
                                Surface(
                                    color = cupertino.cardSurface,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(
                                            text = "চূড়ান্ত সারসংক্ষেপ",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cupertino.systemGreen
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = project.finalSummaryBn,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = cupertino.labelPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                ResultsSubTab.TRANSCRIPT -> {
                    val filtered = if (q.isBlank()) transcripts else transcripts.filter {
                        it.textOriginal.lowercase().contains(q) ||
                            it.textBengali.lowercase().contains(q) ||
                            it.fileName.lowercase().contains(q) ||
                            it.topicHeading.lowercase().contains(q)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (filtered.isEmpty()) {
                            item {
                                Text(
                                    text = "কোনো ট্রান্সক্রিপ্ট পাওয়া যায়নি।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.labelSecondary
                                )
                            }
                        } else {
                            items(filtered, key = { it.id }) { seg ->
                                Surface(
                                    color = cupertino.cardSurface,
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(15.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${formatTimeMs(seg.startMs)} - ${formatTimeMs(seg.endMs)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cupertino.systemBlue
                                            )
                                            Text(
                                                text = seg.fileName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cupertino.labelSecondary
                                            )
                                        }
                                        if (seg.topicHeading.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(seg.topicHeading, style = MaterialTheme.typography.titleMedium)
                                        }
                                        if (seg.speaker.isNotBlank()) {
                                            Text(
                                                text = "বক্তা: ${seg.speaker}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = cupertino.labelSecondary
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        if (!seg.available) {
                                            Text(
                                                text = "[এই অংশের ট্রান্সক্রিপ্ট অনুপলব্ধ] ${seg.textOriginal}",
                                                color = cupertino.systemRed,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        } else {
                                            if (seg.textOriginal.isNotBlank()) {
                                                Text(
                                                    text = seg.textOriginal,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = cupertino.labelPrimary
                                                )
                                            }
                                            if (seg.textBengali.isNotBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    text = "বাংলা: ${seg.textBengali}",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = cupertino.systemBlue
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ResultsSubTab.SCENES -> {
                    val filtered = if (q.isBlank()) scenes else scenes.filter {
                        it.title.lowercase().contains(q) ||
                            it.visualDescription.lowercase().contains(q) ||
                            it.onScreenText.lowercase().contains(q) ||
                            it.fileName.lowercase().contains(q)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { sc ->
                            Surface(
                                color = cupertino.cardSurface,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(15.dp)) {
                                    Text(
                                        text = "[${formatTimeMs(sc.startMs)} - ${formatTimeMs(sc.endMs)}] ${sc.title}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cupertino.systemBlue
                                    )
                                    Text(
                                        text = sc.fileName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cupertino.labelSecondary
                                    )
                                    if (sc.visualDescription.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text("দৃশ্য: ${sc.visualDescription}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (sc.onScreenText.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text("স্ক্রিন লেখা: ${sc.onScreenText}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (sc.spokenExplanation.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text("আলোচনা: ${sc.spokenExplanation}", style = MaterialTheme.typography.bodyLarge)
                                    }
                                    if (sc.keyPoints.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "মূল পয়েন্ট: ${sc.keyPoints.joinToString(" • ")}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cupertino.labelSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                ResultsSubTab.FILES -> {
                    val filtered = if (q.isBlank()) files else files.filter {
                        it.relativePath.lowercase().contains(q) ||
                            it.fileCategory.lowercase().contains(q) ||
                            it.errorReason.lowercase().contains(q)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { CoverageReportCard(project, bottleneck, s.coverageReport) }
                        if (exclusionAudits.isNotEmpty()) {
                            item {
                                CupertinoGroupedSection(header = "Exclusion Audit (${exclusionAudits.size})") {
                                    exclusionAudits.forEachIndexed { idx, aud ->
                                        CupertinoSectionRow(
                                            title = aud.fileName,
                                            subtitle = "${aud.reason} • ${formatFileSize(aud.sizeBytes)}",
                                            valueText = "Excluded"
                                        )
                                        if (idx < exclusionAudits.lastIndex) {
                                            CupertinoHairlineDivider(startIndent = 16.dp)
                                        }
                                    }
                                }
                            }
                        }
                        if (filtered.isNotEmpty()) {
                            item {
                                CupertinoGroupedSection(header = s.files) {
                                    filtered.forEachIndexed { idx, file ->
                                        FileRecordRow(file)
                                        if (idx < filtered.lastIndex) {
                                            CupertinoHairlineDivider(startIndent = 52.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ResultsSubTab.EXPORT -> {
                    val exportOptions = listOf(
                        ExportType.KNOWLEDGE_BOOK_PDF to "Knowledge Book (PDF)",
                        ExportType.BENGALI_GUIDE_PDF to "Bengali Learning Guide (PDF)",
                        ExportType.CHAPTER_NOTES_PDF to "Chapter-wise Notes (PDF)",
                        ExportType.TRANSCRIPT_TXT to "Full Transcript (TXT)",
                        ExportType.ARTIFACTS_NOTES_TXT to "AI Study Tools & Notes (TXT)",
                        ExportType.FLASHCARDS_PDF to "Flashcards (PDF)",
                        ExportType.FLASHCARDS_CSV to "Flashcards (CSV)",
                        ExportType.QUIZ_QA_PDF to "Quiz Questions & Answers (PDF)",
                        ExportType.SCENE_INDEX_PDF to "Scene Index (PDF)",
                        ExportType.SCENE_INDEX_CSV to "Scene Index (CSV)",
                        ExportType.COVERAGE_REPORT_JSON to "Processing Coverage Ledger (JSON)",
                        ExportType.COVERAGE_REPORT_CSV to "Processing Coverage Ledger (CSV)",
                        ExportType.EXCLUSION_AUDIT_CSV to "Cleaner Exclusion Audit (CSV)"
                    )
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            CupertinoGroupedSection(header = s.exports) {
                                exportOptions.forEachIndexed { idx, (type, label) ->
                                    val badgeColor = when {
                                        type.name.endsWith("PDF") -> cupertino.systemRed
                                        type.name.endsWith("CSV") -> cupertino.systemGreen
                                        else -> cupertino.systemIndigo
                                    }
                                    CupertinoSectionRow(
                                        title = label,
                                        showChevron = true,
                                        onClick = { onExport(type) },
                                        modifier = Modifier.testTag("export_${type.name.lowercase()}"),
                                        leadingIcon = {
                                            CupertinoIconBadge(
                                                icon = if (type.name.endsWith("PDF")) Icons.Rounded.Description else Icons.Rounded.Download,
                                                backgroundColor = badgeColor
                                            )
                                        }
                                    )
                                    if (idx < exportOptions.lastIndex) {
                                        CupertinoHairlineDivider(startIndent = 58.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCleanerModal) {
        SmartCleanerApprovalSheet(
            language = language,
            projectName = project.name,
            files = files,
            onDismiss = { showCleanerModal = false },
            onApprove = { decisions ->
                showCleanerModal = false
                onApproveCleaner(project.id, decisions)
            }
        )
    }
}

@Composable
private fun KnowledgeChapterCard(ch: KnowledgeChapter) {
    val cupertino = MaterialTheme.cupertino
    Surface(
        color = cupertino.cardSurface,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "অধ্যায় ${ch.orderIndex + 1}: ${ch.title}",
                style = MaterialTheme.typography.titleMedium,
                color = cupertino.systemBlue
            )
            if (ch.epistemicLabel.isNotBlank()) {
                Surface(color = cupertino.systemBlueSoft, shape = CircleShape) {
                    Text(
                        text = ch.epistemicLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = cupertino.systemBlue,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(ch.explanationBn, style = MaterialTheme.typography.bodyLarge, color = cupertino.labelPrimary)
            if (ch.concepts.isNotEmpty()) {
                Text("মূল ধারণা: ${ch.concepts.joinToString(" • ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.definitions.isNotEmpty()) {
                Text("সংজ্ঞা:\n• ${ch.definitions.joinToString("\n• ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.keyFacts.isNotEmpty()) {
                Text("গুরুত্বপূর্ণ তথ্য:\n• ${ch.keyFacts.joinToString("\n• ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.examples.isNotEmpty()) {
                Text("উদাহরণ:\n• ${ch.examples.joinToString("\n• ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.stepByStep.isNotEmpty()) {
                Text("ধাপে ধাপে:\n• ${ch.stepByStep.joinToString("\n• ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.formulas.isNotEmpty()) {
                Text("সূত্র:\n• ${ch.formulas.joinToString("\n• ")}", style = MaterialTheme.typography.labelMedium)
            }
            if (ch.faqs.isNotEmpty()) {
                Text("প্রশ্নোত্তর:\n• ${ch.faqs.joinToString("\n• ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (ch.sourceReferences.isNotEmpty()) {
                Text(
                    text = "উৎস: ${ch.sourceReferences.joinToString(", ")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = cupertino.labelSecondary
                )
            }
        }
    }
}

@Composable
private fun CoverageReportCard(
    project: LearningProject,
    bottleneck: BottleneckTelemetry,
    title: String
) {
    val cupertino = MaterialTheme.cupertino
    CupertinoGroupedSection(header = "$title (Coverage Ledger)") {
        CupertinoSectionRow(
            title = "Course & ZIP Archives",
            subtitle = if (project.detectedCourseTitle.isNotBlank()) "Detected: ${project.detectedCourseTitle}" else null,
            valueText = "${project.extractedZips}/${project.totalZips} ZIPs"
        )
        CupertinoHairlineDivider(startIndent = 16.dp)
        CupertinoSectionRow(
            title = "Discovered & Analyzed",
            subtitle = "${project.cachedHits} cached • ${project.duplicateFiles} duplicates • ${project.excludedFiles} excluded",
            valueText = "${project.analyzedFiles}/${project.supportedFiles} (${project.totalFiles} total)"
        )
        if (project.savedBytesByCleaner > 0L) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            CupertinoSectionRow(
                title = "Cleaner Space Saved",
                valueText = formatFileSize(project.savedBytesByCleaner)
            )
        }
        if (project.failedFiles > 0L || project.unsupportedFiles > 0L) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            CupertinoSectionRow(
                title = "Skipped / Failed",
                valueText = "${project.failedFiles} failed • ${project.unsupportedFiles} unsupported"
            )
        }
        if (project.totalVideoDurationMs > 0L) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            CupertinoSectionRow(
                title = "Audio & Visual Coverage",
                subtitle = "Sampled keyframes only (${project.visualSampledFramesCount} frames, NOT continuous FPS) • Transcript ${project.transcriptCoveragePct}%",
                valueText = "${formatTimeMs(project.analyzedAudioMs)} / ${formatTimeMs(project.totalVideoDurationMs)}"
            )
        }
        if (bottleneck.reason.isNotBlank()) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            CupertinoSectionRow(
                title = "Adaptive Engine",
                subtitle = bottleneck.reason,
                valueText = "${bottleneck.concurrencyLimit}x • ${bottleneck.avgAiLatencyMs}ms"
            )
        }
        if (project.missingVideoRanges.isNotBlank()) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            Text(
                text = "Missing ranges: ${project.missingVideoRanges}",
                color = cupertino.systemRed,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        if (project.remainingWork.isNotBlank()) {
            CupertinoHairlineDivider(startIndent = 16.dp)
            Text(
                text = "Remaining: ${project.remainingWork}",
                color = cupertino.systemOrange,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun FileRecordRow(file: ProjectFileRecord) {
    val cupertino = MaterialTheme.cupertino
    val failed = file.analysisStatus == "FAILED" ||
        file.extractionStatus in listOf("CORRUPTED", "ENCRYPTED", "UNSAFE_PATH", "FAILED")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (failed) cupertino.systemRed else cupertino.systemGreen,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.relativePath,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = cupertino.labelPrimary
            )
            Text(
                text = "${file.fileCategory} • ${formatFileSize(file.sizeBytes)} • Extract: ${file.extractionStatus} • AI: ${file.analysisStatus}",
                style = MaterialTheme.typography.labelMedium,
                color = cupertino.labelSecondary
            )
            if (file.durationMs > 0L) {
                Text(
                    text = "Duration ${formatTimeMs(file.durationMs)} • Audio ${formatTimeMs(file.audioProcessedMs)} • Visual ${formatTimeMs(file.visualCoveredMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = cupertino.systemBlue
                )
            }
            if (file.errorReason.isNotBlank()) {
                Text(
                    text = file.errorReason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cupertino.systemRed
                )
            }
        }
    }
}
