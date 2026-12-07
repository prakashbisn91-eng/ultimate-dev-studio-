package com.ultimatedevstudio.app.ui.ai

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.ai.AiChatMessage
import com.ultimatedevstudio.app.core.ai.ChangeDecision
import com.ultimatedevstudio.app.core.ai.CheckpointRecord
import com.ultimatedevstudio.app.core.ai.GeminiApiClient
import com.ultimatedevstudio.app.core.ai.PendingChangeReview
import com.ultimatedevstudio.app.core.ai.ProjectContextBuilder
import com.ultimatedevstudio.app.core.ai.SafeCodePatchEngine
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class AiAssistantUiState(
    val project: ProjectEntity? = null,
    val apiKey: String = "",
    val modelName: String = "gemini-2.5-flash",
    val projectAccessGranted: Boolean = false,
    val promptInput: String = "",
    val isLoading: Boolean = false,
    val messages: List<AiChatMessage> = emptyList(),
    val pendingReviews: List<PendingChangeReview> = emptyList(),
    val checkpoints: List<CheckpointRecord> = emptyList(),
    val statusNotice: String? = null
)

@HiltViewModel
class AiAssistantViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val projectDao: ProjectDao,
    private val contextBuilder: ProjectContextBuilder,
    private val geminiClient: GeminiApiClient,
    private val patchEngine: SafeCodePatchEngine
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId)
            _uiState.update { it.copy(project = project) }
        }
    }

    fun updateApiKey(key: String) {
        _uiState.update { it.copy(apiKey = key) }
    }

    fun updateModelName(model: String) {
        _uiState.update { it.copy(modelName = model) }
    }

    fun setProjectAccessConsent(granted: Boolean) {
        _uiState.update {
            it.copy(
                projectAccessGranted = granted,
                statusNotice = if (granted) "Project context sharing enabled for this session."
                else "Project context sharing disabled; only your prompt text is sent."
            )
        }
    }

    fun updatePrompt(text: String) {
        _uiState.update { it.copy(promptInput = text) }
    }

    fun sendPrompt(overridePrompt: String? = null) {
        val state = _uiState.value
        val prompt = (overridePrompt ?: state.promptInput).trim()
        if (prompt.isEmpty() || state.isLoading) return

        val project = state.project
        _uiState.update {
            it.copy(
                promptInput = "",
                isLoading = true,
                statusNotice = null,
                messages = it.messages + AiChatMessage(UUID.randomUUID().toString(), isUser = true, text = prompt)
            )
        }

        viewModelScope.launch {
            val ctx = if (state.projectAccessGranted && project != null) {
                withContext(Dispatchers.IO) {
                    contextBuilder.buildContextSummary(File(project.rootPath))
                }
            } else null

            geminiClient.askGemini(state.apiKey, state.modelName, prompt, ctx)
                .onSuccess { reply ->
                    val reviews = if (project != null) {
                        withContext(Dispatchers.IO) {
                            reply.proposedChanges.mapNotNull { change ->
                                runCatching {
                                    patchEngine.buildReview(File(project.rootPath), change)
                                }.getOrNull()
                            }
                        }
                    } else emptyList()

                    _uiState.update { cur ->
                        cur.copy(
                            isLoading = false,
                            messages = cur.messages + AiChatMessage(
                                UUID.randomUUID().toString(),
                                isUser = false,
                                text = reply.explanationText
                            ),
                            pendingReviews = reviews + cur.pendingReviews
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { cur ->
                        cur.copy(
                            isLoading = false,
                            messages = cur.messages + AiChatMessage(
                                UUID.randomUUID().toString(),
                                isUser = false,
                                text = "Error: ${err.message ?: "Request failed."}"
                            )
                        )
                    }
                }
        }
    }

    fun acceptChange(reviewId: String) {
        val project = _uiState.value.project ?: return
        val review = _uiState.value.pendingReviews.firstOrNull { it.id == reviewId } ?: return
        viewModelScope.launch {
            runCatching {
                val cpDir = File(context.filesDir, "checkpoints/${project.id}")
                withContext(Dispatchers.IO) {
                    patchEngine.applyWithCheckpoint(File(project.rootPath), cpDir, review.change)
                }
            }.onSuccess { checkpoint ->
                projectDao.touchLastModified(project.id, System.currentTimeMillis())
                _uiState.update { state ->
                    state.copy(
                        pendingReviews = state.pendingReviews.map {
                            if (it.id == reviewId) it.copy(status = ChangeDecision.APPLIED) else it
                        },
                        checkpoints = listOf(checkpoint) + state.checkpoints,
                        statusNotice = "Applied ${review.change.relativePath} (Checkpoint ${checkpoint.checkpointId.take(14)} saved)."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusNotice = "Apply failed: ${err.message}") }
            }
        }
    }

    fun rejectChange(reviewId: String) {
        _uiState.update { state ->
            state.copy(
                pendingReviews = state.pendingReviews.map {
                    if (it.id == reviewId) it.copy(status = ChangeDecision.REJECTED) else it
                }
            )
        }
    }

    fun rollbackLatestCheckpoint() {
        val project = _uiState.value.project ?: return
        val latest = _uiState.value.checkpoints.firstOrNull() ?: return
        viewModelScope.launch {
            val cpDir = File(context.filesDir, "checkpoints/${project.id}")
            val res = withContext(Dispatchers.IO) {
                patchEngine.rollbackCheckpoint(File(project.rootPath), cpDir, latest.checkpointId)
            }
            res.onSuccess {
                _uiState.update { state ->
                    state.copy(
                        checkpoints = state.checkpoints.drop(1),
                        statusNotice = "Rolled back checkpoint ${latest.checkpointId.take(14)}."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusNotice = "Rollback failed: ${err.message}") }
            }
        }
    }
}
