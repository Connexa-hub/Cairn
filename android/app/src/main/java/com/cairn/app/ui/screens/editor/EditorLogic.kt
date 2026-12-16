package com.cairn.app.ui.screens.editor

/** One editable labelled value (phone number, email, or address line). */
data class EditorField(
    val value: String = "",
    val label: String = "mobile"
)

/** Everything the Cairn contact editor edits, as plain data. */
data class ContactDraft(
    val firstName: String = "",
    val lastName: String = "",
    val numbers: List<EditorField> = listOf(EditorField(label = "mobile")),
    val emails: List<EditorField> = emptyList(),
    val addresses: List<EditorField> = emptyList(),
    val photoUri: String? = null,
    val groups: List<String> = emptyList(),
    val notes: String = "",
    val isFavorite: Boolean = false
) {
    val displayName: String
        get() = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotEmpty() }.joinToString(" ")

    /** Non-blank numbers, de-duplicated by digits. */
    val cleanNumbers: List<EditorField>
        get() = numbers.filter { it.value.isNotBlank() }
            .distinctBy { it.value.filter { ch -> ch.isDigit() } }

    val cleanEmails: List<EditorField>
        get() = emails.filter { it.value.isNotBlank() }
            .distinctBy { it.value.trim().lowercase() }

    val cleanAddresses: List<EditorField>
        get() = addresses.filter { it.value.isNotBlank() }

    val cleanGroups: List<String>
        get() = groups.map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
}

object EditorValidation {

    private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun isValidPhone(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isLetter() }) return false
        val digits = trimmed.count { it.isDigit() }
        return digits in 3..15
    }

    fun isValidEmail(raw: String): Boolean = EMAIL_REGEX.matches(raw.trim())

    /**
     * Human-readable problems with [draft]; empty means it can be saved.
     * A name is required (a nameless contact is unfindable), at least one
     * reachable detail (number or email) is required, and every non-blank
     * number/email must be well-formed.
     */
    fun validate(draft: ContactDraft): List<String> {
        val errors = mutableListOf<String>()
        if (draft.displayName.isBlank()) {
            errors += "Add a name so you can find this contact later."
        }
        val numbers = draft.numbers.filter { it.value.isNotBlank() }
        val emails = draft.emails.filter { it.value.isNotBlank() }
        if (numbers.isEmpty() && emails.isEmpty()) {
            errors += "Add at least one phone number or email."
        }
        numbers.firstOrNull { !isValidPhone(it.value) }?.let {
            errors += "\"${it.value.trim()}\" doesn't look like a phone number."
        }
        emails.firstOrNull { !isValidEmail(it.value) }?.let {
            errors += "\"${it.value.trim()}\" doesn't look like an email address."
        }
        return errors
    }
}

val PHONE_LABELS = listOf("mobile", "home", "work", "other")
val EMAIL_LABELS = listOf("home", "work", "other")
val ADDRESS_LABELS = listOf("home", "work", "other")
