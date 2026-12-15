package com.cairn.app.ui.screens.dbhealth

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabaseHealthScreen(onBack: () -> Unit, viewModel: DatabaseHealthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Database Health") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            ListItem(headlineContent = { Text("Archive size") }, supportingContent = { Text("${state.databaseSizeKb} KB · ${state.totalCalls} calls · ${state.totalContacts} contacts") })
            HorizontalDivider()
            ListItem(headlineContent = { Text("Integrity check") }, supportingContent = { Text(state.integrityStatus) })
            HorizontalDivider()
            Button(onClick = viewModel::runIntegrityCheck, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Run integrity check") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = viewModel::vacuum, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Optimize database (VACUUM)") }
            Spacer(Modifier.height(16.dp))
            Text(
                "If corruption is ever detected, restore from an encrypted backup in Settings > Backup & Restore. Keep a recent backup somewhere safe.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
