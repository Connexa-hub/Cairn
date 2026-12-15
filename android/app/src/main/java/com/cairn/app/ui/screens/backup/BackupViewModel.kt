package com.cairn.app.ui.screens.backup

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.backup.BackupMeta
import com.cairn.app.data.backup.BackupRepository
import com.cairn.app.data.preferences.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class BackupUiState(
    val status: String = "",
    val busy: Boolean = false,
    val localBackups: List<File> = emptyList(),
    val remoteBackups: List<BackupMeta> = emptyList(),
    val signedInEmail: String? = null,
    val backendBaseUrl: String = "",
    /** Set after a successful restore: UI must restart the process. */
    val restoreComplete: Boolean = false
)

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val preferences: PreferencesRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val prefs = preferences.current()
        _state.update {
            it.copy(
                localBackups = backupRepository.listLocalBackups(),
                signedInEmail = prefs.authEmail,
                backendBaseUrl = prefs.backendBaseUrl
            )
        }
    }

    private fun run(statusWhileBusy: String, block: suspend () -> String) = viewModelScope.launch {
        _state.update { it.copy(busy = true, status = statusWhileBusy) }
        try {
            val result = block()
            _state.update { it.copy(busy = false, status = result) }
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, status = "Failed: ${e.message ?: e.javaClass.simpleName}") }
        }
        refresh()
    }

    fun createLocalBackup(passphrase: String) {
        if (passphrase.length < 8) {
            _state.update { it.copy(status = "Use a backup passphrase of at least 8 characters") }
            return
        }
        run("Creating encrypted backup…") {
            val file = backupRepository.createEncryptedBackup(passphrase.toCharArray())
            "Backup created: ${file.name} (${file.length() / 1024} KB)"
        }
    }

    fun restoreLocalBackup(file: File, passphrase: String) {
        if (passphrase.isBlank()) {
            _state.update { it.copy(status = "Enter the backup passphrase to restore") }
            return
        }
        run("Restoring backup…") {
            backupRepository.restoreEncryptedBackup(file, passphrase.toCharArray())
            _state.update { it.copy(restoreComplete = true) }
            "Restore complete — restarting Cairn…"
        }
    }

    fun deleteLocalBackup(file: File) = run("Deleting…") {
        if (backupRepository.deleteLocalBackup(file)) "Deleted ${file.name}" else "Could not delete ${file.name}"
    }

    fun saveBackendUrl(url: String) = run("Saving backend URL…") {
        val trimmed = url.trim()
        require(trimmed.startsWith("https://")) { "Backend URL must start with https://" }
        preferences.setBackendBaseUrl(trimmed)
        "Backend URL saved"
    }

    fun register(email: String, password: String) = run("Creating account on your backend…") {
        "Signed in as ${backupRepository.register(email, password)}"
    }

    fun login(email: String, password: String) = run("Signing in…") {
        "Signed in as ${backupRepository.login(email, password)}"
    }

    fun signOut() = run("Signing out…") {
        backupRepository.signOut()
        _state.update { it.copy(remoteBackups = emptyList()) }
        "Signed out"
    }

    fun uploadLatest(passphrase: String) {
        if (passphrase.length < 8) {
            _state.update { it.copy(status = "Use a backup passphrase of at least 8 characters") }
            return
        }
        run("Creating and uploading encrypted backup…") {
            val file = backupRepository.createEncryptedBackup(passphrase.toCharArray())
            val meta = backupRepository.uploadBackup(file, Build.MODEL ?: "Android device")
            "Uploaded ${meta.filename} (${meta.sizeBytes / 1024} KB) — ciphertext only"
        }
    }

    fun listRemote() = run("Fetching remote backups…") {
        val remote = backupRepository.listRemoteBackups()
        _state.update { it.copy(remoteBackups = remote) }
        if (remote.isEmpty()) "No backups on your backend yet" else "${remote.size} backup(s) on your backend"
    }

    fun downloadRemote(meta: BackupMeta) = run("Downloading ${meta.filename}…") {
        val file = backupRepository.downloadBackup(meta.id)
        "Downloaded to ${file.name} — enter its passphrase and tap Restore"
    }

    fun deleteRemote(meta: BackupMeta) = run("Deleting remote backup…") {
        backupRepository.deleteRemoteBackup(meta.id)
        _state.update { s -> s.copy(remoteBackups = s.remoteBackups.filter { it.id != meta.id }) }
        "Deleted ${meta.filename} from your backend"
    }
}
