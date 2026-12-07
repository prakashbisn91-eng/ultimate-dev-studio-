package com.ultimatedevstudio.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.BuildConfig
import com.ultimatedevstudio.app.core.datastore.IdePreferencesRepository
import com.ultimatedevstudio.app.core.datastore.IdeSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: IdePreferencesRepository
) : ViewModel() {
    val settings: StateFlow<IdeSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IdeSettings())

    fun setDarkTheme(v: Boolean) = viewModelScope.launch { prefs.setDarkTheme(v) }
    fun setFontSize(v: Float) = viewModelScope.launch { prefs.setEditorFontSize(v) }
    fun setWordWrap(v: Boolean) = viewModelScope.launch { prefs.setWordWrap(v) }
    fun setAutosave(v: Boolean) = viewModelScope.launch { prefs.setAutosave(v) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Settings") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingToggleRow("Dark Theme", settings.darkTheme, viewModel::setDarkTheme)
            SettingToggleRow("Editor Word Wrap", settings.wordWrap, viewModel::setWordWrap)
            SettingToggleRow("Autosave & Crash Recovery", settings.autosaveEnabled, viewModel::setAutosave)

            Column {
                Text("Editor Font Size: ${settings.editorFontSizeSp.toInt()} sp", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = settings.editorFontSizeSp,
                    onValueChange = viewModel::setFontSize,
                    valueRange = 10f..24f
                )
            }

            HorizontalDivider()
            Text("About Ultimate Dev Studio", style = MaterialTheme.typography.titleSmall)
            Text(
                "Version ${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE}) • Dual Local & Cloud Android IDE",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Security Notice: API keys, GitHub tokens, and private signing keystores stay local on-device and are excluded from cloud uploads by default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
