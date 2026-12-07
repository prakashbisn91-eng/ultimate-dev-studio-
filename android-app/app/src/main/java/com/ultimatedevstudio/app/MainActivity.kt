package com.ultimatedevstudio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatedevstudio.app.core.datastore.IdePreferencesRepository
import com.ultimatedevstudio.app.core.datastore.IdeSettings
import com.ultimatedevstudio.app.ui.navigation.StudioNavHost
import com.ultimatedevstudio.app.ui.theme.UltimateDevStudioTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var idePreferencesRepository: IdePreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by idePreferencesRepository.settings.collectAsStateWithLifecycle(
                initialValue = IdeSettings()
            )
            UltimateDevStudioTheme(darkTheme = settings.darkTheme) {
                StudioNavHost()
            }
        }
    }
}
