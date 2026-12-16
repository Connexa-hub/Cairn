package com.cairn.app.domain

import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.local.entity.ContactTagCrossRef
import com.cairn.app.data.local.entity.NoteEntity
import kotlinx.coroutines.flow.first
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Merge Contacts with Same Name": pure grouping logic (unit-tested)
 * plus [DuplicateMerger], the repository-level helper that performs a
 * confirmed merge against the existing DAOs/database.
 */
object DuplicateMerge {

    data class Candidate(val id: Long, val name: String, val createdAt: Long)

    /** Members are sorted oldest-first; [survivor] is the contact kept. */
    data class Group(
        val normalizedName: String,
        val displayName: String,
        val members: List<Candidate>
    ) {
        val survivor: Candidate get() = members.first()
        val duplicates: List<Candidate> get() = members.drop(1)
    }

    /**
     * Case/diacritic/punctuation-insensitive, word-order-insensitive key,
     * so "José  Smith", "smith, jose" and "JOSE SMITH" group together.
     * Blank names normalize to "" and are never grouped.
     */
    fun normalizeName(name: String): String {
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
        val ascii = decomposed.replace(Regex("\\p{Mn}+"), "")
        val tokens = ascii.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotEmpty() }
        return tokens.sorted().joinToString(" ")
    }

    /** Groups of 2+ contacts sharing a normalized name, largest first. */
    fun groupDuplicates(candidates: List<Candidate>): List<Group> =
        candidates
            .filter { normalizeName(it.name).isNotEmpty() }
            .groupBy { normalizeName(it.name) }
            .values
            .filter { it.size > 1 }
            .map { members ->
                val sorted = members.sortedWith(compareBy({ it.createdAt }, { it.id }))
                Group(
                    normalizedName = normalizeName(sorted.first().name),
                    displayName = sorted.first().name.trim(),
                    members = sorted
                )
            }
            .sortedWith(compareByDescending<Group> { it.members.size }.thenBy { it.displayName.lowercase(Locale.ROOT) })

    /** Keep the first occurrence of each key, preserving order. */
    fun <T> dedupeBy(items: List<T>, key: (T) -> String): List<T> {
        val seen = mutableSetOf<String>()
        return items.filter { seen.add(key(it)) }
    }
}

data class MergeOutcome(
    val survivorId: Long,
    val mergedCount: Int,
    val numbersAdded: Int,
    val emailsAdded: Int
)

/**
 * Performs a user-confirmed merge: every number, email, address, tag and
 * note from the duplicates is combined into the oldest contact, call-log
 * rows are re-pointed at the survivor (history is never lost), and only
 * then are the duplicate contact rows deleted.
 *
 * ContactDao has no delete-contact query, so the final delete (and the
 * call-log re-point, which also has no DAO method) runs as raw SQL on the
 * same Room database in one transaction. Foreign keys cascade the
 * duplicates' child rows. A follow-up Room update on the survivor makes
 * Room's invalidation tracker refresh all contact Flows.
 */
