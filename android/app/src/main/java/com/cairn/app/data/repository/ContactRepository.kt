package com.cairn.app.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.data.local.entity.*
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContactRepository @Inject constructor(
    private val dao: ContactDao
) {
    fun pagedContacts(): Flow<PagingData<ContactEntity>> =
        Pager(PagingConfig(pageSize = 60, prefetchDistance = 30, enablePlaceholders = false)) {
            dao.observeAll()
        }.flow

    fun favorites(): Flow<List<ContactEntity>> = dao.observeFavorites()

    fun contact(id: Long): Flow<ContactEntity?> = dao.observeById(id)
    fun numbersFor(contactId: Long): Flow<List<PhoneNumberEntity>> = dao.observeNumbersForContact(contactId)
    fun emailsFor(contactId: Long): Flow<List<EmailEntity>> = dao.observeEmailsForContact(contactId)
    fun addressesFor(contactId: Long): Flow<List<AddressEntity>> = dao.observeAddressesForContact(contactId)
    fun notesFor(contactId: Long): Flow<List<NoteEntity>> = dao.observeNotes("contact", contactId)
    fun tags(): Flow<List<TagEntity>> = dao.observeTags()
    fun tagsFor(contactId: Long): Flow<List<TagEntity>> = dao.observeTagsForContact(contactId)
    fun allContacts(): Flow<List<ContactEntity>> = dao.observeAllList()
    fun contactsForTag(tagId: Long): Flow<List<ContactEntity>> = dao.observeContactsForTag(tagId)

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite, System.currentTimeMillis())

    suspend fun addNote(contactId: Long, body: String) =
        dao.addNote(NoteEntity(ownerType = "contact", ownerId = contactId, body = body))

    suspend fun createTag(name: String, colorHex: String): Long = dao.addTag(TagEntity(name = name.trim(), colorHex = colorHex))
    suspend fun deleteTag(tagId: Long) = dao.deleteTag(tagId)
    suspend fun applyTag(contactId: Long, tagId: Long) = dao.tagContact(ContactTagCrossRef(contactId, tagId))
    suspend fun removeTag(contactId: Long, tagId: Long) = dao.untagContact(ContactTagCrossRef(contactId, tagId))

    suspend fun findByNumber(normalizedNumber: String): ContactEntity? {
        dao.findByNormalizedNumber(normalizedNumber)?.let { return it }
        // Fall back to suffix matching (last 9 digits) so country-code
        // differences between the call log and the address book still link.
        if (normalizedNumber.length >= 9) {
            return dao.findByNumberSuffix(normalizedNumber.takeLast(9))
        }
        return null
    }

    suspend fun searchByName(query: String): List<ContactEntity> = dao.searchByName(query)


    fun summaries(): Flow<List<ContactSummary>> = dao.observeSummaries()
    fun favoriteSummaries(): Flow<List<ContactSummary>> = dao.observeFavoriteSummaries()
    fun summariesForTag(tagId: Long): Flow<List<ContactSummary>> = dao.observeSummariesForTag(tagId)
    fun frequent(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeFrequent(limit)
    fun recentContacts(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeRecentContacts(limit)
    fun missedContacts(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeMissedContacts(limit)
    fun tagCounts(): Flow<List<TagCount>> = dao.observeTagCounts()
    fun allNumbers(): Flow<List<PhoneNumberEntity>> = dao.observeAllNumbers()
}
