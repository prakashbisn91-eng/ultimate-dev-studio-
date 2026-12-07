package com.ultimatedevstudio.app.ui.git

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import com.ultimatedevstudio.app.core.git.GitHubApiClient
import com.ultimatedevstudio.app.core.git.GitHubCommitSummary
import com.ultimatedevstudio.app.core.importer.SafeZipProjectImporter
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
import java.io.FileInputStream
import java.util.UUID
import javax.inject.Inject

data class GitHubUiState(
    val owner: String = "",
    val repo: String = "",
    val branch: String = "main",
    val token: String = "",
    val isLoading: Boolean = false,
    val commits: List<GitHubCommitSummary> = emptyList(),
    val statusMessage: String? = null
)

@HiltViewModel
class GitHubViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gitHubClient: GitHubApiClient,
    private val zipImporter: SafeZipProjectImporter,
    private val projectDao: ProjectDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(GitHubUiState())
    val uiState: StateFlow<GitHubUiState> = _uiState.asStateFlow()

    fun updateOwner(v: String) = _uiState.update { it.copy(owner = v) }
    fun updateRepo(v: String) = _uiState.update { it.copy(repo = v) }
    fun updateBranch(v: String) = _uiState.update { it.copy(branch = v) }
    fun updateToken(v: String) = _uiState.update { it.copy(token = v) }

    fun loadCommits() {
        val s = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            gitHubClient.fetchRecentCommits(s.owner, s.repo, s.branch, s.token.ifBlank { null })
                .onSuccess { list ->
                    _uiState.update { it.copy(isLoading = false, commits = list, statusMessage = "Loaded ${list.size} commits.") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, statusMessage = err.message) }
                }
        }
    }

    fun cloneAndImport(onImported: (String) -> Unit) {
        val s = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = "Downloading repository archive...") }
            val tempZip = File(context.cacheDir, "gh_${System.currentTimeMillis()}.zip")
            val dl = gitHubClient.downloadRepositoryZip(s.owner, s.repo, s.branch, s.token.ifBlank { null }, tempZip)
            dl.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, statusMessage = err.message) }
                return@launch
            }

            runCatching {
                val id = UUID.randomUUID().toString()
                val destDir = File(File(context.filesDir, "projects"), id)
                val report = withContext(Dispatchers.IO) {
                    FileInputStream(tempZip).use { fis ->
                        zipImporter.extractAndInspect(fis, destDir, s.repo.ifBlank { "GitHubRepo" })
                    }
                }
                tempZip.delete()
                val now = System.currentTimeMillis()
                projectDao.upsertProject(
                    ProjectEntity(
                        id = id,
                        name = report.projectName,
                        rootPath = report.rootPath,
                        projectType = report.detectedType.label,
                        applicationId = report.applicationId,
                        lastModifiedEpochMs = now,
                        createdAtEpochMs = now,
                        lastBuildStatus = if (report.isBuildableAndroidProject) "CLONED" else "NEEDS_FIX",
                        gitRemoteUrl = "https://github.com/${s.owner.trim()}/${s.repo.trim()}"
                    )
                )
                id
            }.onSuccess { id ->
                _uiState.update { it.copy(isLoading = false, statusMessage = "Repository imported successfully.") }
                onImported(id)
            }.onFailure { err ->
                tempZip.delete()
                _uiState.update { it.copy(isLoading = false, statusMessage = err.message) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubScreen(
    onBack: () -> Unit,
    onProjectImported: (String) -> Unit,
    viewModel: GitHubViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("GitHub Integration") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            OutlinedTextField(value = state.owner, onValueChange = viewModel::updateOwner, label = { Text("Owner / Organization") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.repo, onValueChange = viewModel::updateRepo, label = { Text("Repository Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.branch, onValueChange = viewModel::updateBranch, label = { Text("Branch (default: main)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = state.token,
                onValueChange = viewModel::updateToken,
                label = { Text("GitHub Token (optional for public repos)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.cloneAndImport(onProjectImported) },
                    enabled = !state.isLoading && state.owner.isNotBlank() && state.repo.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("Clone & Import") }
                OutlinedButton(
                    onClick = viewModel::loadCommits,
                    enabled = !state.isLoading && state.owner.isNotBlank() && state.repo.isNotBlank()
                ) { Text("Commits") }
            }

            state.statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(modifier = Modifier.height(4.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(state.commits, key = { it.sha }) { c ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${c.sha} • ${c.author}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            Text(c.message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
