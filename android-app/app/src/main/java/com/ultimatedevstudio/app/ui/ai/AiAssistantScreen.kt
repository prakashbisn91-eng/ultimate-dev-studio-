package com.ultimatedevstudio.app.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatedevstudio.app.core.ai.ChangeDecision
import com.ultimatedevstudio.app.core.ai.DiffLineType
import com.ultimatedevstudio.app.core.ai.PendingChangeReview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    onBack: () -> Unit,
    viewModel: AiAssistantViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showKeyDialog by remember { mutableStateOf(false) }

    val quickPrompts = listOf(
        "Explain Architecture" to "Explain the structure and entry points of this Android project.",
        "Fix Gradle / Build" to "Inspect my Gradle files and explain any dependency or build configuration issues.",
        "Security Review" to "Review this project for Android security risks and suggest concrete fixes.",
        "Write Unit Tests" to "Write JUnit 4 unit tests for the main logic in this project."
    )

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Gemini AI Assistant", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${state.modelName} • Safe Diff & Rollback",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (state.checkpoints.isNotEmpty()) {
                        IconButton(onClick = viewModel::rollbackLatestCheckpoint) {
                            Icon(Icons.Default.History, contentDescription = "Rollback Last Checkpoint")
                        }
                    }
                    IconButton(onClick = { showKeyDialog = true }) {
                        Icon(Icons.Default.Key, contentDescription = "Configure Gemini API Key")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Explicit Consent Gate
            Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Grant Project File Access", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Off by default — source code is only sent to Gemini when enabled.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.projectAccessGranted,
                        onCheckedChange = viewModel::setProjectAccessConsent
                    )
                }
            }

            state.statusNotice?.let { notice ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickPrompts) { (label, prompt) ->
                    AssistChip(onClick = { viewModel.sendPrompt(prompt) }, label = { Text(label) })
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.pendingReviews, key = { it.id }) { review ->
                    ProposedChangeCard(
                        review = review,
                        onAccept = { viewModel.acceptChange(review.id) },
                        onReject = { viewModel.rejectChange(review.id) }
                    )
                }

                items(state.messages, key = { it.id }) { msg ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (msg.isUser) "You" else "Gemini",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.promptInput,
                    onValueChange = viewModel::updatePrompt,
                    placeholder = { Text("Ask Gemini to explain, refactor, or add a feature...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 3
                )
                IconButton(
                    onClick = { viewModel.sendPrompt() },
                    enabled = state.promptInput.isNotBlank() && !state.isLoading
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("Gemini API Configuration") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Your API key is kept locally on-device and sent only via the x-goog-api-key header.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = state.apiKey,
                        onValueChange = viewModel::updateApiKey,
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = state.modelName,
                        onValueChange = viewModel::updateModelName,
                        label = { Text("Model (e.g. gemini-2.5-flash)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showKeyDialog = false }) { Text("Save") } }
        )
    }
}

@Composable
private fun ProposedChangeCard(
    review: PendingChangeReview,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "${if (review.isNewFile) "[NEW] " else "[EDIT] "}${review.change.relativePath}",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(review.change.purpose, style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0D1117))
                    .padding(8.dp)
            ) {
                review.diffLines.take(24).forEach { line ->
                    val prefix = when (line.type) {
                        DiffLineType.ADDED -> "+ "
                        DiffLineType.REMOVED -> "- "
                        DiffLineType.UNCHANGED -> "  "
                    }
                    val color = when (line.type) {
                        DiffLineType.ADDED -> Color(0xFF3FB950)
                        DiffLineType.REMOVED -> Color(0xFFF85149)
                        DiffLineType.UNCHANGED -> Color(0xFF8B949E)
                    }
                    Text(
                        text = "$prefix${line.text}",
                        color = color,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            when (review.status) {
                ChangeDecision.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAccept) { Text("Accept & Apply") }
                    OutlinedButton(onClick = onReject) { Text("Reject") }
                }
                ChangeDecision.APPLIED -> Text("Applied (Checkpoint saved)", color = Color(0xFF3FB950), style = MaterialTheme.typography.labelMedium)
                ChangeDecision.REJECTED -> Text("Rejected", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
