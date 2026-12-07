package com.ultimatedevstudio.app.ui.updater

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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import com.ultimatedevstudio.app.core.updater.AppReleaseMetadata
import com.ultimatedevstudio.app.core.updater.BackupSnapshotInfo
import com.ultimatedevstudio.app.core.updater.ProjectBackupManager
import com.ultimatedevstudio.app.core.updater.UpdateCompatibilityChecker
import com.ultimatedevstudio.app.core.updater.UpdateCompatibilityReport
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
import javax.inject.Inject

data class AppUpdateUiState(
    val project: ProjectEntity? = null,
    val previousAppId: String = "",
    val previousVersionCode: String = "1",
    val newVersionCode: String = "2",
    val newVersionName: String = "1.1.0",
    val report: UpdateCompatibilityReport? = null,
    val snapshots: List<BackupSnapshotInfo> = emptyList(),
    val statusMessage: String? = null
)

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val projectDao: ProjectDao,
    private val checker: UpdateCompatibilityChecker,
    private val backupManager: ProjectBackupManager
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId) ?: return@launch
            val meta = withContext(Dispatchers.IO) { checker.readProjectMetadata(File(project.rootPath)) }
            val backups = backupManager.listSnapshots(File(context.filesDir, "backups/${project.id}"))
            _uiState.update {
                it.copy(
                    project = project,
                    previousAppId = meta.applicationId,
                    previousVersionCode = meta.versionCode.toString(),
                    newVersionCode = (meta.versionCode + 1).toString(),
                    newVersionName = meta.versionName,
                    snapshots = backups
                )
            }
        }
    }

    fun updatePrevAppId(v: String) = _uiState.update { it.copy(previousAppId = v) }
    fun updatePrevCode(v: String) = _uiState.update { it.copy(previousVersionCode = v) }
    fun updateNewCode(v: String) = _uiState.update { it.copy(newVersionCode = v) }
    fun updateNewName(v: String) = _uiState.update { it.copy(newVersionName = v) }

    fun runCompatibilityCheck() {
        val s = _uiState.value
        val project = s.project ?: return
        viewModelScope.launch {
            val prev = AppReleaseMetadata(
                applicationId = s.previousAppId.trim(),
                versionCode = s.previousVersionCode.toIntOrNull() ?: 1,
                versionName = "prev",
                permissions = emptySet()
            )
            val report = withContext(Dispatchers.IO) { checker.checkCompatibility(File(project.rootPath), prev) }
            _uiState.update { it.copy(report = report) }
        }
    }

    fun applyVersionBump() {
        val s = _uiState.value
        val project = s.project ?: return
        val code = s.newVersionCode.toIntOrNull() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                checker.bumpVersion(File(project.rootPath), code, s.newVersionName.trim())
            }
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Updated versionCode=$code, versionName=${s.newVersionName}") }
                runCompatibilityCheck()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Bump failed: ${err.message}") }
            }
        }
    }

    fun createBackupSnapshot() {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val dir = File(context.filesDir, "backups/${project.id}")
            backupManager.createSnapshot(File(project.rootPath), dir)
                .onSuccess { info ->
                    val list = backupManager.listSnapshots(dir)
                    _uiState.update { it.copy(snapshots = list, statusMessage = "Backup saved: ${info.fileName}") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Backup failed: ${err.message}") }
                }
        }
    }

    fun restoreSnapshot(snapshot: BackupSnapshotInfo) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            backupManager.restoreSnapshot(File(snapshot.absolutePath), File(project.rootPath), project.name)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Restored ${snapshot.fileName} successfully.") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Restore failed: ${err.message}") }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateScreen(
    onBack: () -> Unit,
    viewModel: AppUpdateViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("App Update & Backups") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Update Compatibility Checker", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(value = state.previousAppId, onValueChange = viewModel::updatePrevAppId, label = { Text("Existing Release Application ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = state.previousVersionCode, onValueChange = viewModel::updatePrevCode, label = { Text("Prev Version Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = state.newVersionCode, onValueChange = viewModel::updateNewCode, label = { Text("New Version Code") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(value = state.newVersionName, onValueChange = viewModel::updateNewName, label = { Text("New Version Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = viewModel::runCompatibilityCheck, modifier = Modifier.weight(1f)) { Text("Check Compatibility") }
                    OutlinedButton(onClick = viewModel::applyVersionBump, modifier = Modifier.weight(1f)) { Text("Bump Version") }
                }
            }

            state.statusMessage?.let { msg ->
                item { Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }

            state.report?.let { report ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (report.isCompatible) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (report.isCompatible) "Update Compatible (Review Warnings)" else "Update Blocked — Fix Blockers First",
                                fontWeight = FontWeight.Bold
                            )
                            report.issues.forEach { issue ->
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("[${issue.severity}] ${issue.title}: ${issue.detail}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Project Backups (${state.snapshots.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = viewModel::createBackupSnapshot) { Text("Create Backup") }
                }
            }

            items(state.snapshots, key = { it.absolutePath }) { snap ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(snap.fileName, fontWeight = FontWeight.Medium)
                            Text("${snap.sizeKb} KB", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { viewModel.restoreSnapshot(snap) }) { Text("Restore") }
                    }
                }
            }
        }
    }
}
