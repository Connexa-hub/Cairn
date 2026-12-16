package com.cairn.app.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.data.local.entity.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContactRepository @Inject constructor(
    private val dao: ContactDao,
    private val callLogDao: CallLogDao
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


    /**
     * Cairn-native editor save: upserts the contact and replaces its
     * numbers/emails/addresses/tags/note wholesale. Returns the contact id.
     * Existing rows are updated in place (never REPLACE) so call history and
     * tag links survive an edit.
     */
    suspend fun saveContact(
        existingId: Long?,
        displayName: String,
        firstName: String?,
        lastName: String?,
        photoUri: String?,
        isFavorite: Boolean,
        androidLookupKey: String?,
        numbers: List<Pair<String, String>>,
        emails: List<Pair<String, String>>,
        addresses: List<Pair<String, String>>,
        tagNames: List<String>,
        note: String?
    ): Long {
        val now = System.currentTimeMillis()
        val existing = existingId?.let { dao.getById(it) }
        val entity = ContactEntity(
            id = existing?.id ?: 0,
            displayName = displayName.trim(),
            firstName = firstName?.trim()?.takeIf { it.isNotEmpty() },
            lastName = lastName?.trim()?.takeIf { it.isNotEmpty() },
            photoUri = photoUri,
            isFavorite = isFavorite,
            androidLookupKey = androidLookupKey ?: existing?.androidLookupKey,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        val id = if (existing != null) {
            dao.update(entity); existing.id
        } else {
            dao.upsert(entity)
        }
        dao.deleteNumbersForContact(id)
        dao.upsertPhoneNumbers(numbers.map { (number, label) ->
            PhoneNumberEntity(
                contactId = id,
                number = number.trim(),
                normalizedNumber = normalizeNumber(number),
                label = label.ifBlank { "mobile" }
            )
        }.distinctBy { it.normalizedNumber })
        dao.deleteEmailsForContact(id)
        dao.upsertEmails(emails.map { (address, label) ->
            EmailEntity(contactId = id, address = address.trim(), label = label.ifBlank { "other" })
        }.distinctBy { it.address.lowercase() })
        dao.deleteAddressesForContact(id)
        dao.upsertAddresses(addresses.map { (text, label) ->
            AddressEntity(contactId = id, street = text.trim(), label = label.ifBlank { "home" })
        })
        dao.deleteTagsForContact(id)
        tagNames.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            .forEach { name ->
                var tagId = dao.addTag(TagEntity(name = name))
                if (tagId == -1L) {
                    // Tag already exists (IGNORE conflict): find it by name.
                    tagId = dao.observeTags().first()
                        .firstOrNull { it.name.equals(name, ignoreCase = true) }?.id ?: -1L
                }
                if (tagId != -1L) dao.tagContact(ContactTagCrossRef(id, tagId))
            }
        dao.deleteNotesForContact(id)
        if (!note.isNullOrBlank()) {
            dao.addNote(NoteEntity(ownerType = "contact", ownerId = id, body = note.trim()))
        }
        // Link past calls from this number to the saved contact so Recents
        // and call details show the name straight away.
        runCatching { callLogDao.relinkUnmatchedCalls() }
        return id
    }

    suspend fun setLookupKey(id: Long, lookupKey: String?) =
        dao.setLookupKey(id, lookupKey, System.currentTimeMillis())

    fun summaries(): Flow<List<ContactSummary>> = dao.observeSummaries()
    fun favoriteSummaries(): Flow<List<ContactSummary>> = dao.observeFavoriteSummaries()
    fun summariesForTag(tagId: Long): Flow<List<ContactSummary>> = dao.observeSummariesForTag(tagId)
    fun frequent(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeFrequent(limit)
    fun recentContacts(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeRecentContacts(limit)
    fun missedContacts(limit: Int = 30): Flow<List<ContactSummary>> = dao.observeMissedContacts(limit)
    fun tagCounts(): Flow<List<TagCount>> = dao.observeTagCounts()
    fun allNumbers(): Flow<List<PhoneNumberEntity>> = dao.observeAllNumbers()
}

/** Digits with a leading + preserved — matches the importer's normalization. */
fun normalizeNumber(raw: String): String {
    val trimmed = raw.trim()
    val digits = trimmed.filter { it.isDigit() }
    return if (trimmed.startsWith("+")) "+$digits" else digits
}