@Singleton
class DuplicateMerger @Inject constructor(
    private val dao: ContactDao,
    private val database: CairnDatabase
) {
    suspend fun merge(group: DuplicateMerge.Group): MergeOutcome {
        val survivor = dao.getById(group.survivor.id)
            ?: return MergeOutcome(group.survivor.id, 0, 0, 0)
        val duplicates = group.duplicates.mapNotNull { dao.getById(it.id) }
        if (duplicates.isEmpty()) return MergeOutcome(survivor.id, 0, 0, 0)

        val existingNumbers = dao.observeNumbersForContact(survivor.id).first()
        val existingEmails = dao.observeEmailsForContact(survivor.id).first()
        val existingAddresses = dao.observeAddressesForContact(survivor.id).first()

        val newNumbers = DuplicateMerge.dedupeBy(
            duplicates.flatMap { dao.observeNumbersForContact(it.id).first() }
                .filter { candidate ->
                    existingNumbers.none { it.normalizedNumber == candidate.normalizedNumber }
                }
        ) { it.normalizedNumber }
        if (newNumbers.isNotEmpty()) {
            dao.upsertPhoneNumbers(newNumbers.map { it.copy(id = 0, contactId = survivor.id) })
        }

        val newEmails = DuplicateMerge.dedupeBy(
            duplicates.flatMap { dao.observeEmailsForContact(it.id).first() }
                .filter { candidate ->
                    existingEmails.none { it.address.equals(candidate.address, ignoreCase = true) }
                }
        ) { it.address.lowercase(Locale.ROOT) }
        if (newEmails.isNotEmpty()) {
            dao.upsertEmails(newEmails.map { it.copy(id = 0, contactId = survivor.id) })
        }

        fun addressKey(street: String?, city: String?, region: String?, postal: String?, country: String?) =
            listOf(street, city, region, postal, country)
                .joinToString("|") { it?.trim()?.lowercase(Locale.ROOT).orEmpty() }

        val newAddresses = DuplicateMerge.dedupeBy(
            duplicates.flatMap { dao.observeAddressesForContact(it.id).first() }
                .filter { candidate ->
                    existingAddresses.none {
                        addressKey(it.street, it.city, it.region, it.postalCode, it.country) ==
                            addressKey(candidate.street, candidate.city, candidate.region, candidate.postalCode, candidate.country)
                    }
                }
        ) { addressKey(it.street, it.city, it.region, it.postalCode, it.country) }
        if (newAddresses.isNotEmpty()) {
            dao.upsertAddresses(newAddresses.map { it.copy(id = 0, contactId = survivor.id) })
        }

        // Tags and notes move over before the duplicates disappear.
        for (duplicate in duplicates) {
            for (tag in dao.observeTagsForContact(duplicate.id).first()) {
                dao.tagContact(ContactTagCrossRef(contactId = survivor.id, tagId = tag.id))
            }
            for (note in dao.observeNotes("contact", duplicate.id).first()) {
                dao.addNote(
                    NoteEntity(
                        ownerType = "contact",
                        ownerId = survivor.id,
                        body = note.body,
                        createdAt = note.createdAt
                    )
                )
            }
        }

        val mergedSurvivor = survivor.copy(
            firstName = survivor.firstName ?: duplicates.firstNotNullOfOrNull { it.firstName },
            lastName = survivor.lastName ?: duplicates.firstNotNullOfOrNull { it.lastName },
            photoUri = survivor.photoUri ?: duplicates.firstNotNullOfOrNull { it.photoUri },
            isFavorite = survivor.isFavorite || duplicates.any { it.isFavorite },
            updatedAt = System.currentTimeMillis()
        )
        dao.update(mergedSurvivor)

        // Re-point archived calls, drop copied notes, delete duplicates.
        val duplicateIds = duplicates.map { it.id }
        val placeholders = duplicateIds.joinToString(",") { "?" }
        val sql = database.openHelper.writableDatabase
        sql.beginTransaction()
        try {
            sql.execSQL(
                "UPDATE call_logs SET contactId = ? WHERE contactId IN ($placeholders)",
                arrayOf<Any>(survivor.id, *duplicateIds.toTypedArray())
            )
            sql.execSQL(
                "DELETE FROM notes WHERE ownerType = 'contact' AND ownerId IN ($placeholders)",
                duplicateIds.toTypedArray()
            )
            sql.execSQL(
                "DELETE FROM contacts WHERE id IN ($placeholders)",
                duplicateIds.toTypedArray()
            )
            sql.setTransactionSuccessful()
        } finally {
            sql.endTransaction()
        }

        // Room write after raw SQL so contact Flows invalidate/refresh.
        dao.update(mergedSurvivor.copy(updatedAt = System.currentTimeMillis()))

        return MergeOutcome(
            survivorId = survivor.id,
            mergedCount = duplicates.size,
            numbersAdded = newNumbers.size,
            emailsAdded = newEmails.size
        )
    }
}
