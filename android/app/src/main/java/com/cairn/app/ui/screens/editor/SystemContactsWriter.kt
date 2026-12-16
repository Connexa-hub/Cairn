package com.cairn.app.ui.screens.editor

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import java.io.File

/**
 * Write-through to the Android contacts provider so edits made in Cairn's
 * own editor stay in sync with the system address book. Never opens the
 * stock editor. All failures are returned, not thrown, so the Cairn DB save
 * (which happens first) is never lost because the provider said no.
 *
 * New contacts are tried against several account candidates in order:
 * the device-local account, a null (device-local) account, then accounts
 * that already hold contacts on this phone. Some OEM providers (notably
 * Transsion/Infinix) reject or silently hide raw contacts created with a
 * null account, which is exactly the "can't save to the system" failure
 * this ordering + retry fixes.
 */
object SystemContactsWriter {

    sealed interface Result {
        /** [lookupKey] is the system contact's lookup key after the write. */
        data class Success(val lookupKey: String?, val rawId: Long? = null) : Result
        data class Failure(val message: String) : Result
    }

    /** An account a new raw contact could be created under. */
    data class AccountCandidate(
        val accountName: String?,
        val accountType: String?,
        val existingContacts: Int = 0
    )

    /**
     * Order account candidates for a new contact: device-local first
     * (explicit local account, then null), then sync accounts that already
     * hold the most contacts. SIM and app-private accounts that can't be
     * written through the provider are excluded. Pure + unit-tested.
     */
    fun orderAccountCandidates(
        localAccount: AccountCandidate?,
        existingAccounts: List<AccountCandidate>
    ): List<AccountCandidate> {
        val blocked = listOf("sim", "whatsapp", "telegram", "signal")
        val usable = existingAccounts.filter { candidate ->
            val type = candidate.accountType?.lowercase().orEmpty()
            type.isNotEmpty() && blocked.none { type.contains(it) }
        }.sortedWith(
            compareByDescending<AccountCandidate> {
                it.accountType == "com.google"
            }.thenByDescending { it.existingContacts }
        )
        val ordered = mutableListOf<AccountCandidate>()
        if (localAccount != null &&
            (localAccount.accountName != null || localAccount.accountType != null)
        ) {
            ordered += localAccount
        }
        ordered += AccountCandidate(null, null)
        usable.forEach { candidate ->
            if (ordered.none {
                    it.accountName == candidate.accountName &&
                        it.accountType == candidate.accountType
                }
            ) {
                ordered += candidate
            }
        }
        return ordered
    }

