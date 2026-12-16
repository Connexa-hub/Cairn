package com.cairn.app.ui.screens.backup

import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.backup.BackupMeta
import com.cairn.app.data.backup.BackupRepository
import com.cairn.app.data.backup.RestoreSummary
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.security.BackupException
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
    /** Decrypted + validated backup awaiting the user's confirmation. */
    val pendingRestore: RestoreSummary? = null,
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

    private var prepared: BackupRepository.PreparedRestore? = null

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val prefs = preferences.current()
        _state.update {
            it.copy(
                localBackups = backupRepository.listLocalBackups(),
                signedInEmail = prefs.authEmail
            )
        }
    }

    /**
     * Run [block] with busy/status handling. Only plain-language messages
     * ever reach the UI — raw exception text can contain key material.
     */
    private fun run(statusWhileBusy: String, block: suspend () -> String) =
        viewModelScope.launch {
            _state.update { it.copy(busy = true, status = statusWhileBusy) }
            try {
                val result = block()
                _state.update { it.copy(busy = false, status = result) }
            } catch (e: BackupException) {
                _state.update { it.copy(busy = false, status = e.userMessage) }
            } catch (e: Exception) {
                Log.e(TAG, "backup op failed: ${e.javaClass.simpleName}")
                _state.update {
                    it.copy(
                        busy = false,
                        status = "Something went wrong, so Cairn didn't " +
                            "change anything. Try again."
                    )
                }
            }
            refresh()
        }

    fun createLocalBackup(passphrase: String, onDone: () -> Unit = {}) {
        if (passphrase.length < 8) {
            _state.update {
                it.copy(status = "Use a backup passphrase of at least 8 characters.")
            }
            return
        }
        run("Creating encrypted backup…") {
            val file = backupRepository.createEncryptedBackup(passphrase.toCharArray())
            onDone()
            "Backup created (${file.length() / 1024} KB). It includes your " +
                "contacts, notes, tags, call history, recordings and settings."
        }
    }

    /** Phase 1 of restore: decrypt + validate, then show the summary. */
    fun prepareRestore(file: File, passphrase: String) {
        if (passphrase.isBlank()) {
            _state.update { it.copy(status = "Enter the backup passphrase to restore.") }
            return
        }
        run("Opening backup…") {
            prepared?.let { backupRepository.cancelPreparedRestore(it) }
            val result = backupRepository.prepareRestore(file, passphrase.toCharArray())
            prepared = result
            _state.update { it.copy(pendingRestore = result.summary) }
            "Backup opened — check the details, then confirm the restore."
        }
    }

    fun confirmRestore() {
        val pending = prepared ?: return
        run("Restoring backup…") {
            backupRepository.applyPreparedRestore(pending)
            prepared = null
            _state.update { it.copy(pendingRestore = null, restoreComplete = true) }
            "Restore complete — restarting Cairn…"
        }
    }

    fun cancelRestore() {
        prepared?.let { backupRepository.cancelPreparedRestore(it) }
        prepared = null
        _state.update {
            it.copy(pendingRestore = null, status = "Restore cancelled. Nothing changed.")
        }
    }

    fun deleteLocalBackup(file: File) = run("Deleting…") {
        if (backupRepository.deleteLocalBackup(file)) "Backup deleted."
        else "Couldn't delete that backup."
    }

    fun register(email: String, password: String) =
        run("Creating your Cairn account… (the service may take a few seconds to wake)") {
            "Account created — signed in as ${backupRepository.register(email, password)}"
        }

    fun login(email: String, password: String) =
        run("Signing in… (the service may take a few seconds to wake)") {
            "Signed in as ${backupRepository.login(email, password)}"
        }

    fun signOut() = run("Signing out…") {
        backupRepository.signOut()
        _state.update { it.copy(remoteBackups = emptyList()) }
        "Signed out. Your local backups stay on this phone."
    }

    fun uploadLatest(passphrase: String, onDone: () -> Unit = {}) {
        if (passphrase.length < 8) {
            _state.update {
                it.copy(status = "Use a backup passphrase of at least 8 characters.")
            }
            return
        }
        run("Backing up to your account…") {
            val file = backupRepository.createEncryptedBackup(passphrase.toCharArray())
            val meta = backupRepository.uploadBackup(
                file, Build.MODEL ?: "Android device"
            )
            onDone()
            "Backed up to your account (${meta.sizeBytes / 1024} KB). " +
                "Only the encrypted file was uploaded."
        }
    }

    fun listRemote() = run("Checking your account backups…") {
        val remote = backupRepository.listRemoteBackups()
        _state.update { it.copy(remoteBackups = remote) }
        if (remote.isEmpty()) "No backups on your account yet."
        else "${remote.size} backup(s) on your account."
    }

    /** Download a cloud backup, then run the normal restore flow on it. */
    fun downloadAndPrepareRestore(meta: BackupMeta, passphrase: String) {
        if (passphrase.isBlank()) {
            _state.update { it.copy(status = "Enter the backup passphrase to restore.") }
            return
        }
        run("Downloading backup from your account…") {
            val file = backupRepository.downloadBackup(meta.id)
            prepared?.let { backupRepository.cancelPreparedRestore(it) }
            val result = backupRepository.prepareRestore(file, passphrase.toCharArray())
            prepared = result
            _state.update { it.copy(pendingRestore = result.summary) }
            "Backup downloaded and opened — check the details, then confirm."
        }
    }

    fun deleteRemote(meta: BackupMeta) = run("Deleting…") {
        backupRepository.deleteRemoteBackup(meta.id)
        _state.update { s ->
            s.copy(remoteBackups = s.remoteBackups.filter { it.id != meta.id })
        }
        "Backup deleted from your account."
    }

    private companion object {
        const val TAG = "CairnBackup"
    }
}
