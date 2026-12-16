package com.cairn.app.data.local.dao

import androidx.paging.PagingSource
import androidx.room.*
import com.cairn.app.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(contact: ContactEntity): Long

    /** In-place update for existing contacts: REPLACE would delete+recreate
     *  the row, cascading away tag assignments and detaching calls. */
    @androidx.room.Update
    suspend fun update(contact: ContactEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(contacts: List<ContactEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPhoneNumbers(numbers: List<PhoneNumberEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmails(emails: List<EmailEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAddresses(addresses: List<AddressEntity>)

    @Query("SELECT * FROM contacts ORDER BY displayName COLLATE NOCASE ASC")
    fun observeAll(): PagingSource<Int, ContactEntity>

    @Query("SELECT * FROM contacts WHERE isFavorite = 1 ORDER BY displayName COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun getById(id: Long): ContactEntity?

    @Query("SELECT * FROM contacts WHERE androidLookupKey = :lookupKey LIMIT 1")
    suspend fun getByLookupKey(lookupKey: String): ContactEntity?

    @Query("SELECT * FROM contacts ORDER BY displayName COLLATE NOCASE ASC")
    fun observeAllList(): Flow<List<ContactEntity>>

    @Query("DELETE FROM phone_numbers WHERE contactId = :contactId")
    suspend fun deleteNumbersForContact(contactId: Long)

    @Query("DELETE FROM emails WHERE contactId = :contactId")
    suspend fun deleteEmailsForContact(contactId: Long)

    @Query("DELETE FROM addresses WHERE contactId = :contactId")
    suspend fun deleteAddressesForContact(contactId: Long)

    @Query("DELETE FROM notes WHERE ownerType = 'contact' AND ownerId = :contactId")
    suspend fun deleteNotesForContact(contactId: Long)

    @Query("DELETE FROM contact_tags WHERE contactId = :contactId")
    suspend fun deleteTagsForContact(contactId: Long)

    @Query("UPDATE contacts SET androidLookupKey = :lookupKey, updatedAt = :now WHERE id = :id")
    suspend fun setLookupKey(id: Long, lookupKey: String?, now: Long)

    @Query("SELECT * FROM contacts WHERE id = :id")
    fun observeById(id: Long): Flow<ContactEntity?>

    @Query("SELECT * FROM phone_numbers WHERE contactId = :contactId")
    fun observeNumbersForContact(contactId: Long): Flow<List<PhoneNumberEntity>>

    @Query("SELECT * FROM emails WHERE contactId = :contactId")
    fun observeEmailsForContact(contactId: Long): Flow<List<EmailEntity>>

    @Query("SELECT * FROM addresses WHERE contactId = :contactId")
    fun observeAddressesForContact(contactId: Long): Flow<List<AddressEntity>>

    @Query("""
        SELECT c.* FROM contacts c
        INNER JOIN phone_numbers p ON p.contactId = c.id
        WHERE p.normalizedNumber = :normalizedNumber
        LIMIT 1
    """)
    suspend fun findByNormalizedNumber(normalizedNumber: String): ContactEntity?

    /** Suffix match so +1-555-… in the call log still finds a contact stored in national format (and vice versa). */
    @Query("""
        SELECT c.* FROM contacts c
        INNER JOIN phone_numbers p ON p.contactId = c.id
        WHERE p.normalizedNumber LIKE '%' || :suffix
        LIMIT 1
    """)
    suspend fun findByNumberSuffix(suffix: String): ContactEntity?

    @Query("""
        SELECT c.* FROM contacts c
        WHERE c.displayName LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY c.displayName ASC LIMIT 50
    """)
    suspend fun searchByName(query: String): List<ContactEntity>

    @Query("UPDATE contacts SET isFavorite = :isFavorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean, now: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTag(tag: TagEntity): Long

    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun tagContact(crossRef: ContactTagCrossRef)

    @Delete
    suspend fun untagContact(crossRef: ContactTagCrossRef)

    @Query("""
        SELECT c.* FROM contacts c
        INNER JOIN contact_tags ct ON ct.contactId = c.id
        WHERE ct.tagId = :tagId
        ORDER BY c.displayName ASC
    """)
    fun observeContactsForTag(tagId: Long): Flow<List<ContactEntity>>

    @Query("""
        SELECT t.* FROM tags t
        INNER JOIN contact_tags ct ON ct.tagId = t.id
        WHERE ct.contactId = :contactId
        ORDER BY t.name ASC
    """)
    fun observeTagsForContact(contactId: Long): Flow<List<TagEntity>>

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTag(tagId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addNote(note: NoteEntity): Long

    @Query("SELECT * FROM notes WHERE ownerType = :ownerType AND ownerId = :ownerId ORDER BY createdAt DESC")
    fun observeNotes(ownerType: String, ownerId: Long): Flow<List<NoteEntity>>

    @Query("SELECT COUNT(*) FROM contacts")
    suspend fun contactCount(): Int

    // ---- 1.1 summaries: real contact-list rows in one query ----

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               (SELECT COUNT(*) FROM call_logs cl WHERE cl.contactId = c.id) AS callCount,
               (SELECT MAX(cl.timestampEpoch) FROM call_logs cl WHERE cl.contactId = c.id) AS lastCallEpoch
        FROM contacts c ORDER BY c.displayName COLLATE NOCASE ASC
    """)
    fun observeSummaries(): Flow<List<ContactSummary>>

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               (SELECT COUNT(*) FROM call_logs cl WHERE cl.contactId = c.id) AS callCount,
               (SELECT MAX(cl.timestampEpoch) FROM call_logs cl WHERE cl.contactId = c.id) AS lastCallEpoch
        FROM contacts c WHERE c.isFavorite = 1 ORDER BY c.displayName COLLATE NOCASE ASC
    """)
    fun observeFavoriteSummaries(): Flow<List<ContactSummary>>

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               (SELECT COUNT(*) FROM call_logs cl WHERE cl.contactId = c.id) AS callCount,
               (SELECT MAX(cl.timestampEpoch) FROM call_logs cl WHERE cl.contactId = c.id) AS lastCallEpoch
        FROM contacts c INNER JOIN contact_tags ct ON ct.contactId = c.id
        WHERE ct.tagId = :tagId ORDER BY c.displayName COLLATE NOCASE ASC
    """)
    fun observeSummariesForTag(tagId: Long): Flow<List<ContactSummary>>

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               COUNT(cl.id) AS callCount, MAX(cl.timestampEpoch) AS lastCallEpoch
        FROM contacts c INNER JOIN call_logs cl ON cl.contactId = c.id
        GROUP BY c.id ORDER BY callCount DESC, lastCallEpoch DESC LIMIT :limit
    """)
    fun observeFrequent(limit: Int): Flow<List<ContactSummary>>

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               COUNT(cl.id) AS callCount, MAX(cl.timestampEpoch) AS lastCallEpoch
        FROM contacts c INNER JOIN call_logs cl ON cl.contactId = c.id
        GROUP BY c.id ORDER BY lastCallEpoch DESC LIMIT :limit
    """)
    fun observeRecentContacts(limit: Int): Flow<List<ContactSummary>>

    @Query("""
        SELECT c.id AS id, c.displayName AS displayName, c.firstName AS firstName, c.lastName AS lastName, c.photoUri AS photoUri,
               c.isFavorite AS isFavorite,
               (SELECT p.number FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryNumber,
               (SELECT p.label FROM phone_numbers p WHERE p.contactId = c.id ORDER BY p.id ASC LIMIT 1) AS primaryLabel,
               COUNT(cl.id) AS callCount, MAX(cl.timestampEpoch) AS lastCallEpoch
        FROM contacts c INNER JOIN call_logs cl ON cl.contactId = c.id
        WHERE cl.callType IN ('MISSED', 'REJECTED')
        GROUP BY c.id ORDER BY lastCallEpoch DESC LIMIT :limit
    """)
    fun observeMissedContacts(limit: Int): Flow<List<ContactSummary>>

    @Query("""
        SELECT t.id AS id, t.name AS name, t.colorHex AS colorHex,
               (SELECT COUNT(*) FROM contact_tags ct WHERE ct.tagId = t.id) AS contactCount
        FROM tags t ORDER BY t.name COLLATE NOCASE ASC
    """)
    fun observeTagCounts(): Flow<List<TagCount>>

    @Query("SELECT * FROM phone_numbers ORDER BY contactId ASC, id ASC")
    fun observeAllNumbers(): Flow<List<PhoneNumberEntity>>
}

data class ContactSummary(
    val id: Long,
    val displayName: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val photoUri: String?,
    val isFavorite: Boolean,
    val primaryNumber: String?,
    val primaryLabel: String?,
    val callCount: Int,
    val lastCallEpoch: Long?
)

data class TagCount(val id: Long, val name: String, val colorHex: String, val contactCount: Int)
