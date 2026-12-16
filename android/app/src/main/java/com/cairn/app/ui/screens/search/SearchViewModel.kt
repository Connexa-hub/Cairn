package com.cairn.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val callLogRepository: CallLogRepository,
    private val contactRepository: ContactRepository,
    private val preferencesRepository: PreferencesRepository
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

    /**
     * Contact matches enriched with primary number / photo / call count so
     * result rows can offer one-tap call & message. Falls back to a bare
     * summary until the summaries flow has emitted.
     */
    val contactResults: StateFlow<List<ContactSummary>> = combine(
        contacts,
        contactRepository.summaries()
    ) { matches, summaries ->
        val byId = summaries.associateBy { it.id }
        matches.map { contact ->
            byId[contact.id] ?: ContactSummary(
                id = contact.id,
                displayName = contact.displayName,
                photoUri = contact.photoUri,
                isFavorite = contact.isFavorite,
                primaryNumber = null,
                primaryLabel = null,
                callCount = 0,
                lastCallEpoch = null
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Shown before typing: the people you call most (favorites if no history). */
    val suggested: StateFlow<List<ContactSummary>> = combine(
        contactRepository.frequent(12),
        contactRepository.favoriteSummaries()
    ) { frequent, favorites ->
        frequent.ifEmpty { favorites.take(12) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }

    /**
     * Persist a submitted / acted-on query into search history (shown as
     * chips on the empty search screen). Blank queries are ignored; the
     * repository owns dedupe/capping.
     */
    fun recordSearch(query: String = _query.value) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { preferencesRepository.addSearchHistory(trimmed) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { preferencesRepository.clearSearchHistory() }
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
