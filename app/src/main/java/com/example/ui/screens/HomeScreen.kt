package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.CleanerDecision
import com.example.model.LearningProject
import com.example.model.ProjectFileRecord
import com.example.model.ProjectStatus
import com.example.model.SelectedZipItem
import com.example.model.safeEnumValueOf
import com.example.processing.LiveJobProgress
import com.example.ui.DataState
import com.example.ui.components.CupertinoGroupedSection
import com.example.ui.components.CupertinoHairlineDivider
import com.example.ui.components.CupertinoIconBadge
import com.example.ui.components.CupertinoLargeTopBar
import com.example.ui.components.CupertinoPrimaryButton
import com.example.ui.components.CupertinoSectionRow
import com.example.ui.components.SmartCleanerApprovalSheet
import com.example.ui.i18n.statusDisplayLabel
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.cupertino

@Composable
fun HomeScreen(
    language: AppLanguage,
    autoStartOnUpload: Boolean,
    isOnline: Boolean,
    selectedZips: List<SelectedZipItem>,
    projectsState: DataState<List<LearningProject>>,
    activeProject: LearningProject?,
    activeFiles: List<ProjectFileRecord>,
    liveProgress: LiveJobProgress,
    onZipsPicked: (List<Uri>) -> Unit,
    onRemoveZip: (String) -> Unit,
    onStartAnalysis: () -> Unit,
    onApproveCleaner: (String, Map<String, CleanerDecision>) -> Unit,
    onOpenProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val s = stringsFor(language)
    val cupertino = MaterialTheme.cupertino
    var showCleanerSheet by remember { mutableStateOf(false) }
    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onZipsPicked(uris)
    }

    var projectToRename by remember { mutableStateOf<LearningProject?>(null) }
    var projectToDelete by remember { mutableStateOf<LearningProject?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cupertino.groupedBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // iOS Large Title Header
            item {
                CupertinoLargeTopBar(
                    title = s.appName,
                    subtitle = s.tagline,
                    leadingContent = {
                        Image(
                            painter = painterResource(id = R.drawable.ic_superlearning_logo_1797302614965),
                            contentDescription = s.appName,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                    },
                    trailingContent = {
                        Surface(
                            onClick = onOpenSettings,
                            shape = CircleShape,
                            color = cupertino.secondaryFill,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("home_settings_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = s.settingsTitle,
                                    tint = cupertino.systemBlue,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                )
            }

            if (!isOnline) {
                item {
                    Surface(
                        color = cupertino.systemOrangeSoft,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = if (language == AppLanguage.BN) {
                                "অফলাইন মোড • সংরক্ষিত নোট, ফ্ল্যাশকার্ড ও কুইজ পড়া যাবে"
                            } else {
                                "Offline Mode • Saved lessons, flashcards & notes remain accessible"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.systemOrange,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            if (activeProject?.status == ProjectStatus.AWAITING_CLEANER_APPROVAL.name) {
                item {
                    Surface(
                        onClick = { showCleanerSheet = true },
                        color = cupertino.systemOrangeSoft,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("cleaner_review_banner")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = if (language == AppLanguage.BN) {
                                    "স্মার্ট ZIP ক্লিনার অনুমোদন প্রয়োজন"
                                } else {
                                    "Smart ZIP Cleaner Review Needed"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = cupertino.systemOrange
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (language == AppLanguage.BN) {
                                    "ডুপ্লিকেট বা অপ্রয়োজনীয় ফাইল পর্যালোচনা করে বিশ্লেষণ শুরু করতে এখানে ট্যাপ করুন।"
                                } else {
                                    "Tap here to review flagged duplicates/junk and start analysis."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = cupertino.labelPrimary
                            )
                        }
                    }
                }
            }

            // Live Processing Inset Card (only when running)
            if (liveProgress.isRunning && liveProgress.activeProjectId != null) {
                item {
                    Surface(
                        onClick = { onOpenProject(liveProgress.activeProjectId) },
                        color = cupertino.cardSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(cupertino.systemGreen)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = statusDisplayLabel(liveProgress.stage, language),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cupertino.labelPrimary
                                    )
                                }
                                if (liveProgress.totalSupportedFiles > 0) {
                                    Text(
                                        text = "${liveProgress.filesProcessed}/${liveProgress.totalSupportedFiles}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cupertino.systemBlue
                                    )
                                }
                            }
                            if (liveProgress.stageMessage.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = liveProgress.stageMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cupertino.labelSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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
                        }
                    }
                }
            }

            // Hero Artwork + Auto-System Badge
            if (selectedZips.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_learning_1797302617565),
                            contentDescription = s.appName,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(152.dp)
                                .clip(RoundedCornerShape(18.dp)),
                            contentScale = ContentScale.Crop
                        )

                        if (autoStartOnUpload) {
                            Surface(
                                color = cupertino.systemGreenSoft,
                                shape = CircleShape
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = cupertino.systemGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = s.autoSystemBadge,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = cupertino.systemGreen
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Primary Upload Action
            item {
                CupertinoPrimaryButton(
                    onClick = {
                        zipPicker.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("upload_zip_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s.uploadZipButton,
                        style = MaterialTheme.typography.titleMedium,
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
            }

            // Selected ZIP Queue (shown when autoStartOnUpload is OFF or files are staged)
            if (selectedZips.isNotEmpty()) {
                item {
                    val combinedBytes = selectedZips.sumOf { it.sizeBytes }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CupertinoGroupedSection(
                            header = "${s.selectedFilesLabel}: ${selectedZips.size} • ${s.totalSizeLabel}: ${formatFileSize(combinedBytes)}",
                            footer = s.storageLimitNote
                        ) {
                            selectedZips.forEachIndexed { idx, zip ->
                                CupertinoSectionRow(
                                    title = zip.displayName,
                                    subtitle = formatFileSize(zip.sizeBytes),
                                    leadingIcon = {
                                        CupertinoIconBadge(
                                            icon = Icons.Rounded.FolderZip,
                                            backgroundColor = cupertino.systemBlue
                                        )
                                    },
                                    trailing = {
                                        IconButton(onClick = { onRemoveZip(zip.uriString) }) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remove",
                                                tint = cupertino.labelSecondary
                                            )
                                        }
                                    }
                                )
                                if (idx < selectedZips.lastIndex) {
                                    CupertinoHairlineDivider(startIndent = 58.dp)
                                }
                            }
                        }

                        CupertinoPrimaryButton(
                            onClick = onStartAnalysis,
                            containerColor = cupertino.systemGreen,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_analysis_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.startAnalysis,
                                style = MaterialTheme.typography.titleMedium,
                                color = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }
                }
            }

            // Inset Grouped Recent Projects Section
            item {
                when (projectsState) {
                    is DataState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = cupertino.systemBlue)
                        }
                    }

                    is DataState.Error -> {
                        Surface(
                            color = cupertino.systemRedSoft,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = projectsState.message,
                                color = cupertino.systemRed,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    is DataState.Ready -> {
                        val projects = projectsState.value
                        if (projects.isEmpty()) {
                            CupertinoGroupedSection(
                                header = s.recentProjects,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CupertinoIconBadge(
                                        icon = Icons.Rounded.AutoAwesome,
                                        backgroundColor = cupertino.systemIndigo,
                                        size = 44.dp
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = s.noProjectsYet,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cupertino.labelPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = s.noProjectsHint,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cupertino.labelSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            CupertinoGroupedSection(
                                header = s.recentProjects,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                projects.forEachIndexed { idx, proj ->
                                    ProjectGroupedRow(
                                        project = proj,
                                        language = language,
                                        onOpen = { onOpenProject(proj.id) },
                                        onRename = { projectToRename = proj },
                                        onDelete = { projectToDelete = proj }
                                    )
                                    if (idx < projects.lastIndex) {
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

    projectToRename?.let { target ->
        var draft by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { projectToRename = null },
            containerColor = cupertino.cardSurface,
            shape = RoundedCornerShape(18.dp),
            title = { Text(s.renameProject) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameProject(target.id, draft)
                        projectToRename = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cupertino.systemBlue)
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { projectToRename = null }) {
                    Text(s.cancel, color = cupertino.systemBlue)
                }
            }
        )
    }

    projectToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            containerColor = cupertino.cardSurface,
            shape = RoundedCornerShape(18.dp),
            title = { Text(s.deleteProject) },
            text = { Text("${s.confirmDelete}\n\n${target.name}") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(target.id)
                        projectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cupertino.systemRed)
                ) {
                    Text(s.deleteProject)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectToDelete = null }) {
                    Text(s.cancel, color = cupertino.systemBlue)
                }
            }
        )
    }

    if (showCleanerSheet && activeProject != null) {
        SmartCleanerApprovalSheet(
            language = language,
            projectName = activeProject.name,
            files = activeFiles,
            onDismiss = { showCleanerSheet = false },
            onApprove = { decisions ->
                showCleanerSheet = false
                onApproveCleaner(activeProject.id, decisions)
                onOpenProject(activeProject.id)
            }
        )
    }
}

@Composable
private fun ProjectGroupedRow(
    project: LearningProject,
    language: AppLanguage,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val s = stringsFor(language)
    val cupertino = MaterialTheme.cupertino
    val status = safeEnumValueOf(project.status, ProjectStatus.CREATED)
    var menuExpanded by remember { mutableStateOf(false) }

    val badgeColor = when (status) {
        ProjectStatus.FULL_ANALYSIS_COMPLETE -> cupertino.systemGreen
        ProjectStatus.FAILED -> cupertino.systemRed
        ProjectStatus.PARTIAL_ANALYSIS, ProjectStatus.PAUSED -> cupertino.systemOrange
        else -> cupertino.systemBlue
    }

    CupertinoSectionRow(
        title = project.name,
        subtitle = "${statusDisplayLabel(status, language)} • ${formatFileSize(project.totalBytes)}",
        showChevron = true,
        onClick = onOpen,
        modifier = Modifier.testTag("project_card_${project.id}"),
        leadingIcon = {
            CupertinoIconBadge(
                icon = Icons.Rounded.FolderZip,
                backgroundColor = badgeColor
            )
        },
        trailing = {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More",
                        tint = cupertino.labelSecondary
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(s.renameProject) },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(s.deleteProject, color = cupertino.systemRed) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                null,
                                tint = cupertino.systemRed
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    )
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> "%.2f GB".format(gb)
        mb >= 1.0 -> "%.1f MB".format(mb)
        kb >= 1.0 -> "%.0f KB".format(kb)
        else -> "$bytes B"
    }
}
