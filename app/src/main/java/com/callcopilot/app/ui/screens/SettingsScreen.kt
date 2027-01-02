package com.callcopilot.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callcopilot.app.CopilotUiState
import com.callcopilot.app.data.AnswerLanguage
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AppSettings
import com.callcopilot.app.data.AudioCaptureEngineMode
import com.callcopilot.app.data.GeminiModelPreset
import com.callcopilot.app.data.SpeechLanguage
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
fun SettingsScreen(
    state: CopilotUiState,
    onSave: (AppSettings) -> Unit,
    onSaveCustomPrompt: (prompt: String, enabled: Boolean) -> Unit,
    onTestConnection: (apiKey: String, modelId: String) -> Unit,
    onToggleHrLiveCallMode: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestPhonePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onGrantAllMissingPermissions: () -> Unit
) {
    val context = LocalContext.current
    val initial = state.settings

    var apiKey by remember(initial.apiKey) { mutableStateOf(initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var modelId by remember(initial.modelId) { mutableStateOf(initial.modelId) }
    var customModelMode by remember(initial.modelId) {
        mutableStateOf(GeminiModelPreset.findById(initial.modelId) == null)
    }
    var answerMode by remember(initial.answerMode) { mutableStateOf(initial.answerMode) }
    var answerLanguage by remember(initial.answerLanguage) { mutableStateOf(initial.answerLanguage) }
    var speechLanguage by remember(initial.speechLanguage) { mutableStateOf(initial.speechLanguage) }
    var silenceTimeoutMs by remember(initial.silenceTimeoutMs) { mutableLongStateOf(initial.silenceTimeoutMs) }
    var autoAnswer by remember(initial.autoAnswer) { mutableStateOf(initial.autoAnswer) }
    var customRole by remember(initial.customRoleContext) { mutableStateOf(initial.customRoleContext) }
    var customSystemPrompt by remember(initial.customSystemPrompt) { mutableStateOf(initial.customSystemPrompt) }
    var customSystemPromptEnabled by remember(initial.customSystemPromptEnabled) {
        mutableStateOf(initial.customSystemPromptEnabled)
    }

    var audioEngineMode by remember(initial.audioEngineMode) { mutableStateOf(initial.audioEngineMode) }
    var enableNoiseSuppressor by remember(initial.enableNoiseSuppressor) { mutableStateOf(initial.enableNoiseSuppressor) }
    var enableAecAndNs by remember(initial.enableAecAndNs) { mutableStateOf(initial.enableAecAndNs) }
    var questionsOnly by remember(initial.questionsOnly) { mutableStateOf(initial.questionsOnly) }
    var ignoreOwnVoice by remember(initial.ignoreOwnVoice) { mutableStateOf(initial.ignoreOwnVoice) }
    var autoDetectCalls by remember(initial.autoDetectCalls) { mutableStateOf(initial.autoDetectCalls) }
    var autoPauseOnCallEnd by remember(initial.autoPauseOnCallEnd) { mutableStateOf(initial.autoPauseOnCallEnd) }
    var floatingHudEnabled by remember(initial.floatingHudEnabled) { mutableStateOf(initial.floatingHudEnabled) }
    var showVoipDialog by remember { mutableStateOf(false) }

    val allChecklistGranted = state.hasMicPermission &&
        state.hasPhoneStatePermission &&
        state.hasNotificationPermission &&
        state.hasOverlayPermission

    if (showVoipDialog) {
        VoipBlueprintDialog(onDismiss = { showVoipDialog = false })
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Set up HR Live Call Mode, permissions, speakerphone audio tuning, and Gemini Flash.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Real Working HR Live Call Mode + 4-Permission Setup Checklist
        item {
            SettingsCard(title = "HR Live Call Mode", icon = Icons.Filled.Call) {
                SettingSwitchRow(
                    title = "HR Live Call Mode",
                    subtitle = when {
                        state.isListening && initial.hrLiveCallMode ->
                            "Active — listening to HR & streaming answers to Floating HUD."
                        state.isHrServiceArmed ->
                            "Armed in foreground standby — starts automatically as soon as an HR call connects."
                        initial.hrLiveCallMode ->
                            "ON — grant missing permissions below to arm standby service."
                        else ->
                            "Arms the mic foreground service & draggable HUD for speakerphone HR calls."
                    },
                    checked = initial.hrLiveCallMode,
                    onCheckedChange = onToggleHrLiveCallMode
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (allChecklistGranted) {
                            "Setup Checklist — All Ready ✓"
                        } else {
                            "Setup Checklist"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (allChecklistGranted) EmeraldOk else TextPrimary
                    )

                    PermissionChecklistRow(
                        label = "Microphone (RECORD_AUDIO)",
                        detail = "Captures speakerphone HR voice with VAD",
                        granted = state.hasMicPermission,
                        onGrant = onRequestMicPermission
                    )
                    PermissionChecklistRow(
                        label = "Call Detection (READ_PHONE_STATE)",
                        detail = "Detects incoming/active/ended cellular calls",
                        granted = state.hasPhoneStatePermission,
                        onGrant = onRequestPhonePermission
                    )
                    PermissionChecklistRow(
                        label = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "Notifications (POST_NOTIFICATIONS)"
                        } else {
                            "Notifications (Auto-granted < Android 13)"
                        },
                        detail = "Visible listening status & Pause/HUD controls",
                        granted = state.hasNotificationPermission,
                        onGrant = onRequestNotificationPermission
                    )
                    PermissionChecklistRow(
                        label = "Floating HUD (SYSTEM_ALERT_WINDOW)",
                        detail = "Shows draggable live answers over Phone app",
                        granted = state.hasOverlayPermission,
                        onGrant = onOpenOverlaySettings
                    )

                    if (!allChecklistGranted) {
                        Button(
                            onClick = onGrantAllMissingPermissions,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TealAccent,
                                contentColor = Color(0xFF042F2E)
                            ),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Text("Grant Missing Permissions", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            val appInfo = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(appInfo)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text("App Info (Set Battery → Unrestricted)", color = TextSecondary, fontSize = 12.sp)
                }

                Text(
                    text = "Tip: Android 14+ requires arming the mic foreground service before switching to the Phone app. Keep HR Live Call Mode ON before your call and tap Speakerphone when it connects.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Gemini API Key section
        item {
            SettingsCard(title = "Gemini API Key", icon = Icons.Filled.Key) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Paste API key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showKey) "Hide key" else "Show key",
                                tint = TextSecondary
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                )
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("Get free key", color = TealAccent, fontSize = 13.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = TealAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = { onTestConnection(apiKey, modelId) },
                        enabled = !state.isTestingKey,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TealAccent.copy(alpha = 0.6f))
                    ) {
                        if (state.isTestingKey) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = TealAccent)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Test Key", color = TealAccent, fontSize = 13.sp)
                    }
                }

                state.connectionTestResult?.let { result ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (result.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (result.ok) EmeraldOk else CoralStop,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = result.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (result.ok) EmeraldOk else CoralStop
                        )
                    }
                }

                Text(
                    text = "Encrypted with Android Keystore and stored only on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Custom System Prompt (Highest-Priority Persona & Rules)
        item {
            SettingsCard(title = "Custom System Prompt", icon = Icons.Filled.AutoAwesome) {
                SettingSwitchRow(
                    title = "Use custom system prompt",
                    subtitle = "Sent to Gemini as the top-priority system_instruction on every turn — overrides default persona, tone, length, and format.",
                    checked = customSystemPromptEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && customSystemPrompt.isBlank()) {
                            customSystemPromptEnabled = true
                        } else {
                            customSystemPromptEnabled = enabled
                            onSaveCustomPrompt(customSystemPrompt, enabled)
                        }
                    }
                )

                OutlinedTextField(
                    value = customSystemPrompt,
                    onValueChange = { customSystemPrompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 7,
                    label = { Text("Custom prompt / system instruction") },
                    placeholder = {
                        Text(
                            "e.g. You are a senior Java Backend Engineer. Answer strictly in 3 crisp bullet points, focus on Spring Boot & AWS, no greetings or filler.",
                            color = TextMuted,
                            fontSize = 12.5.sp
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${customSystemPrompt.trim().length} chars",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (customSystemPrompt.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    customSystemPrompt = ""
                                    customSystemPromptEnabled = false
                                    onSaveCustomPrompt("", false)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Clear", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val shouldEnable = when {
                                    customSystemPrompt.isBlank() -> false
                                    customSystemPromptEnabled -> true
                                    initial.customSystemPrompt.isBlank() -> true
                                    else -> false
                                }
                                customSystemPromptEnabled = shouldEnable
                                onSaveCustomPrompt(customSystemPrompt, shouldEnable)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TealAccent.copy(alpha = 0.7f)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Save Prompt", color = TealAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                    }
                }

                if (customSystemPromptEnabled && customSystemPrompt.isBlank()) {
                    Text(
                        text = "Type your custom prompt above and tap Save Prompt to activate it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarn
                    )
                }

                Text(
                    text = "Quick toggle is also available on the Live screen. Your uploaded resume and role/context remain attached unless overridden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Real-Time Audio Engine & Noise Handling
        item {
            SettingsCard(title = "Real-Time Audio & Echo/VAD", icon = Icons.Filled.GraphicEq) {
                AudioCaptureEngineMode.entries.forEach { engine ->
                    val selected = audioEngineMode == engine
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { audioEngineMode = engine }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { audioEngineMode = engine },
                            colors = RadioButtonDefaults.colors(selectedColor = TealAccent, unselectedColor = TextMuted)
                        )
                        Column {
                            Text(engine.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(engine.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                SettingSwitchRow(
                    title = "Hardware NoiseSuppressor",
                    subtitle = "Recommended ON. Filters background fan/room noise while keeping HR speech clear.",
                    checked = enableNoiseSuppressor,
                    onCheckedChange = { enableNoiseSuppressor = it }
                )

                SettingSwitchRow(
                    title = "Hardware AEC (Echo Canceler)",
                    subtitle = "LEAVE OFF for speakerphone calls if it erases the HR's voice from the speaker. Enable only when testing with headphones or speaking close to the mic.",
                    checked = enableAecAndNs,
                    onCheckedChange = { enableAecAndNs = it }
                )

                SettingSwitchRow(
                    title = "Questions only (skip noise/small talk)",
                    subtitle = "Gemini returns [SKIP] for silence, filler, or non-questions.",
                    checked = questionsOnly,
                    onCheckedChange = { questionsOnly = it }
                )

                SettingSwitchRow(
                    title = "Ignore my own voice (echo guard)",
                    subtitle = "Prioritizes incoming caller questions and skips brief acknowledgements.",
                    checked = ignoreOwnVoice,
                    onCheckedChange = { ignoreOwnVoice = it }
                )

                SettingSwitchRow(
                    title = "Auto-answer after pause",
                    subtitle = "Automatically triggers Gemini streaming when the HR finishes speaking.",
                    checked = autoAnswer,
                    onCheckedChange = { autoAnswer = it }
                )

                Column {
                    Text(
                        text = "VAD silence timeout: ${String.format("%.1f", silenceTimeoutMs / 1000.0)}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Slider(
                        value = silenceTimeoutMs.toFloat(),
                        onValueChange = { silenceTimeoutMs = it.toLong() },
                        valueRange = 650f..2500f,
                        colors = SliderDefaults.colors(
                            thumbColor = TealAccent,
                            activeTrackColor = TealAccent,
                            inactiveTrackColor = SurfaceElevated
                        )
                    )
                }
            }
        }

        // Call Automation & Floating Overlay Behavior
        item {
            SettingsCard(title = "Call Behavior & Floating HUD", icon = Icons.Filled.Layers) {
                SettingSwitchRow(
                    title = "Auto-detect live phone calls",
                    subtitle = "Uses TelephonyCallback / PhoneStateListener to detect calls & speakerphone.",
                    checked = autoDetectCalls,
                    onCheckedChange = { autoDetectCalls = it }
                )

                SettingSwitchRow(
                    title = "Auto-pause when call ends",
                    subtitle = "Keeps history/HUD summary while releasing the mic (stays armed if HR Mode is ON).",
                    checked = autoPauseOnCallEnd,
                    onCheckedChange = { autoPauseOnCallEnd = it }
                )

                SettingSwitchRow(
                    title = "Show Floating HUD over Phone app",
                    subtitle = "Compact draggable card with live HR transcript, streaming answer, Mute & Close controls.",
                    checked = floatingHudEnabled,
                    onCheckedChange = { floatingHudEnabled = it }
                )
            }
        }

        // Model selection
        item {
            SettingsCard(title = "Gemini Flash Model") {
                GeminiModelPreset.entries.forEach { preset ->
                    val selected = !customModelMode && modelId.equals(preset.modelId, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                customModelMode = false
                                modelId = preset.modelId
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                customModelMode = false
                                modelId = preset.modelId
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = TealAccent, unselectedColor = TextMuted)
                        )
                        Column {
                            Text(preset.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(preset.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { customModelMode = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = customModelMode,
                        onClick = { customModelMode = true },
                        colors = RadioButtonDefaults.colors(selectedColor = TealAccent, unselectedColor = TextMuted)
                    )
                    Text("Custom model ID", style = MaterialTheme.typography.bodyMedium)
                }

                if (customModelMode) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("e.g. gemini-3.5-flash-lite", color = TextMuted) },
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors()
                    )
                }

                Text(
                    text = "Tip: Gemini Live API WebSocket has strict free-tier limits (5 RPM / 20 RPD). Using SSE audio streaming with Flash-Lite gives far more free-tier calls at ~1–2s.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Answer Mode
        item {
            SettingsCard(title = "Default Answer Format") {
                AnswerMode.entries.forEach { mode ->
                    val selected = answerMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { answerMode = mode }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { answerMode = mode },
                            colors = RadioButtonDefaults.colors(selectedColor = TealAccent, unselectedColor = TextMuted)
                        )
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(mode.shortDescription, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Languages & Role Context
        item {
            SettingsCard(title = "Languages & Role Context") {
                Text("Answer language", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnswerLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = answerLanguage == lang,
                            onClick = { answerLanguage = lang },
                            label = { Text(lang.label, fontSize = 12.sp) },
                            colors = chipColors(),
                            border = chipBorder(answerLanguage == lang)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text("SpeechRecognizer language (fallback mode)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeechLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = speechLanguage == lang,
                            onClick = { speechLanguage = lang },
                            label = { Text(lang.label, fontSize = 12.sp) },
                            colors = chipColors(),
                            border = chipBorder(speechLanguage == lang)
                        )
                    }
                }

                OutlinedTextField(
                    value = customRole,
                    onValueChange = { customRole = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    label = { Text("Optional role / context") },
                    placeholder = {
                        Text("e.g. Java / Android Developer interview prep", color = TextMuted, fontSize = 13.sp)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors()
                )
            }
        }

        item {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            apiKey = apiKey.trim(),
                            modelId = modelId.trim().ifBlank { GeminiModelPreset.FLASH_35_LITE.modelId },
                            answerMode = answerMode,
                            answerLanguage = answerLanguage,
                            speechLanguage = speechLanguage,
                            silenceTimeoutMs = silenceTimeoutMs,
                            autoAnswer = autoAnswer,
                            customRoleContext = customRole.trim(),
                            customSystemPrompt = customSystemPrompt.trim(),
                            customSystemPromptEnabled = customSystemPromptEnabled && customSystemPrompt.isNotBlank(),
                            audioEngineMode = audioEngineMode,
                            enableNoiseSuppressor = enableNoiseSuppressor,
                            enableAecAndNs = enableAecAndNs,
                            questionsOnly = questionsOnly,
                            ignoreOwnVoice = ignoreOwnVoice,
                            autoDetectCalls = autoDetectCalls,
                            autoPauseOnCallEnd = autoPauseOnCallEnd,
                            floatingHudEnabled = floatingHudEnabled
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TealAccent,
                    contentColor = Color(0xFF042F2E)
                )
            ) {
                Text("Save Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = TealAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Privacy & transparency: Call Copilot runs a visible foreground microphone notification and standard draggable HUD—no hidden recording or proctoring evasion. Uploaded resumes and your API key remain local on this device.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(
                        onClick = { showVoipDialog = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = TealAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "VoIP / WebRTC Architecture Info",
                            color = TealAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    label: String,
    detail: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (granted) EmeraldOk else AmberWarn,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(16.dp)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (granted) TextPrimary else AmberWarn
                )
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }
        if (granted) {
            Text("✓ Ready", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = EmeraldOk)
        } else {
            OutlinedButton(
                onClick = onGrant,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("Grant", color = AmberWarn, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun VoipBlueprintDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Text("In-App VoIP / WebRTC Architecture Blueprint", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Why cellular calls need speakerphone:",
                    style = MaterialTheme.typography.titleSmall,
                    color = TealAccent
                )
                Text(
                    text = "Android 10+ blocks third-party apps from reading VOICE_CALL / VOICE_DOWNLINK on regular SIM calls. To capture clean remote audio without speakerphone, echo, or OEM call-mic silencing, place calls inside the app over VoIP / WebRTC (e.g., LiveKit, Twilio Voice, or Agora).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Dual-track pipeline:",
                    style = MaterialTheme.typography.titleSmall,
                    color = TealAccent
                )
                Text(
                    text = "• remoteAudioTrack → HR / caller voice ONLY (zero echo, zero self-voice)\n• localAudioTrack → your own mic only\n• Optional SIP / PSTN bridge on your backend to dial regular cellular phone numbers\n• Pipe remote PCM16 frames directly into VoiceActivityDetector → GeminiClient.streamAudioAnswer()",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary.copy(alpha = 0.9f)
                )
                Text(
                    text = "Because VoIP requires a paid SIP/WebRTC server account, cellular speakerphone HR Live Call Mode with NoiseSuppressor + VAD stays the default.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TealAccent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF042F2E),
                checkedTrackColor = TealAccent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceElevated
            )
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = TealAccent, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun textFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TealAccent,
    unfocusedBorderColor = BorderSubtle,
    focusedContainerColor = SurfaceElevated,
    unfocusedContainerColor = SurfaceElevated,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary
)

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = SurfaceElevated,
    labelColor = TextSecondary,
    selectedContainerColor = TealContainer,
    selectedLabelColor = TealAccent
)

@Composable
private fun chipBorder(selected: Boolean) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = BorderSubtle,
    selectedBorderColor = TealAccent
)
