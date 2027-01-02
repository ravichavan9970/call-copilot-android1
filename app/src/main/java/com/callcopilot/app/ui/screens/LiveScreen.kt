package com.callcopilot.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callcopilot.app.CopilotUiState
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AudioCaptureEngineMode
import com.callcopilot.app.data.CallStatus
import com.callcopilot.app.data.QaEntry
import com.callcopilot.app.ui.components.VoiceLevelBars
import com.callcopilot.app.ui.components.formatAnswerText
import com.callcopilot.app.ui.components.formatLatency
import com.callcopilot.app.ui.theme.AmberWarn
import com.callcopilot.app.ui.theme.BorderSubtle
import com.callcopilot.app.ui.theme.CoralStop
import com.callcopilot.app.ui.theme.EmeraldOk
import com.callcopilot.app.ui.theme.MidnightBg
import com.callcopilot.app.ui.theme.SurfaceCard
import com.callcopilot.app.ui.theme.SurfaceElevated
import com.callcopilot.app.ui.theme.TealAccent
import com.callcopilot.app.ui.theme.TealContainer
import com.callcopilot.app.ui.theme.TextMuted
import com.callcopilot.app.ui.theme.TextPrimary
import com.callcopilot.app.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveScreen(
    state: CopilotUiState,
    onToggleListening: () -> Unit,
    onToggleHrLiveCallMode: (Boolean) -> Unit,
    onToggleSecondDeviceMode: (Boolean) -> Unit,
    onConfirmConsentAndListen: () -> Unit,
    onToggleHud: () -> Unit,
    onAskNow: () -> Unit,
    onAskQuestion: (String, AnswerMode?) -> Unit,
    onSelectMode: (AnswerMode) -> Unit,
    onToggleQuestionsOnly: (Boolean) -> Unit,
    onToggleIgnoreOwnVoice: (Boolean) -> Unit,
    onToggleCustomPrompt: (Boolean) -> Unit,
    onClearAnswer: () -> Unit,
    onClearHistory: () -> Unit,
    onDismissTip: () -> Unit,
    onOpenDocs: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyFeedback: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var manualQuery by remember { mutableStateOf("") }
    val activeDocs = remember(state.documents) { state.documents.filter { it.isActive } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBg)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                LiveHeader(
                    activeDocCount = activeDocs.size,
                    activeDocName = activeDocs.firstOrNull()?.name,
                    modelId = state.settings.modelId,
                    engineMode = state.settings.audioEngineMode,
                    roleContext = state.settings.customRoleContext,
                    onOpenDocs = onOpenDocs
                )
            }

            item {
                DualCallModeToggleRow(
                    hrEnabled = state.settings.hrLiveCallMode,
                    hrArmed = state.isHrServiceArmed,
                    secondDeviceEnabled = state.settings.secondDeviceMode,
                    isListening = state.isListening,
                    missingHrPermissions = !state.hasMicPermission || !state.hasPhoneStatePermission ||
                        !state.hasNotificationPermission || !state.hasOverlayPermission,
                    onToggleHr = onToggleHrLiveCallMode,
                    onToggleSecondDevice = onToggleSecondDeviceMode,
                    onOpenSettings = onOpenSettings
                )
            }

            if (state.effectsStatus.micSilencedByOs && !state.settings.secondDeviceMode) {
                item {
                    MicBlockedBanner(
                        onSwitchToSecondDevice = { onToggleSecondDeviceMode(true) },
                        onOpenVoipInfo = onOpenSettings
                    )
                }
            } else if (state.settings.apiKey.isBlank()) {
                item {
                    SetupKeyBanner(onOpenSettings = onOpenSettings)
                }
            } else if (!state.settings.tipDismissed) {
                item {
                    LiveCallTipCard(onDismiss = onDismissTip)
                }
            }

            if (state.needsCallConsentPrompt && !state.isListening && !state.settings.secondDeviceMode) {
                item {
                    CallConsentBanner(
                        isSpeakerphoneOn = state.isSpeakerphoneOn,
                        onConsentAndListen = onConfirmConsentAndListen
                    )
                }
            }

            // Live status indicators (Call, Speakerphone, Audio/NS, Floating HUD toggle)
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.callStatus != CallStatus.IDLE && !state.settings.secondDeviceMode) {
                        StatusBadgePill(
                            text = if (state.callStatus == CallStatus.ACTIVE) "Call Active" else "Ringing",
                            tint = EmeraldOk,
                            icon = Icons.Filled.Call
                        )
                    }
                    if (!state.settings.secondDeviceMode) {
                        StatusBadgePill(
                            text = if (state.isSpeakerphoneOn) "Speakerphone ON" else "Speakerphone OFF",
                            tint = if (state.isSpeakerphoneOn) EmeraldOk else AmberWarn,
                            icon = Icons.AutoMirrored.Filled.VolumeUp
                        )
                    } else {
                        StatusBadgePill(
                            text = "Screen Awake",
                            tint = TealAccent,
                            icon = Icons.Filled.Laptop
                        )
                    }
                    if (state.settings.audioEngineMode == AudioCaptureEngineMode.GEMINI_AUDIO_VAD &&
                        !state.effectsStatus.micSilencedByOs
                    ) {
                        val (audioLabel, audioTint) = when {
                            state.effectsStatus.waitingForMic -> "Waiting for mic..." to AmberWarn
                            state.isGenerating -> "Answering..." to TealAccent
                            state.effectsStatus.aecActive -> "AEC ON (Check Speaker)" to AmberWarn
                            state.isListening && state.effectsStatus.nsActive -> "Listening · NS ON" to EmeraldOk
                            state.isListening && state.settings.secondDeviceMode -> "2nd Device · Listening" to EmeraldOk
                            state.isListening -> "Listening to HR" to EmeraldOk
                            state.isHrServiceArmed -> "HR Mode Armed" to TealAccent
                            else -> "Mic Ready" to TealAccent
                        }
                        StatusBadgePill(
                            text = audioLabel,
                            tint = audioTint,
                            icon = Icons.Filled.GraphicEq
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (state.isHudVisible) TealContainer else SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (state.isHudVisible) TealAccent else BorderSubtle
                        ),
                        modifier = Modifier.clickable(onClick = onToggleHud)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = null,
                                tint = if (state.isHudVisible) TealAccent else TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = when {
                                    state.isHudVisible -> "HUD ON"
                                    state.hasOverlayPermission -> "Show HUD"
                                    else -> "Enable HUD"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.isHudVisible) TealAccent else TextSecondary
                            )
                        }
                    }
                }
            }

            item {
                ModeChipRow(
                    selectedMode = state.settings.answerMode,
                    onSelectMode = onSelectMode
                )
            }

            // Quick echo, noise filter, and Custom System Prompt toggles
            item {
                val customPromptActive = state.settings.customSystemPromptEnabled &&
                    state.settings.customSystemPrompt.isNotBlank()
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = state.settings.questionsOnly,
                        onClick = { onToggleQuestionsOnly(!state.settings.questionsOnly) },
                        label = { Text("Questions only", fontSize = 11.5.sp) },
                        colors = compactChipColors(),
                        border = compactChipBorder(state.settings.questionsOnly)
                    )
                    FilterChip(
                        selected = state.settings.ignoreOwnVoice,
                        onClick = { onToggleIgnoreOwnVoice(!state.settings.ignoreOwnVoice) },
                        label = { Text("Ignore my voice", fontSize = 11.5.sp) },
                        colors = compactChipColors(),
                        border = compactChipBorder(state.settings.ignoreOwnVoice)
                    )
                    FilterChip(
                        selected = customPromptActive,
                        onClick = { onToggleCustomPrompt(!customPromptActive) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = if (customPromptActive) TealAccent else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (customPromptActive) "Custom Prompt ON" else "Custom Prompt",
                                fontSize = 11.5.sp
                            )
                        },
                        colors = compactChipColors(),
                        border = compactChipBorder(customPromptActive)
                    )
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    ErrorBanner(message = state.errorMessage)
                }
            }

            item {
                TranscriptCard(
                    isListening = state.isListening && !state.effectsStatus.micSilencedByOs,
                    isSpeakingDetected = state.isSpeakingDetected && !state.effectsStatus.micSilencedByOs,
                    micLevel = if (state.effectsStatus.micSilencedByOs) 0f else state.micLevel,
                    status = if (state.effectsStatus.micSilencedByOs && !state.settings.secondDeviceMode) {
                        "Waiting for audio"
                    } else {
                        state.listenerStatus
                    },
                    partialText = state.partialTranscript,
                    lastQuestion = state.lastQuestion,
                    actionLabel = when {
                        state.isListening -> "Answer Now (Flush Speech)"
                        state.lastQuestion.isNotBlank() && !state.isGenerating -> "Get Answer Now"
                        else -> null
                    },
                    onManualAsk = {
                        if (state.isListening) {
                            onAskNow()
                        } else if (state.lastQuestion.isNotBlank()) {
                            onAskQuestion(state.lastQuestion, null)
                        }
                    }
                )
            }

            item {
                InstantAnswerCard(
                    answer = state.streamingAnswer,
                    isGenerating = state.isGenerating,
                    firstTokenMs = state.currentFirstTokenMs,
                    totalMs = state.currentTotalMs,
                    docsUsed = state.currentDocsUsed,
                    currentMode = state.settings.answerMode,
                    hasQuestion = state.lastQuestion.isNotBlank(),
                    onCopy = {
                        clipboard.setText(AnnotatedString(state.streamingAnswer))
                        onCopyFeedback("Answer copied")
                    },
                    onRegenerate = { mode ->
                        if (state.lastQuestion.isNotBlank()) {
                            onAskQuestion(state.lastQuestion, mode)
                        }
                    },
                    onClear = onClearAnswer
                )
            }

            if (state.history.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recent Q&A (${state.history.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextSecondary
                        )
                        TextButton(onClick = onClearHistory) {
                            Text("Clear", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                }

                items(
                    state.history.drop(if (state.streamingAnswer.isNotBlank() && !state.isGenerating) 1 else 0),
                    key = { it.id }
                ) { entry ->
                    HistoryCard(
                        entry = entry,
                        onCopy = {
                            clipboard.setText(AnnotatedString(entry.answer))
                            onCopyFeedback("Copied from history")
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(6.dp)) }
        }

        // Bottom dock: manual prompt + primary Start/Stop Listening button
        Surface(
            color = SurfaceCard,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualQuery,
                        onValueChange = { manualQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text("Or type a question to test...", color = TextMuted, fontSize = 14.sp)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealAccent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (manualQuery.isNotBlank()) {
                                    onAskQuestion(manualQuery, null)
                                    manualQuery = ""
                                }
                            }
                        )
                    )
                    IconButton(
                        onClick = {
                            if (manualQuery.isNotBlank()) {
                                onAskQuestion(manualQuery, null)
                                manualQuery = ""
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (manualQuery.isNotBlank()) TealAccent else SurfaceElevated)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Ask",
                            tint = if (manualQuery.isNotBlank()) Color(0xFF042F2E) else TextMuted
                        )
                    }
                }

                Button(
                    onClick = onToggleListening,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isListening) CoralStop else TealAccent,
                        contentColor = if (state.isListening) Color(0xFF4C0519) else Color(0xFF042F2E)
                    )
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            state.isListening -> "Stop Live Listening"
                            state.isHrServiceArmed -> "Listen Now (Armed)"
                            else -> "Start Live Listening"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveHeader(
    activeDocCount: Int,
    activeDocName: String?,
    modelId: String,
    engineMode: AudioCaptureEngineMode,
    roleContext: String,
    onOpenDocs: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Call Copilot",
                style = MaterialTheme.typography.headlineSmall
            )
            val engineLabel = if (engineMode == AudioCaptureEngineMode.GEMINI_AUDIO_VAD) "Audio VAD" else "STT"
            val subtitle = if (roleContext.isNotBlank()) {
                "$modelId · ${roleContext.trim().take(26)}"
            } else {
                "$modelId · $engineLabel"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (activeDocCount > 0) TealContainer else SurfaceElevated,
            border = BorderStroke(1.dp, if (activeDocCount > 0) TealAccent.copy(alpha = 0.5f) else BorderSubtle),
            modifier = Modifier.clickable(onClick = onOpenDocs)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Description,
                    contentDescription = null,
                    tint = if (activeDocCount > 0) TealAccent else TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = when {
                        activeDocCount == 0 -> "Add Resume"
                        activeDocCount == 1 -> activeDocName?.take(20) ?: "1 doc"
                        else -> "$activeDocCount docs active"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (activeDocCount > 0) TealAccent else TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StatusBadgePill(
    text: String,
    tint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            Text(text = text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = tint)
        }
    }
}

