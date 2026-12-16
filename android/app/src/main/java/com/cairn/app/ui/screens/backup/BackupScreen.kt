package com.cairn.app.ui.screens.backup

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Local encrypted backup is always available (no network needed). Cloud
 * backup to the user's own backend is opt-in; the backend only ever stores
 * ciphertext encrypted under the backup passphrase.
 */
@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var backendUrl by remember(state.backendBaseUrl) { mutableStateOf(state.backendBaseUrl) }
    var email by remember { mutableStateOf("") }
    var accountPassword by remember { mutableStateOf("") }
    var showAccountPassword by remember { mutableStateOf(false) }

    LaunchedEffect(state.restoreComplete) {
        if (state.restoreComplete) {
            // Restart so Room/Hilt reopen the restored database file.
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            exitProcess(0)
        }
    }

    val passphraseReady = passphrase.isNotEmpty() && passphrase == confirmPassphrase

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CairnHeader(
            title = "Backup",
            subtitle = "Encrypted on this device. Yours to restore anywhere.",
            onBack = onBack
        )

        // Passphrase warning hero.
        Surface(
            color = CairnColors.amber,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(18.dp)
            ) {
                Surface(color = Color.Black, shape = CircleShape) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = CairnColors.amber,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    "Backups are encrypted with your backup passphrase before " +
                        "anything leaves this device. If you forget it, nobody — " +
                        "including us — can recover the backup.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Black,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = CairnColors.green
            )
        }
        if (state.status.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.5.dp,
                            color = CairnColors.green
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        state.status,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        SectionHeader("Backup passphrase")
        CairnCard {
            BackupField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = "Backup passphrase",
                isPassword = true,
                showPassword = showPassphrase,
                onToggleShowPassword = { showPassphrase = !showPassphrase }
            )
            Spacer(Modifier.height(12.dp))
            BackupField(
                value = confirmPassphrase,
                onValueChange = { confirmPassphrase = it },
                label = "Confirm passphrase (for new backups)",
                isPassword = true,
                showPassword = showPassphrase,
                onToggleShowPassword = { showPassphrase = !showPassphrase },
                isError = confirmPassphrase.isNotEmpty() &&
                    passphrase != confirmPassphrase
            )
            if (confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Passphrases don't match",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(16.dp))
            PillButton(
                text = "Create encrypted local backup",
                icon = Icons.Default.Lock,
                enabled = !state.busy && passphraseReady,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (passphrase == confirmPassphrase) {
                        viewModel.createLocalBackup(passphrase)
                    }
                }
            )
        }

        SectionHeader("Local backups")
        if (state.localBackups.isEmpty()) {
            CairnCard {
                EmptyState(
                    icon = Icons.Default.Backup,
                    title = "No backups yet",
                    message = "Create your first encrypted backup above — " +
                        "it never leaves this device unless you upload it."
                )
            }
        } else {
            val dateFormat = remember {
                SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.localBackups.forEach { file ->
                    CairnCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconCircle(Icons.Default.Backup, CairnColors.purple)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    dateFormat.format(Date(file.lastModified())),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${file.name} · ${file.length() / 1024} KB",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.deleteLocalBackup(file) },
                                enabled = !state.busy
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete backup",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        PillButton(
                            text = "Restore this backup",
                            icon = Icons.Default.Restore,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            enabled = !state.busy && passphrase.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.restoreLocalBackup(file, passphrase) }
                        )
                    }
                }
            }
        }
        Text(
            "Restoring replaces the current archive and restarts Cairn. " +
                "A safety copy of the pre-restore database is kept on-device. " +
                "Enter the backup's passphrase above, then tap Restore.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionHeader("Your backend (optional)")
        CairnCard {
            Text(
                "Point this at your own deployed Cairn backup service. " +
                    "It only ever stores ciphertext.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            BackupField(
                value = backendUrl,
                onValueChange = { backendUrl = it },
                label = "Backend URL (https://…)"
            )
            Spacer(Modifier.height(12.dp))
            PillButton(
                text = "Save backend URL",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.saveBackendUrl(backendUrl) }
            )

            Spacer(Modifier.height(20.dp))
            if (state.signedInEmail == null) {
                BackupField(
                    value = email,
                    onValueChange = { email = it },
                    label = "Email",
                    keyboardType = KeyboardType.Email
                )
                Spacer(Modifier.height(12.dp))
                BackupField(
                    value = accountPassword,
                    onValueChange = { accountPassword = it },
                    label = "Account password",
                    isPassword = true,
                    showPassword = showAccountPassword,
                    onToggleShowPassword = {
                        showAccountPassword = !showAccountPassword
                    }
                )
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = "Sign in",
                    enabled = !state.busy && email.isNotBlank() &&
                        accountPassword.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.login(email, accountPassword) }
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = "Create account",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    enabled = !state.busy && email.isNotBlank() &&
                        accountPassword.length >= 8,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.register(email, accountPassword) }
                )
            } else {
                Surface(color = CairnColors.green, shape = CircleShape) {
                    Text(
                        "Signed in as ${state.signedInEmail}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = "Create & upload encrypted backup",
                    icon = Icons.Default.CloudUpload,
                    enabled = !state.busy && passphraseReady,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (passphrase == confirmPassphrase) {
                            viewModel.uploadLatest(passphrase)
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = "List backups on backend",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::listRemote
                )
                if (state.remoteBackups.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "No remote backups listed yet — tap “List backups on " +
                            "backend” to fetch them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.remoteBackups.forEach { meta ->
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconCircle(Icons.Default.CloudUpload, CairnColors.blue)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        meta.filename,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${meta.deviceName ?: "Unknown device"} · " +
                                            "${meta.sizeBytes / 1024} KB · ${meta.createdAt}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteRemote(meta) },
                                    enabled = !state.busy
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete remote backup",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            PillButton(
                                text = "Download",
                                icon = Icons.Default.Download,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { viewModel.downloadRemote(meta) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = "Sign out",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::signOut
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BackupField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onToggleShowPassword: (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        visualTransformation = if (isPassword && !showPassword) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else keyboardType
        ),
        trailingIcon = if (isPassword && onToggleShowPassword != null) {
            {
                IconButton(onClick = onToggleShowPassword) {
                    Icon(
                        if (showPassword) Icons.Default.VisibilityOff
                        else Icons.Default.Visibility,
                        contentDescription = if (showPassword) {
                            "Hide passphrase"
                        } else {
                            "Show passphrase"
                        }
                    )
                }
            }
        } else {
            null
        },
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun IconCircle(icon: ImageVector, color: Color) {
    Surface(color = color, shape = CircleShape) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(54.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(27.dp)
            )
        }
    }
}
