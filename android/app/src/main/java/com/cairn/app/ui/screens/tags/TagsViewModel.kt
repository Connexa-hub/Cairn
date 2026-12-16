package com.cairn.app.ui.screens.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.local.entity.TagEntity
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TagsViewModel @Inject constructor(
    private val contactRepository: ContactRepository
) : ViewModel() {

    val tags: Flow<List<TagEntity>> = contactRepository.tags()
    val allContacts: Flow<List<ContactEntity>> = contactRepository.allContacts()

    // ---- 1.1 groups: counts, smart groups, rich member rows ----

    /** User groups with member counts, for the group cards. */
    val tagCounts: Flow<List<TagCount>> = contactRepository.tagCounts()

    /** Every contact as a rich row — feeds the add-people picker. */
    val allSummaries: Flow<List<ContactSummary>> = contactRepository.summaries()

    val favoriteSummaries: Flow<List<ContactSummary>> = contactRepository.favoriteSummaries()
    val frequent: Flow<List<ContactSummary>> = contactRepository.frequent()
    val recent: Flow<List<ContactSummary>> = contactRepository.recentContacts()
    val missed: Flow<List<ContactSummary>> = contactRepository.missedContacts()

    fun summariesForTag(tagId: Long): Flow<List<ContactSummary>> =
        contactRepository.summariesForTag(tagId)

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    fun contactsForTag(tagId: Long): Flow<List<ContactEntity>> =
        contactRepository.contactsForTag(tagId)

    fun createTag(name: String, colorHex: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val id = contactRepository.createTag(trimmed, colorHex)
                _status.value = if (id == -1L) {
                    "A tag named \"$trimmed\" already exists."
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Couldn't create tag: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun deleteTag(tagId: Long) {
        viewModelScope.launch {
            try {
                contactRepository.deleteTag(tagId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Couldn't delete tag: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun applyTag(contactId: Long, tagId: Long) {
        viewModelScope.launch {
            try {
                contactRepository.applyTag(contactId, tagId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Couldn't add contact to tag: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun removeTag(contactId: Long, tagId: Long) {
        viewModelScope.launch {
            try {
                contactRepository.removeTag(contactId, tagId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = "Couldn't remove contact from tag: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun clearStatus() {
        _status.value = null
    }
}
