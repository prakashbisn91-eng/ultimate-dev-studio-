package com.ultimatedevstudio.app.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import com.ultimatedevstudio.app.core.datastore.IdePreferencesRepository
import com.ultimatedevstudio.app.core.datastore.IdeSettings
import com.ultimatedevstudio.app.core.editor.AutosaveRecoveryManager
import com.ultimatedevstudio.app.core.editor.LanguageInfo
import com.ultimatedevstudio.app.core.editor.LanguageRegistry
import com.ultimatedevstudio.app.core.files.FileNode
import com.ultimatedevstudio.app.core.files.ProjectFileRepository
import com.ultimatedevstudio.app.core.files.SearchHit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class OpenFileTab(
    val absolutePath: String,
    val relativePath: String,
    val name: String,
    val content: String,
    val language: LanguageInfo,
    val isDirty: Boolean = false,
    val isReadOnly: Boolean = false,
    val recoveredFromAutosave: Boolean = false
)

data class EditorUiState(
    val project: ProjectEntity? = null,
    val currentDirPath: String = "",
    val directoryEntries: List<FileNode> = emptyList(),
    val openTabs: List<OpenFileTab> = emptyList(),
    val activeTabPath: String? = null,
    val searchResults: List<SearchHit> = emptyList(),
    val statusMessage: String = "Ready",
    val errorMessage: String? = null
) {
    val activeTab: OpenFileTab?
        get() = openTabs.firstOrNull { it.absolutePath == activeTabPath }
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectDao: ProjectDao,
    private val fileRepository: ProjectFileRepository,
    private val autosaveManager: AutosaveRecoveryManager,
    idePreferencesRepository: IdePreferencesRepository
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private var autosaveJob: Job? = null

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val ideSettings: StateFlow<IdeSettings> = idePreferencesRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IdeSettings())

    init {
        loadProject()
    }

    private fun loadProject() {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId)
            if (project == null) {
                _uiState.update { it.copy(errorMessage = "Project not found.") }
                return@launch
            }
            val root = File(project.rootPath)
            val entries = fileRepository.listChildren(root, root, depth = 0)
            _uiState.update {
                it.copy(
                    project = project,
                    currentDirPath = root.absolutePath,
                    directoryEntries = entries,
                    statusMessage = "Opened ${project.name}"
                )
            }
            val starterFile = root.walkTopDown().firstOrNull {
                it.isFile && (it.name == "MainActivity.kt" || it.name == "settings.gradle.kts" || it.name == "AndroidManifest.xml")
            }
            if (starterFile != null) {
                openFile(starterFile.absolutePath)
            }
        }
    }

    fun refreshCurrentDirectory() {
        val current = _uiState.value.currentDirPath
        if (current.isNotEmpty()) navigateToDirectory(current)
    }

    fun navigateToDirectory(dirPath: String) {
        val projectRoot = _uiState.value.project?.rootPath?.let(::File) ?: return
        viewModelScope.launch {
            runCatching {
                fileRepository.listChildren(projectRoot, File(dirPath), depth = 0)
            }.onSuccess { entries ->
                _uiState.update { it.copy(currentDirPath = dirPath, directoryEntries = entries) }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message) }
            }
        }
    }

    fun navigateUp() {
        val rootPath = _uiState.value.project?.rootPath ?: return
        val current = File(_uiState.value.currentDirPath)
        val parent = current.parentFile ?: return
        if (parent.canonicalPath.startsWith(File(rootPath).canonicalPath)) {
            navigateToDirectory(parent.absolutePath)
        }
    }

    fun openFile(filePath: String) {
        val existing = _uiState.value.openTabs.firstOrNull { it.absolutePath == filePath }
        if (existing != null) {
            _uiState.update { it.copy(activeTabPath = filePath) }
            return
        }
        val projectRoot = _uiState.value.project?.rootPath?.let(::File) ?: return
        val target = File(filePath)
        viewModelScope.launch {
            fileRepository.readTextFile(projectRoot, target)
                .onSuccess { diskText ->
                    val recoveredDraft = autosaveManager.loadDraftIfExists(projectId, target.absolutePath)
                    val useRecovered = recoveredDraft != null && recoveredDraft != diskText
                    val lang = LanguageRegistry.detect(target.name)
                    val tab = OpenFileTab(
                        absolutePath = target.absolutePath,
                        relativePath = target.relativeTo(projectRoot).path.replace('\\', '/'),
                        name = target.name,
                        content = if (useRecovered) recoveredDraft!! else diskText,
                        language = lang,
                        isDirty = useRecovered,
                        recoveredFromAutosave = useRecovered
                    )
                    _uiState.update { state ->
                        state.copy(
                            openTabs = state.openTabs + tab,
                            activeTabPath = tab.absolutePath,
                            statusMessage = if (useRecovered) "Recovered unsaved draft for ${tab.name}"
                            else lang.limitationNote ?: tab.relativePath
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Unable to open file.") }
                }
        }
    }

    fun selectTab(filePath: String) {
        _uiState.update { it.copy(activeTabPath = filePath) }
    }

    fun closeTab(filePath: String) {
        _uiState.update { state ->
            val remaining = state.openTabs.filterNot { it.absolutePath == filePath }
            val nextActive = if (state.activeTabPath == filePath) remaining.lastOrNull()?.absolutePath else state.activeTabPath
            state.copy(openTabs = remaining, activeTabPath = nextActive)
        }
    }

    fun toggleReadOnlyActiveTab() {
        val activePath = _uiState.value.activeTabPath ?: return
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map { tab ->
                    if (tab.absolutePath == activePath) tab.copy(isReadOnly = !tab.isReadOnly) else tab
                },
                statusMessage = "Toggled Read-Only protection"
            )
        }
    }

    fun onCodeChanged(newText: String) {
        val activePath = _uiState.value.activeTabPath ?: return
        val activeTab = _uiState.value.activeTab ?: return
        if (activeTab.isReadOnly || activeTab.content == newText) return

        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map { tab ->
                    if (tab.absolutePath == activePath) tab.copy(content = newText, isDirty = true) else tab
                }
            )
        }

        if (ideSettings.value.autosaveEnabled) {
            autosaveJob?.cancel()
            autosaveJob = viewModelScope.launch {
                delay(1_200L)
                autosaveManager.saveDraft(projectId, activePath, newText)
            }
        }
    }

    fun saveActiveFile() {
        val project = _uiState.value.project ?: return
        val tab = _uiState.value.activeTab ?: return
        viewModelScope.launch {
            fileRepository.writeTextFile(File(project.rootPath), File(tab.absolutePath), tab.content)
                .onSuccess {
                    autosaveManager.clearDraft(projectId, tab.absolutePath)
                    projectDao.touchLastModified(project.id, System.currentTimeMillis())
                    _uiState.update { state ->
                        state.copy(
                            openTabs = state.openTabs.map {
                                if (it.absolutePath == tab.absolutePath) {
                                    it.copy(isDirty = false, recoveredFromAutosave = false)
                                } else it
                            },
                            statusMessage = "Saved ${tab.name}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Save failed.") }
                }
        }
    }

    fun createNewEntry(name: String, isFolder: Boolean) {
        val projectRoot = _uiState.value.project?.rootPath?.let(::File) ?: return
        val currentDir = File(_uiState.value.currentDirPath)
        viewModelScope.launch {
            val result = if (isFolder) {
                fileRepository.createFolder(projectRoot, currentDir, name)
            } else {
                fileRepository.createFile(projectRoot, currentDir, name)
            }
            result.onSuccess { created ->
                navigateToDirectory(currentDir.absolutePath)
                if (!isFolder) openFile(created.absolutePath)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Creation failed.") }
            }
        }
    }

    fun deleteEntry(filePath: String) {
        val projectRoot = _uiState.value.project?.rootPath?.let(::File) ?: return
        viewModelScope.launch {
            fileRepository.deleteEntry(projectRoot, File(filePath))
                .onSuccess {
                    autosaveManager.clearDraft(projectId, filePath)
                    closeTab(filePath)
                    navigateToDirectory(_uiState.value.currentDirPath)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Delete failed.") }
                }
        }
    }

    fun searchProject(query: String) {
        val projectRoot = _uiState.value.project?.rootPath?.let(::File) ?: return
        viewModelScope.launch {
            val hits = fileRepository.searchInProject(projectRoot, query)
            _uiState.update { it.copy(searchResults = hits) }
        }
    }

    fun setStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
