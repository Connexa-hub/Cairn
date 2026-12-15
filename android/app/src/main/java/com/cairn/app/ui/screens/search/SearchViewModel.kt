package com.cairn.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val callLogRepository: CallLogRepository,
    private val contactRepository: ContactRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /**
     * 120ms debounce keeps search feeling instant while avoiding a query
     * dispatch on every single keystroke during fast typing.
     */
    val results: Flow<PagingData<CallLogEntity>> = _query
        .debounce(120)
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.isBlank()) emptyFlow() else callLogRepository.search(q)
        }
        .cachedIn(viewModelScope)

    /**
     * Matching contacts, shown above call results. Only searched when the
     * query contains letters (a bare number can't be a name), and query
     * keywords ("missed", "March", "2023"…) are stripped so "David 2023"
     * still finds David.
     */
    val contacts: StateFlow<List<ContactEntity>> = _query
        .debounce(120)
        .distinctUntilChanged()
        .flatMapLatest { q ->
            val nameQuery = nameQueryFrom(q)
            if (nameQuery == null) {
                flowOf(emptyList())
            } else {
                flow {
                    emit(
                        try {
                            val matches = contactRepository.searchByName(nameQuery)
                            if (matches.isEmpty() && nameQuery.contains(' ')) {
                                contactRepository.searchByName(nameQuery.substringBefore(' '))
                            } else {
                                matches
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emptyList()
                        }
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    // Surfaced in the UI as helper chips so users discover the query language.
    val exampleQueries = listOf(
        "David 2023",
        "missed calls in March",
        "calls ending in 4421",
        "calls longer than 20 minutes",
        "outgoing this week"
    )

    private fun nameQueryFrom(rawQuery: String): String? {
        if (rawQuery.none { it.isLetter() }) return null
        val keywords = setOf(
            "call", "calls", "in", "the", "from", "to", "with", "me", "my", "all",
            "show", "find", "missed", "incoming", "outgoing", "rejected", "declined",
            "blocked", "unknown", "today", "yesterday", "this", "last", "week",
            "month", "longer", "than", "more", "over", "ending", "starting", "with",
            "january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december"
        )
        val tokens = rawQuery.lowercase()
            .split(Regex("[^\\p{L}]+"))
            .filter { it.isNotBlank() && it !in keywords }
        return tokens.joinToString(" ").ifBlank { null }
    }
}
