package com.cairn.app.ui.screens.contactdetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.repository.CallLogRepository
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val contactRepository: ContactRepository,
    private val callLogRepository: CallLogRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val contactId: Long = savedStateHandle.get<Long>("contactId") ?: 0L

    val contact = contactRepository.contact(contactId)
    val numbers = contactRepository.numbersFor(contactId)
    val emails = contactRepository.emailsFor(contactId)
    val addresses = contactRepository.addressesFor(contactId)
    val notes = contactRepository.notesFor(contactId)
    val tags = contactRepository.tagsFor(contactId)
    val allTags = contactRepository.tags()
    val calls = callLogRepository.forContact(contactId).cachedIn(viewModelScope)

    /** Call count / last-call stats for the hero stat strip. */
    val summary: Flow<ContactSummary?> = contactRepository.summaries()
        .map { summaries -> summaries.firstOrNull { it.id == contactId } }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    fun toggleFavorite(current: Boolean) = viewModelScope.launch {
        contactRepository.toggleFavorite(contactId, !current)
    }

    fun addNote(body: String) = viewModelScope.launch {
        if (body.isNotBlank()) contactRepository.addNote(contactId, body.trim())
    }

    fun applyTag(tagId: Long) = viewModelScope.launch {
        try {
            contactRepository.applyTag(contactId, tagId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _status.value = "Couldn't add tag: ${e.message ?: "unknown error"}"
        }
    }

    fun removeTag(tagId: Long) = viewModelScope.launch {
        try {
            contactRepository.removeTag(contactId, tagId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _status.value = "Couldn't remove tag: ${e.message ?: "unknown error"}"
        }
    }

    /** Creates a tag and immediately applies it to this contact. */
    fun createTag(name: String, colorHex: String = "#00D632") {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val id = contactRepository.createTag(trimmed, colorHex)
                if (id == -1L) {
                    _status.value = "A tag named \"$trimmed\" already exists."
                } else {
                    contactRepository.applyTag(contactId, id)
                    _status.value = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Couldn't create tag: ${e.message ?: "unknown error"}"
            }
        }
    }

    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    /** Per-contact default calling SIM: slot 0/1, or null = ask/default. */
    fun setDefaultSim(slot: Int?) = viewModelScope.launch {
        preferencesRepository.setPerContactSim(contactId, slot)
    }

    fun setBlocked(number: String, blocked: Boolean) = viewModelScope.launch {
        val normalized = number.filter { it.isDigit() }.takeLast(15)
        if (normalized.isEmpty()) return@launch
        val current = preferencesRepository.current().blockedNumbers
        preferencesRepository.setBlockedNumbers(
            if (blocked) current + normalized else current - normalized
        )
    }

    fun clearStatus() {
        _status.value = null
    }
}
