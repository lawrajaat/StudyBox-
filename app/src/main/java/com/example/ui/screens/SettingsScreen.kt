package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.LocalAppSettings
import com.example.model.AppLanguage
import com.example.model.LearningSpeed
import com.example.model.ThemePreference
import com.example.ui.components.CupertinoCenteredBar
import com.example.ui.components.CupertinoGroupedSection
import com.example.ui.components.CupertinoHairlineDivider
import com.example.ui.components.CupertinoIconBadge
import com.example.ui.components.CupertinoSectionRow
import com.example.ui.components.CupertinoSegmentedControl
import com.example.ui.components.CupertinoSwitch
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.cupertino
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: LocalAppSettings,
    onBack: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onLearningSpeedChange: (LearningSpeed) -> Unit,
    onAutomationChange: (autoStartOnUpload: Boolean, autoRetryTransient: Boolean) -> Unit,
    onProcessingSettingsChange: (depth: Int, frameSec: Int, chunkSec: Int, notify: Boolean, batteryAware: Boolean) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val s = stringsFor(settings.language)
    val cupertino = MaterialTheme.cupertino

    var depthSlider by remember(settings.maxNestedZipDepth) {
        mutableFloatStateOf(settings.maxNestedZipDepth.toFloat())
    }
    var frameSlider by remember(settings.frameIntervalSec) {
        mutableFloatStateOf(settings.frameIntervalSec.toFloat())
    }
    var chunkSlider by remember(settings.chunkDurationSec) {
        mutableFloatStateOf(settings.chunkDurationSec.toFloat())
    }
    var notifyEnabled by remember(settings.notificationsEnabled) {
        mutableStateOf(settings.notificationsEnabled)
    }
    var batteryAware by remember(settings.batteryAwareThrottling) {
        mutableStateOf(settings.batteryAwareThrottling)
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifyEnabled = granted
        onProcessingSettingsChange(
            depthSlider.roundToInt(),
            frameSlider.roundToInt(),
            chunkSlider.roundToInt(),
            granted,
            batteryAware
        )
    }

    val availableBytes = remember {
        runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cupertino.groupedBackground)
    ) {
        CupertinoCenteredBar(
            title = s.settingsTitle,
            backLabel = s.back,
            onBack = onBack,
            backTestTag = "settings_back_button"
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Language & Appearance Section
                CupertinoGroupedSection(header = "${s.languageLabel} & ${s.themeLabel}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = s.languageLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.labelSecondary
                        )
                        CupertinoSegmentedControl(
                            options = listOf(
                                AppLanguage.BN to "বাংলা (ডিফল্ট)",
                                AppLanguage.EN to "English"
                            ),
                            selected = settings.language,
                            onSelect = onLanguageChange,
                            testTagPrefix = "lang"
                        )
                    }
                    CupertinoHairlineDivider(startIndent = 16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = s.themeLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.labelSecondary
                        )
                        CupertinoSegmentedControl(
                            options = listOf(
                                ThemePreference.SYSTEM to s.themeSystem,
                                ThemePreference.LIGHT to s.themeLight,
                                ThemePreference.DARK to s.themeDark
                            ),
                            selected = settings.theme,
                            onSelect = onThemeChange,
                            testTagPrefix = "theme"
                        )
                    }
                    CupertinoHairlineDivider(startIndent = 16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (settings.language == AppLanguage.BN) "শেখার গতি" else "Learning Speed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cupertino.labelSecondary
                        )
                        CupertinoSegmentedControl(
                            options = listOf(
                                LearningSpeed.SLOW to if (settings.language == AppLanguage.BN) "ধীরে" else "Slow",
                                LearningSpeed.NORMAL to if (settings.language == AppLanguage.BN) "স্বাভাবিক" else "Normal",
                                LearningSpeed.FAST to if (settings.language == AppLanguage.BN) "দ্রুত" else "Fast"
                            ),
                            selected = settings.learningSpeed,
                            onSelect = onLearningSpeedChange,
                            testTagPrefix = "speed"
                        )
                    }
                }

                // Automatic System Controls
                CupertinoGroupedSection(header = s.autoSystemSection) {
                    CupertinoSectionRow(
                        title = s.autoAnalyzeSetting,
                        subtitle = s.autoAnalyzeSubtitle,
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.Bolt,
                                backgroundColor = cupertino.systemGreen
                            )
                        },
                        trailing = {
                            CupertinoSwitch(
                                checked = settings.autoStartOnUpload,
                                onCheckedChange = { checked ->
                                    onAutomationChange(checked, settings.autoRetryTransient)
                                },
                                modifier = Modifier.testTag("auto_start_switch")
                            )
                        }
                    )
                    CupertinoHairlineDivider(startIndent = 58.dp)
                    CupertinoSectionRow(
                        title = s.autoRetrySetting,
                        subtitle = s.autoRetrySubtitle,
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.Refresh,
                                backgroundColor = cupertino.systemBlue
                            )
                        },
                        trailing = {
                            CupertinoSwitch(
                                checked = settings.autoRetryTransient,
                                onCheckedChange = { checked ->
                                    onAutomationChange(settings.autoStartOnUpload, checked)
                                },
                                modifier = Modifier.testTag("auto_retry_switch")
                            )
                        }
                    )
                }

                // ZIP & Video Processing Controls
                CupertinoGroupedSection(header = "ZIP & Video Pipeline") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Max Nested ZIP Depth: ${depthSlider.roundToInt()}", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = depthSlider,
                            onValueChange = { depthSlider = it },
                            valueRange = 1f..5f,
                            steps = 3,
                            colors = SliderDefaults.colors(
                                thumbColor = androidx.compose.ui.graphics.Color.White,
                                activeTrackColor = cupertino.systemBlue
                            ),
                            onValueChangeFinished = {
                                onProcessingSettingsChange(depthSlider.roundToInt(), frameSlider.roundToInt(), chunkSlider.roundToInt(), notifyEnabled, batteryAware)
                            }
                        )
                        Text("Video Frame Interval: ${frameSlider.roundToInt()}s", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = frameSlider,
                            onValueChange = { frameSlider = it },
                            valueRange = 10f..120f,
                            colors = SliderDefaults.colors(
                                thumbColor = androidx.compose.ui.graphics.Color.White,
                                activeTrackColor = cupertino.systemBlue
                            ),
                            onValueChangeFinished = {
                                onProcessingSettingsChange(depthSlider.roundToInt(), frameSlider.roundToInt(), chunkSlider.roundToInt(), notifyEnabled, batteryAware)
                            }
                        )
                        Text("Long Video Segment Window: ${chunkSlider.roundToInt()}s", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = chunkSlider,
                            onValueChange = { chunkSlider = it },
                            valueRange = 60f..360f,
                            colors = SliderDefaults.colors(
                                thumbColor = androidx.compose.ui.graphics.Color.White,
                                activeTrackColor = cupertino.systemBlue
                            ),
                            onValueChangeFinished = {
                                onProcessingSettingsChange(depthSlider.roundToInt(), frameSlider.roundToInt(), chunkSlider.roundToInt(), notifyEnabled, batteryAware)
                            }
                        )
                    }
                    CupertinoHairlineDivider(startIndent = 58.dp)
                    CupertinoSectionRow(
                        title = if (settings.language == AppLanguage.BN) "ব্যাটারি-সচেতন থ্রটলিং" else "Battery-Aware Throttling",
                        subtitle = if (settings.language == AppLanguage.BN) "কম ব্যাটারি বা সেভার মোডে সমান্তরালতা কমাবে" else "Reduces parallelism in Power Save or low battery",
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.Bolt,
                                backgroundColor = cupertino.systemOrange
                            )
                        },
                        trailing = {
                            CupertinoSwitch(
                                checked = batteryAware,
                                onCheckedChange = { checked ->
                                    batteryAware = checked
                                    onProcessingSettingsChange(depthSlider.roundToInt(), frameSlider.roundToInt(), chunkSlider.roundToInt(), notifyEnabled, checked)
                                }
                            )
                        }
                    )
                    CupertinoHairlineDivider(startIndent = 58.dp)
                    CupertinoSectionRow(
                        title = "Job Notifications",
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.Notifications,
                                backgroundColor = cupertino.systemRed
                            )
                        },
                        trailing = {
                            CupertinoSwitch(
                                checked = notifyEnabled,
                                onCheckedChange = { checked ->
                                    if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val hasPerm = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!hasPerm) {
                                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            return@CupertinoSwitch
                                        }
                                    }
                                    notifyEnabled = checked
                                    onProcessingSettingsChange(depthSlider.roundToInt(), frameSlider.roundToInt(), chunkSlider.roundToInt(), checked, batteryAware)
                                }
                            )
                        }
                    )
                }

                // Local Automatic Storage (Zero Account / Zero Login)
                CupertinoGroupedSection(
                    header = s.localStorageSection,
                    footer = s.localStorageHint
                ) {
                    CupertinoSectionRow(
                        title = "Device Free Space",
                        valueText = formatFileSize(availableBytes),
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.Storage,
                                backgroundColor = cupertino.systemIndigo
                            )
                        }
                    )
                    CupertinoHairlineDivider(startIndent = 58.dp)
                    CupertinoSectionRow(
                        title = "Automatic Mode",
                        valueText = "Active",
                        leadingIcon = {
                            CupertinoIconBadge(
                                icon = Icons.Rounded.AutoAwesome,
                                backgroundColor = cupertino.systemTeal
                            )
                        }
                    )
                }
            }
        }
    }
}
