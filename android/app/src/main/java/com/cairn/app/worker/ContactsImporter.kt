package com.cairn.app.worker

import android.content.Context
import android.provider.ContactsContract
import androidx.room.withTransaction
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.local.entity.AddressEntity
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.local.entity.EmailEntity
import com.cairn.app.data.local.entity.PhoneNumberEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Digits-only normalization shared by contacts import and call archival. */
fun normalizeNumber(number: String): String {
    val trimmed = number.trim()
    val digits = trimmed.filter { it.isDigit() }
    // International prefix written as 00… is the same number as +…
    return if (trimmed.startsWith("00")) digits.drop(2) else digits
}

/**
 * Import from the Android Contacts provider into the local encrypted Room
 * store. Read-only: never writes back to ContactsContract. Contacts are
 * matched by `androidLookupKey`, so re-running updates in place (preserving
 * Cairn-local id, favorite flag, and creation time) instead of duplicating.
 * Children (numbers/emails/addresses) are replaced wholesale per contact,
 * which keeps removals in the system address book reflected locally.
 */
class ContactsImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: CairnDatabase,
    private val contactDao: ContactDao,
    private val callLogDao: CallLogDao
) {

    suspend fun importAll() {
        val resolver = context.contentResolver

        data class SystemContact(val lookupKey: String, val name: String, val photoUri: String?)
        val systemContacts = mutableListOf<SystemContact>()
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI
            ),
            null, null, null
        )?.use { cursor ->
            val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            val photoIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_URI)
            while (cursor.moveToNext()) {
                val lookupKey = cursor.getString(lookupIdx) ?: continue
                val name = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                systemContacts += SystemContact(lookupKey, name, cursor.getString(photoIdx))
            }
        }
        if (systemContacts.isEmpty()) return

        // Structured names (first/last), keyed by lookup key.
        val names = mutableMapOf<String, Pair<String?, String?>>()
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
                ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME
            ),
            "${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE),
            null
        )?.use { cursor ->
            val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.Data.LOOKUP_KEY)
            val givenIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME)
            val familyIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME)
            while (cursor.moveToNext()) {
                val lookupKey = cursor.getString(lookupIdx) ?: continue
                names[lookupKey] = cursor.getString(givenIdx) to cursor.getString(familyIdx)
            }
        }

        val numbersByLookup = mutableMapOf<String, MutableList<Pair<String, String>>>()
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE
            ),
            null, null, null
        )?.use { cursor ->
            val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
            val numberIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
            while (cursor.moveToNext()) {
                val lookupKey = cursor.getString(lookupIdx) ?: continue
                val number = cursor.getString(numberIdx)?.takeIf { it.isNotBlank() } ?: continue
                val label = when (cursor.getInt(typeIdx)) {
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "mobile"
                    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "home"
                    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "work"
                    else -> "other"
                }
                numbersByLookup.getOrPut(lookupKey) { mutableListOf() } += number to label
            }
        }

        val emailsByLookup = mutableMapOf<String, MutableList<Pair<String, String>>>()
        resolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
                ContactsContract.CommonDataKinds.Email.TYPE
            ),
            null, null, null
        )?.use { cursor ->
            val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.LOOKUP_KEY)
            val addressIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
            val typeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.TYPE)
            while (cursor.moveToNext()) {
                val lookupKey = cursor.getString(lookupIdx) ?: continue
                val address = cursor.getString(addressIdx)?.takeIf { it.isNotBlank() } ?: continue
                val label = when (cursor.getInt(typeIdx)) {
                    ContactsContract.CommonDataKinds.Email.TYPE_HOME -> "home"
                    ContactsContract.CommonDataKinds.Email.TYPE_WORK -> "work"
                    ContactsContract.CommonDataKinds.Email.TYPE_MOBILE -> "mobile"
                    else -> "other"
                }
                emailsByLookup.getOrPut(lookupKey) { mutableListOf() } += address to label
            }
        }

        val addressesByLookup = mutableMapOf<String, MutableList<AddressEntity>>()
        resolver.query(
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.StructuredPostal.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.StructuredPostal.STREET,
                ContactsContract.CommonDataKinds.StructuredPostal.CITY,
                ContactsContract.CommonDataKinds.StructuredPostal.REGION,
                ContactsContract.CommonDataKinds.StructuredPostal.POSTCODE,
                ContactsContract.CommonDataKinds.StructuredPostal.COUNTRY,
                ContactsContract.CommonDataKinds.StructuredPostal.TYPE
            ),
            null, null, null
        )?.use { cursor ->
            val lookupIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.LOOKUP_KEY)
            val streetIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.STREET)
            val cityIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.CITY)
            val regionIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.REGION)
            val postcodeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.POSTCODE)
            val countryIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.COUNTRY)
            val typeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.StructuredPostal.TYPE)
            while (cursor.moveToNext()) {
                val lookupKey = cursor.getString(lookupIdx) ?: continue
                val label = when (cursor.getInt(typeIdx)) {
                    ContactsContract.CommonDataKinds.StructuredPostal.TYPE_HOME -> "home"
                    ContactsContract.CommonDataKinds.StructuredPostal.TYPE_WORK -> "work"
                    else -> "other"
                }
                addressesByLookup.getOrPut(lookupKey) { mutableListOf() } += AddressEntity(
                    contactId = 0, // replaced with the Cairn-local id below
                    street = cursor.getString(streetIdx),
                    city = cursor.getString(cityIdx),
                    region = cursor.getString(regionIdx),
                    postalCode = cursor.getString(postcodeIdx),
                    country = cursor.getString(countryIdx),
                    label = label
                )
            }
        }

        val now = System.currentTimeMillis()
        database.withTransaction {
            for (system in systemContacts) {
                val existing = contactDao.getByLookupKey(system.lookupKey)
                val (first, last) = names[system.lookupKey] ?: (null to null)
                val entity = ContactEntity(
                    id = existing?.id ?: 0,
                    displayName = system.name,
                    firstName = first,
                    lastName = last,
                    photoUri = system.photoUri,
                    isFavorite = existing?.isFavorite ?: false,
                    androidLookupKey = system.lookupKey,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
                val localId = if (existing != null) {
                    contactDao.upsert(entity); existing.id
                } else {
                    contactDao.upsert(entity)
                }

                contactDao.deleteNumbersForContact(localId)
                val numbers = numbersByLookup[system.lookupKey].orEmpty()
                    .distinctBy { normalizeNumber(it.first) }
                    .map { (number, label) ->
                        PhoneNumberEntity(
                            contactId = localId, number = number,
                            normalizedNumber = normalizeNumber(number), label = label
                        )
                    }
                if (numbers.isNotEmpty()) contactDao.upsertPhoneNumbers(numbers)

                contactDao.deleteEmailsForContact(localId)
                val emails = emailsByLookup[system.lookupKey].orEmpty()
                    .distinctBy { it.first.lowercase() }
                    .map { (address, label) -> EmailEntity(contactId = localId, address = address, label = label) }
                if (emails.isNotEmpty()) contactDao.upsertEmails(emails)

                contactDao.deleteAddressesForContact(localId)
                val addresses = addressesByLookup[system.lookupKey].orEmpty()
                    .map { it.copy(contactId = localId) }
                if (addresses.isNotEmpty()) contactDao.upsertAddresses(addresses)
            }
            // Link any previously archived calls that had no matching contact.
            callLogDao.relinkUnmatchedCalls()
        }
    }
}
