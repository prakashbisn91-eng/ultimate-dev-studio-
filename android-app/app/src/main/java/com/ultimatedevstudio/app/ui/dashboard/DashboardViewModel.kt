package com.ultimatedevstudio.app.ui.dashboard

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import com.ultimatedevstudio.app.core.importer.ImportReport
import com.ultimatedevstudio.app.core.importer.NewProjectTemplateGenerator
import com.ultimatedevstudio.app.core.importer.SafeZipProjectImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class DashboardUiState(
    val searchQuery: String = "",
    val isImporting: Boolean = false,
    val lastImportReport: ImportReport? = null,
    val lastImportedProjectId: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val projectDao: ProjectDao,
    private val zipImporter: SafeZipProjectImporter,
    private val templateGenerator: NewProjectTemplateGenerator
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val searchFlow = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class)
    val projects: StateFlow<List<ProjectEntity>> = searchFlow
        .flatMapLatest { query ->
            if (query.isBlank()) projectDao.observeAllProjects()
            else projectDao.searchProjects(query)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onSearchQueryChange(query: String) {
        searchFlow.value = query
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun createNewProject(appName: String, applicationId: String, onCreated: (String) -> Unit) {
        val cleanName = appName.trim()
        val cleanAppId = applicationId.trim()
        if (cleanName.isBlank() || !cleanAppId.matches(Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$"""))) {
            _uiState.update {
                it.copy(errorMessage = "Enter a valid app name and package ID (e.g., com.example.myapp).")
            }
            return
        }

        viewModelScope.launch {
            runCatching {
                val id = UUID.randomUUID().toString()
                val projectsRoot = File(context.filesDir, "projects").apply { mkdirs() }
                val projectDir = File(projectsRoot, id)
                withContext(Dispatchers.IO) {
                    templateGenerator.generateComposeAndroidProject(projectDir, cleanName, cleanAppId)
                }
                val now = System.currentTimeMillis()
                val entity = ProjectEntity(
                    id = id,
                    name = cleanName,
                    rootPath = projectDir.absolutePath,
                    projectType = "Android (Gradle Kotlin DSL)",
                    applicationId = cleanAppId,
                    lastModifiedEpochMs = now,
                    createdAtEpochMs = now,
                    lastBuildStatus = "READY"
                )
                projectDao.upsertProject(entity)
                id
            }.onSuccess { id ->
                onCreated(id)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to create project.") }
            }
        }
    }

    fun importZipUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, errorMessage = null) }
            runCatching {
                val displayName = resolveDisplayName(uri).removeSuffix(".zip").ifBlank { "ImportedProject" }
                val id = UUID.randomUUID().toString()
                val destDir = File(File(context.filesDir, "projects"), id)

                val report = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        zipImporter.extractAndInspect(input, destDir, displayName)
                    } ?: throw IllegalStateException("Unable to open selected ZIP file.")
                }

                val now = System.currentTimeMillis()
                val entity = ProjectEntity(
                    id = id,
                    name = report.projectName,
                    rootPath = report.rootPath,
                    projectType = report.detectedType.label,
                    applicationId = report.applicationId,
                    lastModifiedEpochMs = now,
                    createdAtEpochMs = now,
                    lastBuildStatus = if (report.isBuildableAndroidProject) "IMPORTED" else "NEEDS_FIX"
                )
                projectDao.upsertProject(entity)
                id to report
            }.onSuccess { (id, report) ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        lastImportReport = report,
                        lastImportedProjectId = id
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        errorMessage = err.message ?: "ZIP import failed."
                    )
                }
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(project.rootPath).deleteRecursively()
            }
            projectDao.deleteProjectById(project.id)
        }
    }

    fun dismissImportReport() {
        _uiState.update { it.copy(lastImportReport = null, lastImportedProjectId = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "project"
            }
        }
        return uri.lastPathSegment ?: "project"
    }
}
