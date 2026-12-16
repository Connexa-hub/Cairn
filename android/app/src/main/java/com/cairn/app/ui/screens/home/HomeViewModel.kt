package com.cairn.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class HomeUiState(
    val favorites: List<ContactSummary> = emptyList(),
    val frequent: List<ContactSummary> = emptyList(),
    val recentContacts: List<ContactSummary> = emptyList(),
    val missedContacts: List<ContactSummary> = emptyList(),
    val contactCount: Int = 0,
    val groupCount: Int = 0,
    val recentCalls: List<CallSummary> = emptyList(),
    val missedToday: Int = 0,
    val totalCalls: Long = 0,
    val loaded: Boolean = false
) {
    val isEmptyArchive: Boolean
        get() = loaded && contactCount == 0 && totalCalls == 0L && recentCalls.isEmpty()
}

/**
 * Everything the phone-app front door needs, as one hot state flow.
 * People lists are capped (smart-group counts therefore read "30+" at the
 * cap); the archived-call total comes from the dashboard aggregate.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val contactRepository: ContactRepository,
    private val callLogRepository: CallLogRepository
) : ViewModel() {

    private val totalCalls = MutableStateFlow(0L)

    private val people = combine(
        contactRepository.favoriteSummaries(),
        contactRepository.frequent(SMART_GROUP_CAP),
        contactRepository.recentContacts(SMART_GROUP_CAP),
        contactRepository.missedContacts(SMART_GROUP_CAP),
        contactRepository.tagCounts()
    ) { favorites, frequent, recent, missed, tags ->
        People(favorites, frequent, recent, missed, tags.size)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        people,
        contactRepository.summaries().map { it.size },
        callLogRepository.recentSummaries(RECENT_CALLS),
        callLogRepository.missedCountSince(startOfTodayEpoch()),
        totalCalls
    ) { people, contactCount, recentCalls, missedToday, total ->
        HomeUiState(
            favorites = people.favorites,
            frequent = people.frequent,
            recentContacts = people.recentContacts,
            missedContacts = people.missedContacts,
            contactCount = contactCount,
            groupCount = people.groupCount,
            recentCalls = recentCalls,
            missedToday = missedToday,
            totalCalls = total,
            loaded = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch {
            try {
                totalCalls.value = callLogRepository.dashboardStats().totalCalls
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The rest of Home is flow-driven and still renders; the
                // calls stat simply stays at its last known value.
            }
        }
    }

    private data class People(
        val favorites: List<ContactSummary>,
        val frequent: List<ContactSummary>,
        val recentContacts: List<ContactSummary>,
        val missedContacts: List<ContactSummary>,
        val groupCount: Int
    )

    private fun startOfTodayEpoch(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        const val SMART_GROUP_CAP = 30
        private const val RECENT_CALLS = 20
    }
}
