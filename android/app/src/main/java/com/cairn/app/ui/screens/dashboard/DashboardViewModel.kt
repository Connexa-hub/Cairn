package com.cairn.app.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.data.repository.DashboardStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DashboardUiState(
    val loading: Boolean = true,
    val stats: DashboardStats? = null,
    val mostContactedName: String? = null,
    /** Rich version of the most-contacted person: photo, number, call count. */
    val mostContacted: ContactSummary? = null,
    val contactCount: Int = 0,
    val favoritesCount: Int = 0,
    val missedTotal: Int = 0,
    val error: String? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val callLogRepository: CallLogRepository,
    private val contactRepository: ContactRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, error = null)
            try {
                val stats = callLogRepository.dashboardStats()
                // frequent(1) is the most-contacted person with photo/number
                // attached; fall back to a plain name lookup if it is empty.
                val mostContacted = contactRepository.frequent(1).first().firstOrNull()
                val mostContactedName = mostContacted?.displayName
                    ?: stats.mostContactedContactId?.let { id ->
                        contactRepository.contact(id).first()?.displayName
                    }
                _uiState.value = DashboardUiState(
                    loading = false,
                    stats = stats,
                    mostContactedName = mostContactedName,
                    mostContacted = mostContacted,
                    contactCount = contactRepository.summaries().first().size,
                    favoritesCount = contactRepository.favoriteSummaries().first().size,
                    missedTotal = callLogRepository.missedCountSince(0L).first(),
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = e.message ?: "Couldn't load statistics."
                )
            }
        }
    }
}
