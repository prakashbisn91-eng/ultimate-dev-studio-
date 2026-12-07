package com.ultimatedevstudio.app.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    onBackToDashboard: () -> Unit,
    onOpenVisualDesigner: () -> Unit,
    onOpenBuildCenter: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenUpdateManager: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.ideSettings.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val editorController = remember { SoraEditorController() }

    var showCreateDialog by remember { mutableStateOf<Boolean?>(null) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showFindReplaceDialog by remember { mutableStateOf(false) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                FileExplorerDrawerContent(
                    projectName = uiState.project?.name ?: "Project",
                    currentDirPath = uiState.currentDirPath,
                    projectRootPath = uiState.project?.rootPath ?: "",
                    entries = uiState.directoryEntries,
                    onNavigateUp = viewModel::navigateUp,
                    onOpenDir = viewModel::navigateToDirectory,
                    onOpenFile = { path ->
                        viewModel.openFile(path)
                        scope.launch { drawerState.close() }
                    },
                    onCreateFile = { showCreateDialog = false },
                    onCreateFolder = { showCreateDialog = true },
                    onDeleteEntry = viewModel::deleteEntry
                )
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "File Explorer")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = uiState.project?.name ?: "Editor",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = uiState.activeTab?.relativePath ?: "Select a file from explorer",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenAiAssistant) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Gemini AI Assistant")
                        }
                        IconButton(onClick = onOpenBuildCenter) {
                            Icon(Icons.Default.Build, contentDescription = "Build APK / AAB")
                        }
                        IconButton(onClick = onOpenVisualDesigner) {
                            Icon(Icons.Default.Palette, contentDescription = "Visual UI Designer")
                        }
                        IconButton(onClick = onOpenUpdateManager) {
                            Icon(Icons.Default.SystemUpdateAlt, contentDescription = "App Update & Backups")
                        }
                        IconButton(onClick = { editorController.undo() }) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                        }
                        IconButton(onClick = { editorController.redo() }) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                        }
                        IconButton(onClick = { showFindReplaceDialog = true }) {
                            Icon(Icons.Default.FindReplace, contentDescription = "Find & Replace / Go to Line")
                        }
                        IconButton(onClick = { showSearchDialog = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Search in Project")
                        }
                        IconButton(onClick = viewModel::toggleReadOnlyActiveTab) {
                            val locked = uiState.activeTab?.isReadOnly == true
                            Icon(
                                imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Read-Only Toggle"
                            )
                        }
                        IconButton(
                            onClick = viewModel::saveActiveFile,
                            enabled = uiState.activeTab?.isDirty == true
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Save")
                        }
                        IconButton(onClick = onBackToDashboard) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val langLabel = uiState.activeTab?.let { tab ->
                            val ro = if (tab.isReadOnly) " • RO" else ""
                            "${tab.language.displayName}$ro"
                        } ?: "IDLE"
                        Text(
                            text = langLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (uiState.openTabs.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(uiState.openTabs, key = { it.absolutePath }) { tab ->
                            val selected = tab.absolutePath == uiState.activeTabPath
                            InputChip(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab.absolutePath) },
                                label = { Text(if (tab.isDirty) "• ${tab.name}" else tab.name) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Close tab",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { viewModel.closeTab(tab.absolutePath) }
                                    )
                                }
                            )
                        }
                    }
                    HorizontalDivider()
                }

                val activeTab = uiState.activeTab
                if (activeTab != null) {
                    SoraEditorHost(
                        filePath = activeTab.absolutePath,
                        text = activeTab.content,
                        fontSizeSp = settings.editorFontSizeSp,
                        darkTheme = settings.darkTheme,
                        wordWrap = settings.wordWrap,
                        readOnly = activeTab.isReadOnly,
                        controller = editorController,
                        onTextChanged = viewModel::onCodeChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Open the menu (☰) to browse files or tap 🎨 for Visual UI Designer.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    showCreateDialog?.let { isFolder ->
        CreateEntryDialog(
            isFolder = isFolder,
            onDismiss = { showCreateDialog = null },
            onConfirm = { name ->
                showCreateDialog = null
                viewModel.createNewEntry(name, isFolder)
            }
        )
    }

    if (showSearchDialog) {
        ProjectSearchDialog(
            results = uiState.searchResults,
            onSearch = viewModel::searchProject,
            onOpenHit = { path ->
                showSearchDialog = false
                viewModel.openFile(path)
            },
            onDismiss = { showSearchDialog = false }
        )
    }

    if (showFindReplaceDialog) {
        FindReplaceAndGoToLineDialog(
            onGoToLine = { line ->
                editorController.goToLine(line)
                viewModel.setStatus("Jumped to line $line")
                showFindReplaceDialog = false
            },
            onReplaceAll = { find, replace ->
                val replaced = editorController.replaceAll(find, replace)
                viewModel.setStatus("Replaced $replaced occurrence(s)")
                showFindReplaceDialog = false
            },
            onDismiss = { showFindReplaceDialog = false }
        )
    }

    uiState.errorMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Editor Notice") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) { Text("OK") }
            }
        )
    }
}

@Composable
private fun FindReplaceAndGoToLineDialog(
    onGoToLine: (Int) -> Unit,
    onReplaceAll: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var lineInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find / Replace & Go to Line") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find") }, singleLine = true)
                OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace with") }, singleLine = true)
                OutlinedTextField(value = lineInput, onValueChange = { lineInput = it }, label = { Text("Or Go to Line #") }, singleLine = true)
            }
        },
        confirmButton = {
            Row {
                val parsedLine = lineInput.trim().toIntOrNull()
                if (parsedLine != null && parsedLine > 0) {
                    TextButton(onClick = { onGoToLine(parsedLine) }) { Text("Go to Line") }
                }
                TextButton(
                    onClick = { onReplaceAll(findText, replaceText) },
                    enabled = findText.isNotEmpty()
                ) { Text("Replace All") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FileExplorerDrawerContent(
    projectName: String,
    currentDirPath: String,
    projectRootPath: String,
    entries: List<com.ultimatedevstudio.app.core.files.FileNode>,
    onNavigateUp: () -> Unit,
    onOpenDir: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onCreateFile: () -> Unit,
    onCreateFolder: () -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(projectName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row {
                IconButton(onClick = onCreateFile) {
                    Icon(Icons.Default.NoteAdd, contentDescription = "New File")
                }
                IconButton(onClick = onCreateFolder) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                }
            }
        }

        if (currentDirPath != projectRootPath && currentDirPath.isNotEmpty()) {
            TextButton(onClick = onNavigateUp) {
                Text(".. (Up one level)")
            }
        }

        HorizontalDivider()
        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(entries, key = { it.absolutePath }) { node ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (node.isDirectory) onOpenDir(node.absolutePath) else onOpenFile(node.absolutePath)
                        }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (node.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                        contentDescription = null,
                        tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = node.name,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = { onDeleteEntry(node.absolutePath) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateEntryDialog(
    isFolder: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isFolder) "New Folder" else "New File") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (isFolder) "Folder name" else "File name (e.g., Utils.kt)") },
                singleLine = true
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ProjectSearchDialog(
    results: List<com.ultimatedevstudio.app.core.files.SearchHit>,
    onSearch: (String) -> Unit,
    onOpenHit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search in Project") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        onSearch(it)
                    },
                    label = { Text("Search text...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(220.dp)) {
                    items(results) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenHit(hit.filePath) }
                                .padding(vertical = 6.dp)
                        ) {
                            Text("${hit.relativePath}:${hit.lineNumber}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(hit.previewLine, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
