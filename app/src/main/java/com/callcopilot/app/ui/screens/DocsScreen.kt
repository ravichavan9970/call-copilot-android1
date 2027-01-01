package com.callcopilot.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callcopilot.app.CopilotUiState
import com.callcopilot.app.data.DocumentItem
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

@Composable
fun DocsScreen(
    state: CopilotUiState,
    onPickDocument: () -> Unit,
    onToggleActive: (String, Boolean) -> Unit,
    onPreview: (DocumentItem) -> Unit,
    onDismissPreview: () -> Unit,
    onDelete: (String) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<DocumentItem?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Resume & Documents", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Upload PDF, DOCX, TXT, or MD files. Active documents stay private on your phone and guide every answer.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = TealContainer.copy(alpha = 0.6f)),
                border = BorderStroke(1.dp, TealAccent.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = null,
                        tint = TealAccent,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Upload Resume, Notes, or FAQ",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Supports text PDF, DOCX, TXT, and Markdown (up to 15 MB).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onPickDocument,
                        enabled = !state.isUploadingDoc,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TealAccent,
                            contentColor = Color(0xFF042F2E)
                        )
                    ) {
                        if (state.isUploadingDoc) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF042F2E)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Reading file...", fontWeight = FontWeight.Bold)
                        } else {
                            Text("Choose File", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (!state.errorMessage.isNullOrBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = CoralStop.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, CoralStop.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = state.errorMessage,
                        color = CoralStop,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (state.documents.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(28.dp)
                        )
                        Text("No documents uploaded yet", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                        Text(
                            text = "Upload your resume or project notes so Call Copilot answers with your real experience and metrics.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        } else {
            item {
                val activeCount = state.documents.count { it.isActive }
                Text(
                    text = "Saved files (${state.documents.size} total · $activeCount active)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(state.documents, key = { it.id }) { doc ->
                DocumentRowCard(
                    doc = doc,
                    onToggle = { onToggleActive(doc.id, it) },
                    onPreview = { onPreview(doc) },
                    onDelete = { pendingDelete = doc }
                )
            }
        }
    }

    pendingDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SurfaceElevated,
            title = { Text("Remove document?") },
            text = { Text("\"${doc.name}\" will be deleted from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(doc.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = CoralStop, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (state.previewDocTitle != null && state.previewDocText != null) {
        AlertDialog(
            onDismissRequest = onDismissPreview,
            containerColor = SurfaceElevated,
            title = {
                Text(
                    text = state.previewDocTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = state.previewDocText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        lineHeight = 19.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissPreview) {
                    Text("Close", color = TealAccent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun DocumentRowCard(
    doc: DocumentItem,
    onToggle: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, if (doc.isActive) EmeraldOk.copy(alpha = 0.45f) else BorderSubtle)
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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (doc.isActive) TealContainer else SurfaceElevated
                ) {
                    Text(
                        text = doc.extension.uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (doc.isActive) TealAccent else TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${doc.wordCount} words · ${if (doc.isActive) "Active" else "Off"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (doc.isActive) EmeraldOk else TextMuted
                    )
                }
                Switch(
                    checked = doc.isActive,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF042F2E),
                        checkedTrackColor = TealAccent,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = SurfaceElevated
                    )
                )
            }

            if (doc.preview.isNotBlank()) {
                Text(
                    text = doc.preview.replace("\n", " "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onPreview, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.Visibility, contentDescription = "Preview", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = CoralStop, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}
