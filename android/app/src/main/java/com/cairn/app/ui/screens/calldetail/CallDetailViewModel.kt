package com.cairn.app.ui.screens.calldetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.repository.ContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CallDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val callLogDao: CallLogDao,
    private val contactRepository: ContactRepository
) : ViewModel() {
    private val callId: Long = savedStateHandle.get<Long>("callId") ?: 0L
    val call = callLogDao.observeById(callId)

    /** The linked contact (photo / live name), when this call has one. */
    val contact: Flow<ContactEntity?> = call.flatMapLatest { entity ->
        val contactId = entity?.contactId
        if (contactId == null) flowOf(null) else contactRepository.contact(contactId)
    }

    /** Contacts for the "Add to existing contact" picker. */
    val contacts: Flow<List<ContactEntity>> = contactRepository.allContacts()

    fun saveNote(note: String) = viewModelScope.launch {
        callLogDao.setNote(callId, note.ifBlank { null })
    }
}
