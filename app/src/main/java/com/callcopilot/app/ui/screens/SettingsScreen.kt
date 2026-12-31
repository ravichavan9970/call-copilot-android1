package com.callcopilot.app.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import com.callcopilot.app.MainUiState
import com.callcopilot.app.data.AnswerLanguage
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AppSettings
import com.callcopilot.app.data.GeminiModelPreset
import com.callcopilot.app.data.SpeechLanguage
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
    state: MainUiState,
    onSave: (AppSettings) -> Unit,
    onTestConnection: (apiKey: String, modelId: String) -> Unit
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
                    text = "Configure your Gemini Flash API key, response style, and speech settings.",
                    style = MaterialTheme.typography.bodySmall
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TealAccent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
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
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = TealAccent, modifier = Modifier.size(14.dp))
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
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealAccent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }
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

        // Languages
        item {
            SettingsCard(title = "Languages") {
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
                Text("Listening language (Speech-to-Text)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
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
            }
        }

        // Listening behavior & Role context
        item {
            SettingsCard(title = "Listening & Role Context") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-answer after pause", style = MaterialTheme.typography.bodyMedium)
                        Text("Automatically sends speech to Gemini when speaker pauses.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = autoAnswer,
                        onCheckedChange = { autoAnswer = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF042F2E),
                            checkedTrackColor = TealAccent,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = SurfaceElevated
                        )
                    )
                }

                Column {
                    Text(
                        text = "Pause sensitivity: ${String.format("%.1f", silenceTimeoutMs / 1000.0)}s",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Slider(
                        value = silenceTimeoutMs.toFloat(),
                        onValueChange = { silenceTimeoutMs = it.toLong() },
                        valueRange = 800f..2500f,
                        colors = SliderDefaults.colors(
                            thumbColor = TealAccent,
                            activeTrackColor = TealAccent,
                            inactiveTrackColor = SurfaceElevated
                        )
                    )
                }

                OutlinedTextField(
                    value = customRole,
                    onValueChange = { customRole = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    label = { Text("Optional role / context") },
                    placeholder = {
                        Text("e.g. Android Developer interview prep, or SaaS sales call", color = TextMuted, fontSize = 13.sp)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TealAccent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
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
                            customRoleContext = customRole.trim()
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
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = TealAccent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Privacy & Android audio note: All uploaded resumes and your API key stay stored locally on this phone. Requests go directly to Google's Gemini API. Because Android blocks internal call audio capture, use speakerphone or external audio and follow applicable consent laws.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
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
