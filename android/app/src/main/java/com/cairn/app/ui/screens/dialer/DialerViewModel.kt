package com.cairn.app.ui.screens.dialer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.domain.PhoneGrouping
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** One dialable number belonging to a contact, for T9 matching. */
data class DialerEntry(
    val contactId: Long,
    val name: String,
    val photoUri: String?,
    val isFavorite: Boolean,
    val number: String,
    val label: String,
    val callCount: Int
)

@HiltViewModel
class DialerViewModel @Inject constructor(
    contactRepository: ContactRepository
) : ViewModel() {

    /** Every contact number in the archive, favorites/most-called first. */
    val entries: StateFlow<List<DialerEntry>> = combine(
        contactRepository.summaries(),
        contactRepository.allNumbers()
    ) { summaries, numbers ->
        val byId = summaries.associateBy { it.id }
        numbers.mapNotNull { phone ->
            val summary = byId[phone.contactId] ?: return@mapNotNull null
            DialerEntry(
                contactId = summary.id,
                name = summary.displayName,
                photoUri = summary.photoUri,
                isFavorite = summary.isFavorite,
                number = phone.number,
                label = phone.label,
                callCount = summary.callCount
            )
        }.distinctBy { it.contactId to it.number.filter { ch -> ch.isDigit() } }
            .sortedWith(
                compareByDescending<DialerEntry> { it.isFavorite }
                    .thenByDescending { it.callCount }
                    .thenBy { it.name.lowercase() }
            )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<DialerEntry>> = contactRepository.favoriteSummaries()
        .combine(entries) { favoriteSummaries, all ->
            val favoriteIds = favoriteSummaries.map { it.id }.toSet()
            // One entry per favorite contact (their first/best number).
            all.filter { it.contactId in favoriteIds }
                .distinctBy { it.contactId }
                .take(12)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/**
 * Rank T9/number matches for [typed]: exact number prefix first, then name
 * T9 prefix, then favorites and frequently-called contacts.
 */
fun rankDialerMatches(entries: List<DialerEntry>, typed: String, limit: Int = 30): List<DialerEntry> {
    val digits = typed.filter { it.isDigit() }
    if (digits.isEmpty()) return emptyList()
    return entries
        .filter { PhoneGrouping.dialerMatches(typed, it.name, it.number) }
        .sortedWith(
            compareByDescending<DialerEntry> {
                it.number.filter { ch -> ch.isDigit() }.startsWith(digits)
            }.thenByDescending {
                it.name.split(Regex("[^A-Za-z]+")).any { word ->
                    PhoneGrouping.t9Digits(word).startsWith(digits)
                }
            }.thenByDescending { it.isFavorite }
                .thenByDescending { it.callCount }
                .thenBy { it.name.lowercase() }
        )
        .take(limit)
}
