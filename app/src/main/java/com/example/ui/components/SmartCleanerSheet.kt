package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppLanguage
import com.example.model.ArtifactType
import com.example.model.CleanerDecision
import com.example.model.GeneratedArtifactItem
import com.example.model.ProjectFileRecord
import com.example.ui.ToolGenerationState
import com.example.ui.screens.formatFileSize
import com.example.ui.theme.cupertino
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartCleanerApprovalSheet(
    language: AppLanguage,
    projectName: String,
    files: List<ProjectFileRecord>,
    onDismiss: () -> Unit,
    onApprove: (Map<String, CleanerDecision>) -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    val isBn = language == AppLanguage.BN
    val flagged = remember(files) {
        files.filter { it.cleanerSuggestedExclude || it.cleanerDecision == CleanerDecision.PENDING_REVIEW.name }
    }
    val decisions = remember(flagged) {
        mutableStateMapOf<String, CleanerDecision>().apply {
            flagged.forEach { f ->
                this[f.id] = if (f.cleanerDecision == CleanerDecision.KEEP.name) {
                    CleanerDecision.KEEP
                } else {
                    CleanerDecision.EXCLUDE_FROM_ANALYSIS
                }
            }
        }
    }

    val excludedBytes = flagged.filter { decisions[it.id] == CleanerDecision.EXCLUDE_FROM_ANALYSIS }
        .sumOf { it.sizeBytes }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cupertino.groupedBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CupertinoIconBadge(
                        icon = Icons.Rounded.CleaningServices,
                        backgroundColor = cupertino.systemOrange
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isBn) "স্মার্ট ZIP ক্লিনার অনুমোদন" else "Smart ZIP Cleaner Review",
                            style = MaterialTheme.typography.titleMedium,
                            color = cupertino.labelPrimary
                        )
                        Text(
                            text = "$projectName • ${flagged.size} ${if (isBn) "টি ফাইল শনাক্ত" else "flagged"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.labelSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = cupertino.labelSecondary)
                }
            }

            Surface(color = cupertino.systemBlueSoft, shape = RoundedCornerShape(12.dp)) {
                Text(
                    text = if (isBn) {
                        "মূল ZIP ফাইল নিরাপদ ও অপরিবর্তিত থাকবে। শুধু অপ্রয়োজনীয়/ডুপ্লিকেট ফাইল AI বিশ্লেষণ থেকে বাদ দিয়ে ${formatFileSize(excludedBytes)} সাশ্রয় হবে।"
                    } else {
                        "Original ZIP archives are never modified or deleted. Excluding selected duplicates/junk saves ${formatFileSize(excludedBytes)} of processing."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = cupertino.systemBlue,
                    modifier = Modifier.padding(12.dp)
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(flagged, key = { it.id }) { file ->
                    val current = decisions[file.id] ?: CleanerDecision.EXCLUDE_FROM_ANALYSIS
                    val isKeep = current == CleanerDecision.KEEP
                    Surface(
                        color = cupertino.cardSurface,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = file.fileName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = cupertino.labelPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${file.fileCategory} • ${formatFileSize(file.sizeBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cupertino.labelSecondary
                                )
                            }
                            if (file.cleanerReason.isNotBlank()) {
                                Text(
                                    text = file.cleanerReason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.systemOrange
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = { decisions[file.id] = CleanerDecision.EXCLUDE_FROM_ANALYSIS },
                                    color = if (!isKeep) cupertino.systemRedSoft else cupertino.groupedBackground,
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (isBn) "বিশ্লেষণ থেকে বাদ দিন" else "Exclude",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (!isKeep) cupertino.systemRed else cupertino.labelSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)
                                    )
                                }
                                Surface(
                                    onClick = { decisions[file.id] = CleanerDecision.KEEP },
                                    color = if (isKeep) cupertino.systemGreenSoft else cupertino.groupedBackground,
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (isBn) "রাখুন" else "Keep",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isKeep) cupertino.systemGreen else cupertino.labelSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            CupertinoPrimaryButton(
                onClick = { onApprove(decisions.toMap()) },
                containerColor = cupertino.systemGreen,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("approve_cleaner_button")
            ) {
                Text(
                    text = if (isBn) "অনুমোদন ও বিশ্লেষণ শুরু করুন" else "Approve & Start Analysis",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedToolsSheet(
    language: AppLanguage,
    artifacts: List<GeneratedArtifactItem>,
    toolState: ToolGenerationState,
    isSpeaking: Boolean,
    onGenerateTool: (ArtifactType) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onDismiss: () -> Unit
) {
    val cupertino = MaterialTheme.cupertino
    val isBn = language == AppLanguage.BN

    val tools = listOf(
        Triple(ArtifactType.PODCAST_SCRIPT, if (isBn) "অডিও পডকাস্ট" else "Podcast", Icons.Rounded.GraphicEq),
        Triple(ArtifactType.MIND_MAP, if (isBn) "মাইন্ড ম্যাপ" else "Mind Map", Icons.Rounded.AutoGraph),
        Triple(ArtifactType.EXAM_PAPER, if (isBn) "মডেল পরীক্ষা" else "Exam Paper", Icons.Rounded.Quiz),
        Triple(ArtifactType.AUTO_NOTES, if (isBn) "নোটস ও শব্দকোষ" else "Notes & Bridge", Icons.Rounded.MenuBook),
        Triple(ArtifactType.PRACTICAL_TRAINER, if (isBn) "প্র্যাকটিক্যাল ট্রেইনার" else "Skill Trainer", Icons.Rounded.Build),
        Triple(ArtifactType.INFOGRAPHIC_IMAGE, if (isBn) "AI ইনফোগ্রাফিক" else "Infographic", Icons.Rounded.Image)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cupertino.groupedBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "AI স্মার্ট স্টাডি টুলস" else "AI Smart Study Tools",
                    style = MaterialTheme.typography.titleMedium,
                    color = cupertino.labelPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = cupertino.labelSecondary)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tools.forEach { (type, label, icon) ->
                    Surface(
                        onClick = { onGenerateTool(type) },
                        color = cupertino.cardSurface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("tool_${type.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = cupertino.systemBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = cupertino.labelPrimary
                            )
                        }
                    }
                }
            }

            when (toolState) {
                is ToolGenerationState.Loading -> {
                    Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = cupertino.systemBlue)
                            Spacer(Modifier.width(12.dp))
                            Text(toolState.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is ToolGenerationState.Error -> {
                    Surface(color = cupertino.systemRedSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = toolState.message,
                            color = cupertino.systemRed,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                ToolGenerationState.Idle -> Unit
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (artifacts.isEmpty() && toolState == ToolGenerationState.Idle) {
                    item {
                        Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isBn) {
                                    "উপরের যেকোনো টুল ট্যাপ করুন—কোর্সের ভিত্তিতে পডকাস্ট, মাইন্ড ম্যাপ, মডেল পরীক্ষা, নোটস বা ইনফোগ্রাফিক তৈরি হয়ে এখানে সংরক্ষিত হবে।"
                                } else {
                                    "Tap any tool above to generate course-grounded podcasts, mind maps, exams, notes, or visual infographics."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = cupertino.labelSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(artifacts, key = { it.id }) { art ->
                        Surface(color = cupertino.cardSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = art.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cupertino.systemBlue,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (art.contentText.isNotBlank() && art.imagePath.isBlank()) {
                                        Surface(
                                            onClick = {
                                                if (isSpeaking) onStopSpeaking() else onSpeakText(art.contentText)
                                            },
                                            color = cupertino.systemBlueSoft,
                                            shape = CircleShape
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                                    contentDescription = "Listen",
                                                    tint = cupertino.systemBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = if (isSpeaking) "থামুন" else "শুনুন",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = cupertino.systemBlue
                                                )
                                            }
                                        }
                                    }
                                }

                                if (art.imagePath.isNotBlank()) {
                                    val bmp = remember(art.imagePath) {
                                        runCatching {
                                            val f = File(art.imagePath)
                                            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                                        }.getOrNull()
                                    }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = art.title,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 260.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                } else {
                                    Text(
                                        text = art.contentText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cupertino.labelPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