@Composable
private fun CallConsentBanner(
    isSpeakerphoneOn: Boolean,
    onConsentAndListen: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.16f)),
        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                Text(
                    text = if (isSpeakerphoneOn) {
                        "Live call detected (Speakerphone ON)"
                    } else {
                        "Live call detected — Turn on Speakerphone"
                    },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = TextPrimary
                )
            }
            Text(
                text = "Confirm that participants consent to live transcription before starting the microphone service.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Button(
                onClick = onConsentAndListen,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TealAccent,
                    contentColor = Color(0xFF042F2E)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("Consent & Start Listening", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SetupKeyBanner(onOpenSettings: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.14f)),
        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Filled.Key, contentDescription = null, tint = AmberWarn)
                Column {
                    Text(
                        text = "Add your free Gemini API key",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = TextPrimary
                    )
                    Text(
                        text = "Stored encrypted on your phone for 1–2s answers.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
            TextButton(onClick = onOpenSettings) {
                Text("Setup", color = AmberWarn, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DualCallModeToggleRow(
    hrEnabled: Boolean,
    hrArmed: Boolean,
    secondDeviceEnabled: Boolean,
    isListening: Boolean,
    missingHrPermissions: Boolean,
    onToggleHr: (Boolean) -> Unit,
    onToggleSecondDevice: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ModeToggleTile(
            modifier = Modifier.weight(1f),
            title = "HR Live Call",
            subtitle = when {
                isListening && hrEnabled -> "Active · HUD"
                hrArmed -> "Armed for call"
                hrEnabled && missingHrPermissions -> "Setup needed"
                else -> "SIM speakerphone"
            },
            dotColor = when {
                isListening && hrEnabled -> EmeraldOk
                hrArmed -> TealAccent
                hrEnabled -> AmberWarn
                else -> TextMuted
            },
            checked = hrEnabled,
            onCheckedChange = onToggleHr,
            onCardClick = { if (hrEnabled && missingHrPermissions) onOpenSettings() else onToggleHr(!hrEnabled) }
        )

        ModeToggleTile(
            modifier = Modifier.weight(1f),
            title = "2nd Device / Laptop Mode",
            subtitle = when {
                isListening && secondDeviceEnabled -> "Active · Awake"
                secondDeviceEnabled -> "ON · Awake"
                else -> "Bypass SIM calls"
            },
            dotColor = when {
                isListening && secondDeviceEnabled -> EmeraldOk
                secondDeviceEnabled -> TealAccent
                else -> TextMuted
            },
            checked = secondDeviceEnabled,
            onCheckedChange = onToggleSecondDevice,
            onCardClick = { onToggleSecondDevice(!secondDeviceEnabled) }
        )
    }
}

@Composable
private fun ModeToggleTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    dotColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onCardClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onCardClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) TealContainer.copy(alpha = 0.45f) else SurfaceCard
        ),
        border = BorderStroke(1.dp, if (checked) dotColor.copy(alpha = 0.7f) else BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.height(26.dp),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF042F2E),
                        checkedTrackColor = TealAccent,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = SurfaceElevated
                    )
                )
            }
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 2,
                lineHeight = 14.sp,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MicBlockedBanner(
    onSwitchToSecondDevice: () -> Unit,
    onOpenVoipInfo: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.14f)),
        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "OS blocked mic during SIM call — switch to Laptop/2nd Phone Mode or VoIP",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onSwitchToSecondDevice,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TealAccent,
                        contentColor = Color(0xFF042F2E)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Switch Mode", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                TextButton(
                    onClick = onOpenVoipInfo,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("VoIP Info", color = AmberWarn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun LiveCallTipCard(onDismiss: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = TealAccent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Use HR Live Call for SIM speakerphone calls (HUD floats over dialer), or 2nd Device / Laptop Mode when taking the interview on another device (screen stays awake, ignores SIM call pausing).",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ModeChipRow(
    selectedMode: AnswerMode,
    onSelectMode: (AnswerMode) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnswerMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            FilterChip(
                selected = selected,
                onClick = { onSelectMode(mode) },
                label = {
                    Text(
                        text = mode.label,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 13.sp
                    )
                },
                colors = compactChipColors(),
                border = compactChipBorder(selected),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun compactChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = SurfaceCard,
    labelColor = TextSecondary,
    selectedContainerColor = TealContainer,
    selectedLabelColor = TealAccent
)

@Composable
private fun compactChipBorder(selected: Boolean) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = BorderSubtle,
    selectedBorderColor = TealAccent
)

@Composable
private fun ErrorBanner(message: String) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CoralStop.copy(alpha = 0.14f)),
        border = BorderStroke(1.dp, CoralStop.copy(alpha = 0.5f))
    ) {
        Text(
            text = message,
            color = CoralStop,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun TranscriptCard(
    isListening: Boolean,
    isSpeakingDetected: Boolean,
    micLevel: Float,
    status: String,
    partialText: String,
    lastQuestion: String,
    actionLabel: String?,
    onManualAsk: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(
            1.dp,
            when {
                isSpeakingDetected -> EmeraldOk
                isListening -> TealAccent.copy(alpha = 0.6f)
                else -> BorderSubtle
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isListening) EmeraldOk else TextMuted)
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isListening) EmeraldOk else TextSecondary
                    )
                }
                VoiceLevelBars(level = micLevel, isActive = isListening)
            }

            if (partialText.isNotBlank()) {
                Text(
                    text = partialText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = TextSecondary
                )
            } else if (lastQuestion.isNotBlank()) {
                Text(
                    text = lastQuestion,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    text = if (isListening) {
                        "Listening continuously in background with VAD — speak or put the call on speaker..."
                    } else {
                        "Tap Start Live Listening below (stays active in Phone/Dialer app), or type a question."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }

            if (actionLabel != null) {
                TextButton(
                    onClick = onManualAsk,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(actionLabel, color = TealAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun InstantAnswerCard(
    answer: String,
    isGenerating: Boolean,
    firstTokenMs: Long?,
    totalMs: Long?,
    docsUsed: List<String>,
    currentMode: AnswerMode,
    hasQuestion: Boolean,
    onCopy: () -> Unit,
    onRegenerate: (AnswerMode) -> Unit,
    onClear: () -> Unit
) {
    val latencyLabel = remember(firstTokenMs, totalMs) { formatLatency(firstTokenMs, totalMs) }
    val formatted = remember(answer) { formatAnswerText(answer) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
        border = BorderStroke(1.dp, if (isGenerating) TealAccent else BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = TealAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Instant Answer",
                        style = MaterialTheme.typography.titleMedium,
                        color = TealAccent
                    )
                    if (isGenerating) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(14.dp),
                            strokeWidth = 2.dp,
                            color = TealAccent
                        )
                    }
                }
                if (latencyLabel.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = TealContainer
                    ) {
                        Text(
                            text = latencyLabel,
                            color = TealAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (answer.isNotBlank()) {
                Text(
                    text = formatted,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 25.sp
                )
            } else if (isGenerating) {
                Text(
                    text = "Streaming with Gemini Flash...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            } else {
                Text(
                    text = "Your real-time answer streams here and in the Floating HUD in ~1–2 seconds, grounded in any active resume or document.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }

            AnimatedVisibility(visible = docsUsed.isNotEmpty() && (answer.isNotBlank() || isGenerating)) {
                Text(
                    text = "Grounded in: ${docsUsed.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmeraldOk
                )
            }

            if (answer.isNotBlank() || hasQuestion) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (answer.isNotBlank()) {
                            IconButton(onClick = onCopy) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (hasQuestion) {
                            IconButton(onClick = { onRegenerate(currentMode) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Re-answer", tint = TextSecondary, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                    TextButton(onClick = onClear) {
                        Text("Clear", color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: QaEntry,
    onCopy: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val formatted = remember(entry.answer) { formatAnswerText(entry.answer) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = entry.question,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = if (expanded) 4 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = TextMuted, modifier = Modifier.size(15.dp))
                }
            }
            Text(
                text = formatted,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary.copy(alpha = 0.88f),
                maxLines = if (expanded) 80 else 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    entry.mode.label,
                    formatLatency(entry.firstTokenMs, entry.totalMs).takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                fontSize = 11.sp,
                color = TextMuted
            )
        }
    }
}
