package com.cairn.app.ui.screens.dbhealth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.repository.CallLogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DbHealthState(
    val integrityStatus: String = "Not checked yet",
    val databaseSizeKb: Long = 0,
    val totalCalls: Long = 0,
    val totalContacts: Int = 0,
    val busy: Boolean = false
)

@HiltViewModel
class DatabaseHealthViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: CairnDatabase,
    private val callLogRepository: CallLogRepository,
    private val contactDao: ContactDao
) : ViewModel() {
    private val _state = MutableStateFlow(DbHealthState())
    val state: StateFlow<DbHealthState> = _state

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        try {
            val stats = callLogRepository.dashboardStats()
            _state.value = _state.value.copy(
                databaseSizeKb = database.databaseFileSizeBytes(context) / 1024,
                totalCalls = stats.totalCalls,
                totalContacts = contactDao.contactCount()
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(integrityStatus = "Could not read database: ${e.message}")
        }
    }

    fun runIntegrityCheck() = viewModelScope.launch {
        _state.value = _state.value.copy(busy = true, integrityStatus = "Checking…")
        try {
            val ok = callLogRepository.runIntegrityCheck()
            _state.value = _state.value.copy(
                busy = false,
                integrityStatus = if (ok) "OK — no corruption detected"
                else "Issue detected — restore from an encrypted backup in Settings > Backup"
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(busy = false, integrityStatus = "Check failed: ${e.message}")
        }
        refresh()
    }

    fun vacuum() = viewModelScope.launch {
        _state.value = _state.value.copy(busy = true)
        try {
            callLogRepository.vacuum()
            _state.value = _state.value.copy(busy = false, integrityStatus = "Optimized")
        } catch (e: Exception) {
            _state.value = _state.value.copy(busy = false, integrityStatus = "Optimize failed: ${e.message}")
        }
        refresh()
    }
}
