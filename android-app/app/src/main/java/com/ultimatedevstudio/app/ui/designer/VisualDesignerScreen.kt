package com.ultimatedevstudio.app.ui.designer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatedevstudio.app.core.designer.ComponentType
import com.ultimatedevstudio.app.core.designer.OutputFormat
import com.ultimatedevstudio.app.core.designer.PreviewDevice
import com.ultimatedevstudio.app.core.designer.UiComponentNode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualDesignerScreen(
    onBack: () -> Unit,
    viewModel: VisualDesignerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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
                        Text("Visual UI Designer", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Interactive Layout Preview (${state.previewDevice.label})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::toggleCodePreview) {
                        Icon(Icons.Default.Code, contentDescription = "Toggle Code Preview")
                    }
                    IconButton(onClick = viewModel::syncToProjectSource) {
                        Icon(Icons.Default.Save, contentDescription = "Sync to Source")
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
            state.statusBanner?.let { banner ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Format & Device Bar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(OutputFormat.entries) { fmt ->
                    FilterChip(
                        selected = state.outputFormat == fmt,
                        onClick = { viewModel.setOutputFormat(fmt) },
                        label = { Text(fmt.label) }
                    )
                }
                items(PreviewDevice.entries) { dev ->
                    FilterChip(
                        selected = state.previewDevice == dev,
                        onClick = { viewModel.setPreviewDevice(dev) },
                        label = { Text(dev.label) }
                    )
                }
            }

            HorizontalDivider()

            // Main Canvas or Live Generated Code Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                contentAlignment = Alignment.TopCenter
            ) {
                if (state.showCodePreview) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = state.generatedCodePreview,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .widthIn(max = state.previewDevice.widthDp.dp)
                            .fillMaxSize()
                            .padding(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color = parseHexColor(state.design.backgroundHex, Color(0xFF0F1117))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.design.components.isEmpty()) {
                                Text(
                                    text = "Tap any component below to add it to the screen, then tap Save to sync into your project source.",
                                    color = Color(0xFF8B949E),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            } else {
                                state.design.components.forEach { node ->
                                    PreviewComponentItem(
                                        node = node,
                                        selected = node.id == state.selectedComponentId,
                                        onClick = { viewModel.selectComponent(node.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Property Inspector for Selected Component
            state.selectedComponent?.let { selected ->
                HorizontalDivider()
                PropertyInspectorPanel(
                    node = selected,
                    onUpdate = viewModel::updateSelectedComponent,
                    onMoveUp = { viewModel.moveSelectedComponent(-1) },
                    onMoveDown = { viewModel.moveSelectedComponent(1) },
                    onDelete = viewModel::deleteSelectedComponent
                )
            }

            // Component Palette
            HorizontalDivider()
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ComponentType.entries) { type ->
                    AssistChip(
                        onClick = { viewModel.addComponent(type) },
                        label = { Text("+ ${type.label}") }
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewComponentItem(
    node: UiComponentNode,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderMod = if (selected) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.primary)
    } else Modifier

    val fg = parseHexColor(node.textColorHex, Color.White)
    val bg = parseHexColor(node.backgroundColorHex, Color(0xFF1E293B))
    val baseMod = Modifier
        .then(if (node.fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
        .then(borderMod)
        .clickable(onClick = onClick)
        .padding(node.paddingDp.coerceIn(0, 32).dp)

    when (node.type) {
        ComponentType.TEXT -> Text(node.text, color = fg, fontSize = node.fontSizeSp.sp, modifier = baseMod)
        ComponentType.BUTTON -> Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = bg),
            modifier = baseMod
        ) {
            Text(node.text, color = fg, fontSize = node.fontSizeSp.sp)
        }
        ComponentType.TEXT_FIELD -> OutlinedTextField(
            value = "",
            onValueChange = {},
            readOnly = true,
            label = { Text(node.text) },
            modifier = baseMod
        )
        ComponentType.CARD -> Card(
            colors = CardDefaults.cardColors(containerColor = bg),
            modifier = baseMod
        ) {
            Text(node.text, color = fg, fontSize = node.fontSizeSp.sp, modifier = Modifier.padding(14.dp))
        }
        ComponentType.IMAGE -> Box(
            modifier = baseMod.height(100.dp).background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text("Image: ${node.text}", color = fg)
        }
        ComponentType.ICON -> Row(verticalAlignment = Alignment.CenterVertically, modifier = baseMod) {
            Icon(Icons.Default.Star, contentDescription = null, tint = fg)
            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
            Text(node.text, color = fg, fontSize = node.fontSizeSp.sp)
        }
        ComponentType.LIST -> Column(modifier = baseMod) {
            listOf("Item 1", "Item 2", "Item 3").forEach { item ->
                Text("${node.text} • $item", color = fg, fontSize = node.fontSizeSp.sp)
            }
        }
        ComponentType.NAV_BAR -> NavigationBar(containerColor = bg, modifier = baseMod) {
            NavigationBarItem(selected = true, onClick = onClick, icon = { Icon(Icons.Default.Home, null) }, label = { Text(node.text) })
            NavigationBarItem(selected = false, onClick = onClick, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
        }
    }
}

@Composable
private fun PropertyInspectorPanel(
    node: UiComponentNode,
    onUpdate: ((UiComponentNode) -> UiComponentNode) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Inspector: ${node.type.label}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            Row {
                IconButton(onClick = onMoveUp) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up") }
                IconButton(onClick = onMoveDown) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down") }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = node.text,
                onValueChange = { txt -> onUpdate { it.copy(text = txt) } },
                label = { Text("Label / Text") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = node.backgroundColorHex,
                onValueChange = { hex -> onUpdate { it.copy(backgroundColorHex = hex) } },
                label = { Text("Bg Hex") },
                singleLine = true,
                modifier = Modifier.weight(0.6f)
            )
        }
    }
}

private fun parseHexColor(hex: String, fallback: Color): Color {
    return runCatching {
        val clean = hex.trim().removePrefix("#")
        require(clean.length == 6)
        Color(android.graphics.Color.parseColor("#$clean"))
    }.getOrDefault(fallback)
}
