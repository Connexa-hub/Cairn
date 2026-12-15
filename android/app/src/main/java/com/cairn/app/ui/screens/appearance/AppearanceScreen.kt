package com.cairn.app.ui.screens.appearance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { preferencesRepository.setDarkTheme(dark) }
    }

    fun setDynamicColor(dynamic: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(dynamic) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: AppearanceViewModel = hiltViewModel()
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            ListItem(
                headlineContent = { Text("True AMOLED black (dark theme)") },
                supportingContent = {
                    Text("Pure black background to save battery on OLED screens")
                },
                trailingContent = {
                    Switch(
                        checked = preferences.darkTheme,
                        onCheckedChange = viewModel::setDarkTheme
                    )
                }
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Dynamic color") },
                supportingContent = { Text("Match your wallpaper's palette (Android 12+)") },
                trailingContent = {
                    Switch(
                        checked = preferences.dynamicColor,
                        onCheckedChange = viewModel::setDynamicColor
                    )
                }
            )
        }
    }
}
