package com.cairn.app.ui.screens.archive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.data.repository.CallLogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArchiveExplorerViewModel @Inject constructor(
    private val callLogRepository: CallLogRepository
) : ViewModel() {

    private val _selectedType = MutableStateFlow<CallType?>(null)
    val selectedType: StateFlow<CallType?> = _selectedType.asStateFlow()

    private val _selectedYear = MutableStateFlow<Int?>(null)
    val selectedYear: StateFlow<Int?> = _selectedYear.asStateFlow()

    private val _availableYears = MutableStateFlow<List<String>>(emptyList())
    val availableYears: StateFlow<List<String>> = _availableYears.asStateFlow()

    /** Whole-archive size for the stats header (unfiltered). */
    private val _totalCalls = MutableStateFlow(0L)
    val totalCalls: StateFlow<Long> = _totalCalls.asStateFlow()

    val calls: Flow<PagingData<CallLogEntity>> =
        combine(_selectedType, _selectedYear) { type, year -> type to year }
            .flatMapLatest { (type, year) ->
                callLogRepository.archiveFiltered(type, year)
            }
            .cachedIn(viewModelScope)

    init {
        viewModelScope.launch {
            try {
                _availableYears.value = callLogRepository.availableYears()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _availableYears.value = emptyList()
            }
            try {
                _totalCalls.value = callLogRepository.dashboardStats().totalCalls
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stats header simply stays at zero; filtering still works.
            }
        }
    }

    fun setType(type: CallType?) {
        _selectedType.value = type
    }

    fun setYear(year: Int?) {
        _selectedYear.value = year
    }

    fun clearFilters() {
        _selectedType.value = null
        _selectedYear.value = null
    }
}
