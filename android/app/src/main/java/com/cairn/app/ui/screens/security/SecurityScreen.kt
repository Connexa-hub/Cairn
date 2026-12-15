package com.cairn.app.ui.screens.security

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
class SecurityViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLockEnabled(enabled) }
    }

    fun setAutoLockMinutes(minutes: Int) {
        viewModelScope.launch { preferencesRepository.setAutoLockMinutes(minutes) }
    }
}

private val autoLockOptions = listOf(
    0 to "Immediately",
    1 to "After 1 minute",
    5 to "After 5 minutes",
    15 to "After 15 minutes"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    onBack: () -> Unit,
    viewModel: SecurityViewModel = hiltViewModel()
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Security") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            ListItem(
                headlineContent = { Text("App lock") },
                supportingContent = {
                    Text("Require fingerprint, face, or device PIN to open Cairn")
                },
                trailingContent = {
                    Switch(
                        checked = preferences.lockEnabled,
                        onCheckedChange = viewModel::setLockEnabled
                    )
                }
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("PIN fallback") },
                supportingContent = {
                    Text(
                        "Uses your device screen-lock PIN/pattern/password — " +
                            "Cairn never stores its own PIN"
                    )
                }
            )
            HorizontalDivider()

            Text(
                "Auto-lock",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
            )
            Text(
                if (preferences.lockEnabled) {
                    "Lock Cairn after it has been in the background for:"
                } else {
                    "Turn on App lock to use auto-lock."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            autoLockOptions.forEach { (minutes, label) ->
                ListItem(
                    headlineContent = { Text(label) },
                    leadingContent = {
                        RadioButton(
                            selected = preferences.autoLockMinutes == minutes,
                            onClick = { viewModel.setAutoLockMinutes(minutes) },
                            enabled = preferences.lockEnabled
                        )
                    },
                    colors = ListItemDefaults.colors(
                        headlineColor = if (preferences.lockEnabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ),
                    modifier = Modifier.clickable(enabled = preferences.lockEnabled) {
                        viewModel.setAutoLockMinutes(minutes)
                    }
                )
            }

            Text(
                "The database is encrypted at rest with SQLCipher, using a key held " +
                    "in the Android Keystore. Biometric data never leaves your " +
                    "device, and Cairn has no PIN of its own to leak. If this " +
                    "device has no screen lock set up, the app lock can't engage " +
                    "until you add one in your device settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
