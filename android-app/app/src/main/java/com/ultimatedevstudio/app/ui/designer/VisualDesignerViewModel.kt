package com.ultimatedevstudio.app.ui.designer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import com.ultimatedevstudio.app.core.designer.ComponentType
import com.ultimatedevstudio.app.core.designer.ComposeAndXmlCodeGenerator
import com.ultimatedevstudio.app.core.designer.OutputFormat
import com.ultimatedevstudio.app.core.designer.PreviewDevice
import com.ultimatedevstudio.app.core.designer.UiComponentNode
import com.ultimatedevstudio.app.core.designer.UiScreenDesign
import dagger.hilt.android.lifecycle.HiltViewModel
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

data class VisualDesignerUiState(
    val project: ProjectEntity? = null,
    val design: UiScreenDesign = UiScreenDesign(),
    val selectedComponentId: String? = null,
    val previewDevice: PreviewDevice = PreviewDevice.STANDARD_PHONE,
    val outputFormat: OutputFormat = OutputFormat.COMPOSE_KOTLIN,
    val showCodePreview: Boolean = false,
    val generatedCodePreview: String = "",
    val statusBanner: String? = null
) {
    val selectedComponent: UiComponentNode?
        get() = design.components.firstOrNull { it.id == selectedComponentId }
}

@HiltViewModel
class VisualDesignerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projectDao: ProjectDao,
    private val codeGenerator: ComposeAndXmlCodeGenerator
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])

    private val _uiState = MutableStateFlow(VisualDesignerUiState())
    val uiState: StateFlow<VisualDesignerUiState> = _uiState.asStateFlow()

    init {
        loadProjectDesign()
    }

    private fun loadProjectDesign() {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId) ?: return@launch
            val saved = withContext(Dispatchers.IO) {
                codeGenerator.loadSavedDesign(File(project.rootPath))
            }
            _uiState.update { state ->
                val updated = state.copy(project = project, design = saved)
                updated.copy(generatedCodePreview = renderPreview(updated))
            }
        }
    }

    fun addComponent(type: ComponentType) {
        val defaultText = when (type) {
            ComponentType.TEXT -> "Heading Text"
            ComponentType.BUTTON -> "Primary Action"
            ComponentType.TEXT_FIELD -> "Enter value"
            ComponentType.CARD -> "Feature Card Content"
            ComponentType.IMAGE -> "Banner Image"
            ComponentType.ICON -> "Featured Badge"
            ComponentType.LIST -> "List Row"
            ComponentType.NAV_BAR -> "Home"
        }
        val bg = when (type) {
            ComponentType.BUTTON -> "#2563EB"
            ComponentType.CARD -> "#1E293B"
            else -> "#161B22"
        }
        val node = UiComponentNode(
            id = UUID.randomUUID().toString().take(8),
            type = type,
            text = defaultText,
            backgroundColorHex = bg
        )
        mutateDesign { design ->
            design.copy(components = design.components + node)
        }
        _uiState.update { it.copy(selectedComponentId = node.id) }
    }

    fun selectComponent(id: String?) {
        _uiState.update { it.copy(selectedComponentId = id) }
    }

    fun updateSelectedComponent(transform: (UiComponentNode) -> UiComponentNode) {
        val id = _uiState.value.selectedComponentId ?: return
        mutateDesign { design ->
            design.copy(components = design.components.map { if (it.id == id) transform(it) else it })
        }
    }

    fun moveSelectedComponent(direction: Int) {
        val id = _uiState.value.selectedComponentId ?: return
        mutateDesign { design ->
            val list = design.components.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            val target = idx + direction
            if (idx >= 0 && target in list.indices) {
                val item = list.removeAt(idx)
                list.add(target, item)
            }
            design.copy(components = list)
        }
    }

    fun deleteSelectedComponent() {
        val id = _uiState.value.selectedComponentId ?: return
        mutateDesign { design ->
            design.copy(components = design.components.filterNot { it.id == id })
        }
        _uiState.update { it.copy(selectedComponentId = null) }
    }

    fun setPreviewDevice(device: PreviewDevice) {
        _uiState.update { it.copy(previewDevice = device) }
    }

    fun setOutputFormat(format: OutputFormat) {
        _uiState.update { state ->
            val updated = state.copy(outputFormat = format)
            updated.copy(generatedCodePreview = renderPreview(updated))
        }
    }

    fun toggleCodePreview() {
        _uiState.update { it.copy(showCodePreview = !it.showCodePreview) }
    }

    fun syncToProjectSource() {
        val state = _uiState.value
        val project = state.project ?: return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    codeGenerator.syncToProject(
                        projectRoot = File(project.rootPath),
                        packageName = project.applicationId,
                        design = state.design,
                        format = state.outputFormat
                    )
                }
            }.onSuccess { result ->
                projectDao.touchLastModified(project.id, System.currentTimeMillis())
                val rel = File(result.generatedFilePath).relativeTo(File(project.rootPath)).path
                _uiState.update {
                    it.copy(
                        generatedCodePreview = result.generatedCode,
                        statusBanner = "Synced to $rel"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusBanner = "Sync failed: ${err.message}") }
            }
        }
    }

    private fun mutateDesign(transform: (UiScreenDesign) -> UiScreenDesign) {
        _uiState.update { state ->
            val updated = state.copy(design = transform(state.design))
            updated.copy(generatedCodePreview = renderPreview(updated))
        }
    }

    private fun renderPreview(state: VisualDesignerUiState): String {
        val pkg = state.project?.applicationId ?: "com.example.app"
        return when (state.outputFormat) {
            OutputFormat.COMPOSE_KOTLIN -> codeGenerator.generateComposeKotlin(pkg, state.design)
            OutputFormat.XML_LAYOUT -> codeGenerator.generateAndroidXml(state.design)
        }
    }
}
