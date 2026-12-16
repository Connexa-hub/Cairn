package com.cairn.app.ui.screens.backup

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.cairn.app.data.backup.BackupMeta
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/** Which passphrase prompt is open. Restore prompts always start empty. */
private sealed interface PassphrasePrompt {
    data class RestoreLocal(val file: File) : PassphrasePrompt
    data class RestoreRemote(val meta: BackupMeta) : PassphrasePrompt
    data object CloudBackup : PassphrasePrompt
}

/**
 * Backup, plain and safe: local encrypted backups always work offline; a
 * Cairn account (optional) stores the same encrypted file in the cloud.
 * No server address to type — the service is built in. Passphrase fields
 * are masked by default with their own show/hide toggles, and are cleared
 * after use so a passphrase never sits visible on screen.
 */
@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var accountPassword by remember { mutableStateOf("") }
    var showAccountPassword by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf<PassphrasePrompt?>(null) }

    LaunchedEffect(state.restoreComplete) {
        if (state.restoreComplete) {
            // Restart so Room/Hilt reopen the restored database file.
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            exitProcess(0)
        }
    }

    val passphraseReady = passphrase.length >= 8 && passphrase == confirmPassphrase
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }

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
            subtitle = "Encrypted on this phone. Yours to restore anywhere.",
            onBack = onBack
        )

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
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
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
                    "Your backup passphrase locks the backup before anything " +
                        "leaves this phone. If you forget it, nobody — including " +
                        "us — can open the backup. Keep it somewhere safe.",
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

        // ---- Create a local backup ----
        SectionHeader("New backup")
        CairnCard {
            BackupField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = "Backup passphrase",
                isPassword = true,
                showPassword = showPassphrase,
                onToggleShowPassword = { showPassphrase = !showPassphrase }
            )
            if (passphrase.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    strengthHint(passphrase),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            BackupField(
                value = confirmPassphrase,
                onValueChange = { confirmPassphrase = it },
                label = "Confirm passphrase",
                isPassword = true,
                showPassword = showConfirm,
                onToggleShowPassword = { showConfirm = !showConfirm },
                isError = confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase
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
                text = "Create encrypted backup",
                icon = Icons.Default.Lock,
                enabled = !state.busy && passphraseReady,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    viewModel.createLocalBackup(passphrase) {
                        passphrase = ""; confirmPassphrase = ""
                        showPassphrase = false; showConfirm = false
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Includes contacts, notes, tags, call history, recordings " +
                    "and settings. Stored on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Local backups ----
        SectionHeader("Backups on this phone")
        if (state.localBackups.isEmpty()) {
            CairnCard {
                EmptyState(
                    icon = Icons.Default.Backup,
                    title = "No backups yet",
                    message = "Create your first encrypted backup above."
                )
            }
        } else {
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
                                    "${file.length() / 1024} KB · encrypted",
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
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { prompt = PassphrasePrompt.RestoreLocal(file) }
                        )
                    }
                }
            }
        }

        // ---- Cairn account / cloud backup ----
        SectionHeader("Your Cairn account")
        CairnCard {
            if (state.signedInEmail == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconCircle(Icons.Default.Person, CairnColors.blue)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "Optional: create a free account to keep an encrypted " +
                            "copy of your backup in the cloud, ready to restore " +
                            "on a new phone. Cairn works fully without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(16.dp))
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
                    onToggleShowPassword = { showAccountPassword = !showAccountPassword }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your account password signs you in. It is different from " +
                        "your backup passphrase, which locks the backup itself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = "Create account",
                    enabled = !state.busy && email.isNotBlank() &&
                        accountPassword.length >= 8,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        viewModel.register(email, accountPassword)
                        accountPassword = ""; showAccountPassword = false
                    }
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = "Sign in",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    enabled = !state.busy && email.isNotBlank() &&
                        accountPassword.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        viewModel.login(email, accountPassword)
                        accountPassword = ""; showAccountPassword = false
                    }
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
                    text = "Back up to my account",
                    icon = Icons.Default.CloudUpload,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { prompt = PassphrasePrompt.CloudBackup }
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = "Show my account backups",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::listRemote
                )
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
                                        meta.createdAt.take(10),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${meta.deviceName ?: "Unknown device"} · " +
                                            "${meta.sizeBytes / 1024} KB · encrypted",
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
                                        contentDescription = "Delete account backup",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            PillButton(
                                text = "Restore from my account",
                                icon = Icons.Default.Restore,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { prompt = PassphrasePrompt.RestoreRemote(meta) }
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

    // ---- Passphrase prompt (always starts empty and masked) ----
    prompt?.let { current ->
        PassphraseDialog(
            title = when (current) {
                is PassphrasePrompt.CloudBackup -> "Back up to my account"
                else -> "Enter backup passphrase"
            },
            body = when (current) {
                is PassphrasePrompt.CloudBackup ->
                    "Choose the passphrase that locks this backup. You'll " +
                        "need it to restore — it never leaves this phone."
                else ->
                    "Enter the passphrase this backup was created with."
            },
            requireConfirm = current is PassphrasePrompt.CloudBackup,
            busy = state.busy,
            onDismiss = { prompt = null },
            onSubmit = { entered ->
                prompt = null
                when (current) {
                    is PassphrasePrompt.RestoreLocal ->
                        viewModel.prepareRestore(current.file, entered)
                    is PassphrasePrompt.RestoreRemote ->
                        viewModel.downloadAndPrepareRestore(current.meta, entered)
                    is PassphrasePrompt.CloudBackup ->
                        viewModel.uploadLatest(entered)
                }
            }
        )
    }

    // ---- Restore summary confirmation ----
    state.pendingRestore?.let { summary ->
        AlertDialog(
            onDismissRequest = { if (!state.busy) viewModel.cancelRestore() },
            title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    summary.createdAtEpoch?.let {
                        Text("Created ${dateFormat.format(Date(it))}" +
                            (summary.appVersion?.let { v -> " · Cairn $v" } ?: ""))
                    }
                    Text("${summary.contacts} contacts · ${summary.calls} calls")
                    Text("${summary.notes} notes · ${summary.tags} tags · " +
                        "${summary.recordings} recordings")
                    if (summary.includesSettings) Text("Includes your settings")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Restoring replaces what's in Cairn now and restarts " +
                            "the app. A safety copy of your current archive " +
                            "is kept on this phone.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmRestore,
                    enabled = !state.busy
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::cancelRestore,
                    enabled = !state.busy
                ) { Text("Cancel") }
            }
        )
    }
}

