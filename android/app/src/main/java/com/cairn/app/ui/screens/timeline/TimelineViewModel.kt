package com.cairn.app.ui.screens.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.entity.TagEntity
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.domain.PhoneGrouping
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class TimelineGranularity { DAY, WEEK, MONTH, YEAR, ALL }

data class TimelineUiState(
    val availableYears: List<String> = emptyList(),
    val selectedYear: String? = null,
    val granularity: TimelineGranularity = TimelineGranularity.ALL
)

/** One row of the grouped history list: a day header or a call. */
sealed interface HistoryItem {
    val key: String

    data class Header(val label: String, val dateKey: String) : HistoryItem {
        override val key: String get() = "header-$dateKey"
    }

    data class Call(val summary: CallSummary) : HistoryItem {
        override val key: String
            get() = if (summary.groupDay.isNotEmpty()) {
                // One row per number+direction+day: the key must say so,
                // or incoming and outgoing rows would collide.
                "group-${summary.groupKey}-${summary.callType}-${summary.groupDay}"
            } else {
                "call-${summary.id}"
            }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val callLogRepository: CallLogRepository,
    private val callLogDao: CallLogDao,
    private val contactRepository: ContactRepository,
    preferencesRepository: PreferencesRepository
) : ViewModel() {

    /** "Group repeated calls" preference (default on; per direction+day). */
    private val groupRepeatedCalls: Flow<Boolean> =
        preferencesRepository.preferences.map { it.groupRepeatedCalls }

    /** Contacts for the "Add to existing contact" picker. */
    val contacts = contactRepository.allContacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Groups for the long-press "Add to group" sheet. */
    val groups: StateFlow<List<TagEntity>> = contactRepository.tags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Delete one archived call; [onDeleted] receives the row for undo. */
    fun deleteCall(callId: Long, onDeleted: (CallLogEntity?) -> Unit) {
        viewModelScope.launch {
            val entity = callLogDao.getById(callId)
            callLogDao.deleteById(callId)
            onDeleted(entity)
        }
    }

    fun restoreCall(entity: CallLogEntity) {
        viewModelScope.launch { callLogDao.restore(entity) }
    }

    /**
     * Delete one Recents row's calls only: same number, same direction,
     * same local day (v1.6.0). Other directions/days for the number
     * stay. [onDeleted] receives the exact rows so Undo restores them.
     */
    fun deleteGroup(summary: CallSummary, onDeleted: (List<CallLogEntity>) -> Unit) {
        viewModelScope.launch {
            val entities = callLogDao.getDayDirectionGroupCalls(
                summary.groupKey, summary.callType, summary.groupDay
            )
            callLogDao.deleteDayDirectionGroup(
                summary.groupKey, summary.callType, summary.groupDay
            )
            onDeleted(entities)
        }
    }

    fun restoreCalls(entities: List<CallLogEntity>) {
        viewModelScope.launch { callLogDao.restoreAll(entities) }
    }

    fun setFavorite(contactId: Long, favorite: Boolean) {
        viewModelScope.launch { contactRepository.toggleFavorite(contactId, favorite) }
    }

    fun addToGroup(contactId: Long, groupName: String) {
        val name = groupName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            var tagId = contactRepository.createTag(name, "#00D632")
            if (tagId == -1L) {
                tagId = groups.value.firstOrNull {
                    it.name.equals(name, ignoreCase = true)
                }?.id ?: -1L
            }
            if (tagId != -1L) contactRepository.applyTag(contactId, tagId)
        }
    }

    private val _uiState = MutableStateFlow(TimelineUiState())
    val uiState: StateFlow<TimelineUiState> = _uiState.asStateFlow()

    private val _rangeSelection = MutableStateFlow<Pair<LocalDate, LocalDate>?>(null)

    /**
     * Legacy entity feed. Home's "recent activity" collects this, so it stays
     * exactly as it was (range selection included).
     */
    val calls: Flow<PagingData<CallLogEntity>> = _rangeSelection
        .flatMapLatest { range ->
            if (range == null) callLogRepository.timeline()
            else callLogRepository.forRange(range.first, range.second)
        }
        .cachedIn(viewModelScope)

    // ---- 1.1 history: type-filtered summaries with day separators ----

    private val _typeFilter = MutableStateFlow<CallType?>(null)
    val typeFilter: StateFlow<CallType?> = _typeFilter.asStateFlow()

    fun setTypeFilter(type: CallType?) {
        _typeFilter.value = type
    }

    val history: Flow<PagingData<HistoryItem>> =
        combine(_typeFilter, groupRepeatedCalls) { type, grouped -> type to grouped }
        .flatMapLatest { (type, grouped) ->
            callLogRepository.historySummaries(type, grouped)
        }
        .map { pagingData ->
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            // insertSeparators needs the separator type to be a supertype of
            // the item type, so wrap summaries first, then add day headers.
            pagingData
                .map { HistoryItem.Call(it) }
                .insertSeparators<HistoryItem.Call, HistoryItem> { before, after ->
                    when {
                        after == null -> null
                        before == null -> headerFor(after.summary, today, zone)
                        PhoneGrouping.historyHeader(before.summary.timestampEpoch, today, zone) !=
                            PhoneGrouping.historyHeader(after.summary.timestampEpoch, today, zone) ->
                            headerFor(after.summary, today, zone)
                        else -> null
                    }
                }
        }
        .cachedIn(viewModelScope)

    private fun headerFor(summary: CallSummary, today: LocalDate, zone: ZoneId): HistoryItem.Header {
        val date = Instant.ofEpochMilli(summary.timestampEpoch).atZone(zone).toLocalDate()
        return HistoryItem.Header(
            label = PhoneGrouping.historyHeader(summary.timestampEpoch, today, zone),
            dateKey = date.toString()
        )
    }

    /** Missed/rejected calls since local midnight — the header stat. */
    val missedToday: StateFlow<Int> = callLogRepository.missedCountSince(
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Missed/rejected calls in the last 7 days. */
    val missedThisWeek: StateFlow<Int> = callLogRepository.missedCountSince(
        LocalDate.now().minusDays(6).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        viewModelScope.launch {
            try {
                val years = callLogRepository.availableYears()
                _uiState.update { it.copy(availableYears = years) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(availableYears = emptyList()) }
            }
        }
    }

    /** "Jump to 2021" — the year rail affordance described in the spec. */
    fun jumpToYear(year: String) {
        val y = year.toIntOrNull() ?: return
        _rangeSelection.value = LocalDate.of(y, 1, 1) to LocalDate.of(y, 12, 31)
        _uiState.update { it.copy(selectedYear = year, granularity = TimelineGranularity.YEAR) }
    }

    fun jumpToToday() {
        val today = LocalDate.now()
        _rangeSelection.value = today to today
        _uiState.update { it.copy(selectedYear = null, granularity = TimelineGranularity.DAY) }
    }

    fun jumpToThisWeek() {
        val today = LocalDate.now()
        _rangeSelection.value = today.minusDays(6) to today
        _uiState.update { it.copy(selectedYear = null, granularity = TimelineGranularity.WEEK) }
    }

    fun jumpToThisMonth() {
        val today = LocalDate.now()
        _rangeSelection.value = today.withDayOfMonth(1) to today
        _uiState.update { it.copy(selectedYear = null, granularity = TimelineGranularity.MONTH) }
    }

    fun clearRange() {
        _rangeSelection.value = null
        _uiState.update { it.copy(selectedYear = null, granularity = TimelineGranularity.ALL) }
    }
}
