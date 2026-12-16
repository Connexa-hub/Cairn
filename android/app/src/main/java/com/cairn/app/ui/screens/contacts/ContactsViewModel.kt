package com.cairn.app.ui.screens.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.data.local.entity.PhoneNumberEntity
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the Contacts screen renders, in one snapshot. */
data class ContactsUiState(
    val all: List<ContactSummary> = emptyList(),
    val frequent: List<ContactSummary> = emptyList(),
    val recent: List<ContactSummary> = emptyList(),
    val missed: List<ContactSummary> = emptyList(),
    val groups: List<TagCount> = emptyList(),
    val loaded: Boolean = false
) {
    val favorites: List<ContactSummary> get() = all.filter { it.isFavorite }
}

@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val contactRepository: ContactRepository
) : ViewModel() {

    /** Legacy paged feed, kept for any other consumer. */
    val contacts = contactRepository.pagedContacts().cachedIn(viewModelScope)

    val uiState: StateFlow<ContactsUiState> = combine(
        contactRepository.summaries(),
        contactRepository.frequent(),
        contactRepository.recentContacts(),
        contactRepository.missedContacts(),
        contactRepository.tagCounts()
    ) { all, frequent, recent, missed, groups ->
        ContactsUiState(
            all = all,
            frequent = frequent,
            recent = recent,
            missed = missed,
            groups = groups,
            loaded = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactsUiState())

    /** Every number, so search matches secondary numbers too, not just the primary. */
    val allNumbers: StateFlow<List<PhoneNumberEntity>> = contactRepository.allNumbers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun summariesForGroup(tagId: Long): Flow<List<ContactSummary>> =
        contactRepository.summariesForTag(tagId)

    fun toggleFavorite(contact: ContactSummary) {
        viewModelScope.launch {
            contactRepository.toggleFavorite(contact.id, !contact.isFavorite)
        }
    }
}