private fun strengthHint(passphrase: String): String {
    val classes = listOf(
        passphrase.any { it.isLowerCase() },
        passphrase.any { it.isUpperCase() },
        passphrase.any { it.isDigit() },
        passphrase.any { !it.isLetterOrDigit() }
    ).count { it }
    return when {
        passphrase.length < 8 -> "At least 8 characters — a short phrase works well."
        passphrase.length >= 14 && classes >= 3 -> "Strong passphrase."
        passphrase.length >= 10 || classes >= 3 -> "Good. Longer is stronger."
        else -> "Okay — adding words or symbols makes it stronger."
    }
}

@Composable
private fun PassphraseDialog(
    title: String,
    body: String,
    requireConfirm: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    val ready = if (requireConfirm) {
        value.length >= 8 && value == confirm
    } else {
        value.isNotEmpty()
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BackupField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Backup passphrase",
                    isPassword = true,
                    showPassword = show,
                    onToggleShowPassword = { show = !show }
                )
                if (requireConfirm) {
                    BackupField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = "Confirm passphrase",
                        isPassword = true,
                        showPassword = showConfirm,
                        onToggleShowPassword = { showConfirm = !showConfirm },
                        isError = confirm.isNotEmpty() && value != confirm
                    )
                    if (confirm.isNotEmpty() && value != confirm) {
                        Text(
                            "Passphrases don't match",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(value); value = ""; confirm = "" },
                enabled = ready && !busy
            ) { Text(if (requireConfirm) "Back up" else "Open backup") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    )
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
        // Masked by default; the eye toggle is the only way to reveal.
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
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(27.dp)
            )
        }
    }
}
