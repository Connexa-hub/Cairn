package com.cairn.app.ui.screens.editor

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.net.Uri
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
 */
object SystemContactsWriter {

    sealed interface Result {
        /** [lookupKey] is the system contact's lookup key after the write. */
        data class Success(val lookupKey: String?) : Result
        data class Failure(val message: String) : Result
    }

    fun write(
        context: Context,
        draft: ContactDraft,
        existingLookupKey: String?
    ): Result {
        return try {
            val resolver = context.contentResolver
            val existingRawId = existingLookupKey?.takeIf { it.isNotBlank() }
                ?.let { rawContactIdForLookup(context, it) }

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
                    .withValue(RawContacts.ACCOUNT_TYPE, null)
                    .withValue(RawContacts.ACCOUNT_NAME, null)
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

            // Best-effort extras: favorite star + group memberships. These
            // use separate batches so an OEM provider quirk can't roll back
            // the main write.
            runCatching { setStarred(context, rawId, draft.isFavorite) }
            runCatching { syncGroups(context, rawId, draft.cleanGroups) }

            Result.Success(lookupKeyForRawContact(context, rawId) ?: existingLookupKey)
        } catch (e: SecurityException) {
            Result.Failure("Contacts permission was denied, so this only saved in Cairn.")
        } catch (e: Exception) {
            Result.Failure("Saved in Cairn, but system contacts sync failed: ${e.message ?: "unknown error"}")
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
