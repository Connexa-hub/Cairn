package com.cairn.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private data class SettingsEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDbHealth: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val entries = listOf(
        SettingsEntry(
            "Backup",
            "Encrypted backup and restore",
            Icons.Default.Backup,
            onOpenBackup
        ),
        SettingsEntry(
            "Security",
            "App lock and auto-lock",
            Icons.Default.Lock,
            onOpenSecurity
        ),
        SettingsEntry(
            "Appearance",
            "Theme and dynamic color",
            Icons.Default.Palette,
            onOpenAppearance
        ),
        SettingsEntry(
            "Database health",
            "Archive size and integrity",
            Icons.Default.Storage,
            onOpenDbHealth
        ),
        SettingsEntry(
            "Tags",
            "Browse contacts by tag",
            Icons.Default.Label,
            onOpenTags
        ),
        SettingsEntry(
            "Archive",
            "Explore every archived call",
            Icons.Default.Archive,
            onOpenArchive
        ),
        SettingsEntry(
            "Permissions",
            "Contacts, call log, and phone state access",
            Icons.Default.Shield,
            onOpenPermissions
        )
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(vertical = 8.dp)) {
            entries.forEachIndexed { index, entry ->
                ListItem(
                    headlineContent = { Text(entry.title) },
                    supportingContent = { Text(entry.subtitle) },
                    leadingContent = {
                        Icon(entry.icon, contentDescription = null)
                    },
                    trailingContent = {
                        Icon(Icons.Default.ChevronRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = entry.onClick)
                )
                if (index != entries.lastIndex) HorizontalDivider()
            }
        }
    }
}
