package com.cairn.app.ui.screens.backup

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Local encrypted backup is always available (no network needed). Cloud
 * backup to the user's own backend is opt-in; the backend only ever stores
 * ciphertext encrypted under the backup passphrase.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var backendUrl by remember(state.backendBaseUrl) { mutableStateOf(state.backendBaseUrl) }
    var email by remember { mutableStateOf("") }
    var accountPassword by remember { mutableStateOf("") }

    LaunchedEffect(state.restoreComplete) {
        if (state.restoreComplete) {
            // Restart so Room/Hilt reopen the restored database file.
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            exitProcess(0)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup & Restore") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Backups are encrypted on this device with your backup passphrase before anything " +
                    "leaves it. If you forget that passphrase, nobody — including us — can recover the backup.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.status.isNotBlank()) Text(state.status, style = MaterialTheme.typography.bodyMedium)

            OutlinedTextField(
                value = passphrase, onValueChange = { passphrase = it },
                label = { Text("Backup passphrase") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = confirmPassphrase, onValueChange = { confirmPassphrase = it },
                label = { Text("Confirm passphrase (for new backups)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    if (passphrase == confirmPassphrase) viewModel.createLocalBackup(passphrase)
                },
                enabled = !state.busy && passphrase.isNotEmpty() && passphrase == confirmPassphrase,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Create encrypted local backup") }
            if (confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase) {
                Text("Passphrases don't match", color = MaterialTheme.colorScheme.error)
            }

            HorizontalDivider()
            Text("Local backups", style = MaterialTheme.typography.titleMedium)
            if (state.localBackups.isEmpty()) {
                Text("None yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val dateFormat = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }
            state.localBackups.forEach { file ->
                ListItem(
                    headlineContent = { Text(dateFormat.format(Date(file.lastModified()))) },
                    supportingContent = { Text("${file.name} · ${file.length() / 1024} KB") },
                    trailingContent = {
                        Row {
                            OutlinedButton(
                                onClick = { viewModel.restoreLocalBackup(file, passphrase) },
                                enabled = !state.busy && passphrase.isNotEmpty()
                            ) { Text("Restore") }
                            IconButton(onClick = { viewModel.deleteLocalBackup(file) }, enabled = !state.busy) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete backup")
                            }
                        }
                    }
                )
            }
            Text(
                "Restoring replaces the current archive and restarts Cairn. " +
                    "A safety copy of the pre-restore database is kept on-device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()
            Text("Your backend (optional)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Point this at your own deployed Cairn backup service. It only ever stores ciphertext.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = backendUrl, onValueChange = { backendUrl = it },
                label = { Text("Backend URL (https://…)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = { viewModel.saveBackendUrl(backendUrl) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save backend URL") }

            if (state.signedInEmail == null) {
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accountPassword, onValueChange = { accountPassword = it },
                    label = { Text("Account password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.login(email, accountPassword) },
                        enabled = !state.busy && email.isNotBlank() && accountPassword.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Sign in") }
                    OutlinedButton(
                        onClick = { viewModel.register(email, accountPassword) },
                        enabled = !state.busy && email.isNotBlank() && accountPassword.length >= 8,
                        modifier = Modifier.weight(1f)
                    ) { Text("Create account") }
                }
            } else {
                Text("Signed in as ${state.signedInEmail}")
                Button(
                    onClick = {
                        if (passphrase == confirmPassphrase) viewModel.uploadLatest(passphrase)
                    },
                    enabled = !state.busy && passphrase.isNotEmpty() && passphrase == confirmPassphrase,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Create & upload encrypted backup") }
                OutlinedButton(
                    onClick = viewModel::listRemote, enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("List backups on backend") }
                state.remoteBackups.forEach { meta ->
                    ListItem(
                        headlineContent = { Text(meta.filename) },
                        supportingContent = {
                            Text("${meta.deviceName ?: "Unknown device"} · ${meta.sizeBytes / 1024} KB · ${meta.createdAt}")
                        },
                        trailingContent = {
                            Row {
                                OutlinedButton(
                                    onClick = { viewModel.downloadRemote(meta) },
                                    enabled = !state.busy
                                ) { Text("Download") }
                                IconButton(onClick = { viewModel.deleteRemote(meta) }, enabled = !state.busy) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete remote backup")
                                }
                            }
                        }
                    )
                }
                OutlinedButton(
                    onClick = viewModel::signOut, enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Sign out") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
