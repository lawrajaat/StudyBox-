package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.model.AppLanguage
import com.example.model.LearningProject
import com.example.model.TutorDifficulty
import com.example.model.TutorMessage
import com.example.ui.components.CupertinoHairlineDivider
import com.example.ui.components.CupertinoSegmentedControl
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.cupertino

@Composable
fun TutorScreen(
    language: AppLanguage,
    project: LearningProject?,
    messages: List<TutorMessage>,
    streamingText: String?,
    isListening: Boolean,
    isSpeaking: Boolean,
    onAskTutor: (String, TutorDifficulty, Boolean) -> Unit,
    onStartVoiceInput: ((String) -> Unit) -> Unit,
    onStopVoiceInput: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit
) {
    val s = stringsFor(language)
    val context = LocalContext.current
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

    var difficulty by remember { mutableStateOf(TutorDifficulty.EASY) }
    var askAllFiles by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartVoiceInput { recognized ->
                draft = recognized
                onAskTutor(recognized, difficulty, askAllFiles)
            }
        }
    }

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
        ) {
            // iOS Translucent Chat Top Header
            Surface(color = cupertino.cardSurface.copy(alpha = 0.94f)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.navTutor,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cupertino.labelPrimary
                                )
                                Text(
                                    text = if (askAllFiles) "সব প্রজেক্ট ও ফাইল জুড়ে" else project.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = cupertino.labelSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                onClick = { askAllFiles = !askAllFiles },
                                color = if (askAllFiles) cupertino.systemBlue else cupertino.systemBlueSoft,
                                shape = CircleShape,
                                modifier = Modifier.testTag("tutor_ask_all_toggle")
                            ) {
                                Text(
                                    text = if (askAllFiles) "সব ফাইল ✓" else "সব ফাইল জিজ্ঞাসা",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (askAllFiles) Color.White else cupertino.systemBlue,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                )
                            }
                        }
                        CupertinoSegmentedControl(
                            options = listOf(
                                TutorDifficulty.EASY to "সহজ",
                                TutorDifficulty.MEDIUM to "মাঝারি",
                                TutorDifficulty.DEEP to "গভীর"
                            ),
                            selected = difficulty,
                            onSelect = { difficulty = it }
                        )
                    }
                    CupertinoHairlineDivider()
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty() && streamingText == null) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                color = cupertino.incomingBubble,
                                shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                                modifier = Modifier.widthIn(max = 520.dp)
                            ) {
                                Text(
                                    text = "আপনার আপলোড করা ফাইল নিয়ে সহজ বাংলায় প্রশ্ন করুন অথবা ভয়েস বোতাম চেপে কথা বলুন—আমি সোর্সসহ বুঝিয়ে দেব।",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = cupertino.labelPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "সবচেয়ে গুরুত্বপূর্ণ মূল বিষয়গুলো সহজ বাংলায় বুঝিয়ে দাও",
                                    "একটি বাস্তব উদাহরণ দিয়ে বিষয়টি বোঝাও",
                                    "কঠিন শব্দগুলোর সহজ অর্থ বলো"
                                ).forEach { starter ->
                                    Surface(
                                        onClick = { onAskTutor(starter, difficulty, askAllFiles) },
                                        color = cupertino.systemBlueSoft,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = starter,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = cupertino.systemBlue,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (isUser) cupertino.systemBlue else cupertino.incomingBubble,
                            shape = if (isUser) {
                                RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
                            } else {
                                RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
                            },
                            modifier = Modifier.widthIn(max = 540.dp)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isUser) Color.White else cupertino.labelPrimary
                                )
                                if (!isUser) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (msg.sourceRefs.isNotEmpty()) {
                                            Text(
                                                text = "উৎস: ${msg.sourceRefs.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cupertino.systemBlue,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                        Surface(
                                            onClick = { if (isSpeaking) onStopSpeaking() else onSpeakText(msg.text) },
                                            color = cupertino.systemBlueSoft,
                                            shape = CircleShape
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                                    contentDescription = "Listen",
                                                    tint = cupertino.systemBlue,
                                                    modifier = Modifier.size(15.dp)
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
                            }
                        }
                    }
                }

                if (streamingText != null) {
                    item {
                        Surface(
                            color = cupertino.incomingBubble,
                            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                            modifier = Modifier.widthIn(max = 540.dp)
                        ) {
                            Text(
                                text = streamingText.ifBlank { "উত্তর লিখছি..." },
                                style = MaterialTheme.typography.bodyLarge,
                                color = cupertino.labelPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            // iMessage-style Pill Composer Bar + Voice Mic
            Surface(color = cupertino.cardSurface.copy(alpha = 0.94f)) {
                Column {
                    CupertinoHairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Surface(
                            onClick = {
                                if (isListening) {
                                    onStopVoiceInput()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        onStartVoiceInput { recognized ->
                                            draft = recognized
                                            onAskTutor(recognized, difficulty, askAllFiles)
                                        }
                                    } else {
                                        audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = if (isListening) cupertino.systemRed else cupertino.secondaryFill,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("tutor_mic_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = "Voice Tutor",
                                    tint = if (isListening) Color.White else cupertino.systemBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = cupertino.groupedBackground,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tutor_input")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = if (isListening) "শুনছি... কথা বলুন" else s.askTutorPlaceholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = cupertino.labelSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cupertino.labelPrimary),
                                    cursorBrush = SolidColor(cupertino.systemBlue),
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        val canSend = draft.isNotBlank() && streamingText == null
                        Surface(
                            onClick = {
                                val q = draft.trim()
                                if (q.isNotBlank()) {
                                    draft = ""
                                    onAskTutor(q, difficulty, askAllFiles)
                                }
                            },
                            enabled = canSend,
                            shape = CircleShape,
                            color = if (canSend) cupertino.systemBlue else cupertino.tertiaryFill,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("tutor_send_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = s.send,
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
