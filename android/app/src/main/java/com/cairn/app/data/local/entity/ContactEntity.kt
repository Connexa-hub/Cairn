package com.cairn.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "contacts",
    indices = [
        Index("displayName"),
        Index("isFavorite"),
        // One Cairn contact per Android contact: re-import updates in place
        // instead of duplicating the address book on every sync.
        Index(value = ["androidLookupKey"], unique = true)
    ]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val photoUri: String? = null,
    val isFavorite: Boolean = false,
    /** Android ContactsContract lookup key, used only for re-import/dedupe, never uploaded */
    val androidLookupKey: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "phone_numbers",
    foreignKeys = [ForeignKey(
        entity = ContactEntity::class, parentColumns = ["id"], childColumns = ["contactId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("contactId"), Index("normalizedNumber"),
        Index(value = ["contactId", "normalizedNumber"], unique = true)]
)
data class PhoneNumberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long,
    val number: String,
    /** Digits-only, country-code prefix preserved when present — used for search & join to call_logs */
    val normalizedNumber: String,
    val label: String = "mobile" // mobile | home | work | other
)

@Entity(
    tableName = "emails",
    foreignKeys = [ForeignKey(
        entity = ContactEntity::class, parentColumns = ["id"], childColumns = ["contactId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("contactId"), Index(value = ["contactId", "address"], unique = true)]
)
data class EmailEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long,
    val address: String,
    val label: String = "other"
)

@Entity(
    tableName = "addresses",
    foreignKeys = [ForeignKey(
        entity = ContactEntity::class, parentColumns = ["id"], childColumns = ["contactId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("contactId")]
)
data class AddressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long,
    val street: String? = null,
    val city: String? = null,
    val region: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val label: String = "home"
)

@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#FF7A33"
)

@Entity(
    tableName = "contact_tags",
    primaryKeys = ["contactId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = ContactEntity::class, parentColumns = ["id"], childColumns = ["contactId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("tagId")]
)
data class ContactTagCrossRef(
    val contactId: Long,
    val tagId: Long
)

@Entity(tableName = "notes", indices = [Index("ownerType", "ownerId")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerType: String, // "contact" | "call"
    val ownerId: Long,
    val body: String,
    val createdAt: Long = System.currentTimeMillis()
)