    private fun accountCandidates(context: Context): List<AccountCandidate> {
        // getLocalAccountName/Type need API 30+; older devices fall
        // through to the null-account + existing-account candidates.
        val local = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                AccountCandidate(
                    RawContacts.getLocalAccountName(context),
                    RawContacts.getLocalAccountType(context)
                )
            }.getOrNull()
        } else {
            null
        }
        val existing = mutableListOf<AccountCandidate>()
        runCatching {
            context.contentResolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
                "${RawContacts.DELETED} = 0",
                null, null
            )?.use { cursor ->
                val counts = mutableMapOf<Pair<String?, String?>, Int>()
                while (cursor.moveToNext()) {
                    val key = cursor.getString(0) to cursor.getString(1)
                    counts[key] = (counts[key] ?: 0) + 1
                }
                counts.forEach { (key, count) ->
                    existing += AccountCandidate(key.first, key.second, count)
                }
            }
        }
        return orderAccountCandidates(local, existing)
    }

    fun write(
        context: Context,
        draft: ContactDraft,
        existingLookupKey: String?
    ): Result {
        val existingRawId = existingLookupKey?.takeIf { it.isNotBlank() }
            ?.let { runCatching { rawContactIdForLookup(context, it) }.getOrNull() }

        // Existing contact: one attempt against its raw contact.
        // New contact: try each account candidate until the provider
        // accepts one (OEM providers differ on null-account inserts).
        val candidates: List<AccountCandidate?> =
            if (existingRawId != null) listOf(null) else accountCandidates(context)
        var lastFailure: Result.Failure? = null
        for (candidate in candidates) {
            when (val result = attemptWrite(context, draft, existingRawId, candidate)) {
                is Result.Success -> {
                    // Best-effort extras: favorite star + group memberships.
                    // Separate batches so an OEM quirk can't roll back the
                    // main write.
                    result.rawId?.let { rawId ->
                        runCatching { setStarred(context, rawId, draft.isFavorite) }
                        runCatching { syncGroups(context, rawId, draft.cleanGroups) }
                    }
                    return Result.Success(
                        result.lookupKey ?: existingLookupKey
                    )
                }
                is Result.Failure -> lastFailure = result
            }
        }
        return lastFailure ?: Result.Failure(
            "Saved in Cairn, but your phone's contacts app wouldn't accept " +
                "the contact. Tap Save again to retry."
        )
    }

    private fun attemptWrite(
        context: Context,
        draft: ContactDraft,
        existingRawId: Long?,
        candidate: AccountCandidate?
    ): Result {
        return try {
            val resolver = context.contentResolver
            val ops = ArrayList<ContentProviderOperation>()
            val rawIdRef: Int // index of the raw-contact insert op, or -1
            if (existingRawId != null) {
                rawIdRef = -1
                // Replace the editable data rows on the existing raw contact.
                listOf(
                    StructuredName.CONTENT_ITEM_TYPE,
                    Phone.CONTENT_ITEM_TYPE,
                    Email.CONTENT_ITEM_TYPE,
                    StructuredPostal.CONTENT_ITEM_TYPE,
                    Note.CONTENT_ITEM_TYPE
                ).forEach { mime ->
                    ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(
                            "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                            arrayOf(existingRawId.toString(), mime)
                        ).build()
                }
                if (draft.photoUri != null) {
                    ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(
                            "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                            arrayOf(existingRawId.toString(), Photo.CONTENT_ITEM_TYPE)
                        ).build()
                }
            } else {
                rawIdRef = ops.size
                ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, candidate?.accountType)
                    .withValue(RawContacts.ACCOUNT_NAME, candidate?.accountName)
                    .withValue(
                        RawContacts.AGGREGATION_MODE,
                        RawContacts.AGGREGATION_MODE_DEFAULT
                    )
                    .build()
            }

            fun dataOp(mime: String): ContentProviderOperation.Builder {
                val builder = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                if (existingRawId != null) {
                    builder.withValue(Data.RAW_CONTACT_ID, existingRawId)
                } else {
                    builder.withValueBackReference(Data.RAW_CONTACT_ID, rawIdRef)
                }
                return builder.withValue(Data.MIMETYPE, mime)
            }

            ops += dataOp(StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.DISPLAY_NAME, draft.displayName)
                .withValue(StructuredName.GIVEN_NAME, draft.firstName.trim().ifEmpty { null })
                .withValue(StructuredName.FAMILY_NAME, draft.lastName.trim().ifEmpty { null })
                .build()

            draft.cleanNumbers.forEach { field ->
                ops += dataOp(Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, field.value.trim())
                    .withValue(Phone.TYPE, phoneType(field.label))
                    .build()
            }
            draft.cleanEmails.forEach { field ->
                ops += dataOp(Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, field.value.trim())
                    .withValue(Email.TYPE, emailType(field.label))
                    .build()
            }
            draft.cleanAddresses.forEach { field ->
                ops += dataOp(StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, field.value.trim())
                    .withValue(StructuredPostal.TYPE, postalType(field.label))
                    .build()
            }
            if (draft.notes.isNotBlank()) {
                ops += dataOp(Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, draft.notes.trim())
                    .build()
            }
            photoBytes(context, draft.photoUri)?.let { bytes ->
                ops += dataOp(Photo.CONTENT_ITEM_TYPE)
                    .withValue(Photo.PHOTO, bytes)
                    .build()
            }

            val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawId = existingRawId ?: results.getOrNull(rawIdRef)?.uri
                ?.let { ContentUris.parseId(it) }
                ?: return Result.Failure("System contacts didn't return the new contact.")

            Result.Success(lookupKeyForRawContact(context, rawId), rawId)
        } catch (e: SecurityException) {
            Result.Failure(
                "Contacts permission was denied, so this only saved in " +
                    "Cairn. Allow contacts access, then tap Save again."
            )
        } catch (e: Exception) {
            Result.Failure(
                "Saved in Cairn, but your phone's contacts app wouldn't " +
                    "accept it yet. Tap Save again to retry."
            )
        }
    }

    private fun rawContactIdForLookup(context: Context, lookupKey: String): Long? {
        val resolver = context.contentResolver
        val contactUri = Uri.withAppendedPath(
            ContactsContract.Contacts.CONTENT_LOOKUP_URI, Uri.encode(lookupKey)
        )
        val contactId = resolver.query(
            contactUri, arrayOf(ContactsContract.Contacts._ID), null, null, null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
            ?: return null
        return resolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts._ID),
            "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.DELETED} = 0",
            arrayOf(contactId.toString()), null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    }

    private fun lookupKeyForRawContact(context: Context, rawId: Long): String? {
        val resolver = context.contentResolver
        val contactId = resolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts._ID} = ?", arrayOf(rawId.toString()), null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
            ?: return null
        return resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            "${ContactsContract.Contacts._ID} = ?",
            arrayOf(contactId.toString()), null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }

    private fun setStarred(context: Context, rawId: Long, starred: Boolean) {
        val resolver = context.contentResolver
        val contactId = resolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts._ID} = ?", arrayOf(rawId.toString()), null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null } ?: return
        val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
        val values = android.content.ContentValues().apply {
            put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
        }
        resolver.update(uri, values, null, null)
    }

    private fun syncGroups(context: Context, rawId: Long, groupNames: List<String>) {
        val resolver = context.contentResolver
        // Clear existing memberships, then re-add by title (creating groups
        // on the device account when missing).
        resolver.delete(
            Data.CONTENT_URI,
            "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(rawId.toString(), GroupMembership.CONTENT_ITEM_TYPE)
        )
        groupNames.forEach { name ->
            val groupId = findOrCreateGroup(context, name) ?: return@forEach
            val values = android.content.ContentValues().apply {
                put(Data.RAW_CONTACT_ID, rawId)
                put(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE)
                put(GroupMembership.GROUP_ROW_ID, groupId)
            }
            runCatching { resolver.insert(Data.CONTENT_URI, values) }
        }
    }

    private fun findOrCreateGroup(context: Context, title: String): Long? {
        val resolver = context.contentResolver
        resolver.query(
            ContactsContract.Groups.CONTENT_URI, arrayOf(ContactsContract.Groups._ID),
            "${ContactsContract.Groups.TITLE} = ? AND ${ContactsContract.Groups.DELETED} = 0",
            arrayOf(title), null
        )?.use { cursor -> if (cursor.moveToFirst()) return cursor.getLong(0) }
        val values = android.content.ContentValues().apply {
            put(ContactsContract.Groups.TITLE, title)
            put(ContactsContract.Groups.GROUP_VISIBLE, 1)
        }
        val uri = resolver.insert(ContactsContract.Groups.CONTENT_URI, values) ?: return null
        return ContentUris.parseId(uri)
    }

    private fun photoBytes(context: Context, photoUri: String?): ByteArray? {
        if (photoUri.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(photoUri)
            val bytes = if (uri.scheme == "file") {
                File(uri.path ?: return null).readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return null
            // Providers reject very large photo blobs; skip rather than fail.
            bytes.takeIf { it.size <= 1_500_000 }
        }.getOrNull()
    }

    private fun phoneType(label: String): Int = when (label.lowercase()) {
        "home" -> Phone.TYPE_HOME
        "work" -> Phone.TYPE_WORK
        "mobile" -> Phone.TYPE_MOBILE
        else -> Phone.TYPE_OTHER
    }

    private fun emailType(label: String): Int = when (label.lowercase()) {
        "home" -> Email.TYPE_HOME
        "work" -> Email.TYPE_WORK
        else -> Email.TYPE_OTHER
    }

    private fun postalType(label: String): Int = when (label.lowercase()) {
        "work" -> StructuredPostal.TYPE_WORK
        "home" -> StructuredPostal.TYPE_HOME
        else -> StructuredPostal.TYPE_OTHER
    }
}
