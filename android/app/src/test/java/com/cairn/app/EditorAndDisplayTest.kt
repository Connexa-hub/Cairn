package com.cairn.app

import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.ui.components.ContactDisplay
import com.cairn.app.ui.components.RecentsSwipe
import com.cairn.app.ui.components.SwipeAction
import com.cairn.app.ui.components.isBlocked
import com.cairn.app.ui.screens.editor.ContactDraft
import com.cairn.app.ui.screens.editor.EditorField
import com.cairn.app.ui.screens.editor.EditorValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorAndDisplayTest {

    // --- Editor validation ---

    @Test fun validDraftPasses() {
        val draft = ContactDraft(
            firstName = "Ada", lastName = "Lovelace",
            numbers = listOf(EditorField("+234 801 234 5678", "mobile")),
            emails = listOf(EditorField("ada@example.com", "home"))
        )
        assertTrue(EditorValidation.validate(draft).isEmpty())
    }

    @Test fun namelessDraftFails() {
        val draft = ContactDraft(numbers = listOf(EditorField("08012345678")))
        assertTrue(EditorValidation.validate(draft).any { it.contains("name") })
    }

    @Test fun noReachableDetailFails() {
        val draft = ContactDraft(firstName = "Ada")
        assertTrue(EditorValidation.validate(draft).any { it.contains("phone number or email") })
    }

    @Test fun emailOnlyContactIsValid() {
        val draft = ContactDraft(
            firstName = "Ada",
            numbers = emptyList(),
            emails = listOf(EditorField("ada@example.com"))
        )
        assertTrue(EditorValidation.validate(draft).isEmpty())
    }

    @Test fun malformedNumberAndEmailFail() {
        val draft = ContactDraft(
            firstName = "Ada",
            numbers = listOf(EditorField("call-me-maybe")),
            emails = listOf(EditorField("not-an-email"))
        )
        val errors = EditorValidation.validate(draft)
        assertEquals(2, errors.size)
    }

    @Test fun phoneValidationBounds() {
        assertTrue(EditorValidation.isValidPhone("+1 (555) 010-2030"))
        assertFalse(EditorValidation.isValidPhone("12"))
        assertFalse(EditorValidation.isValidPhone(""))
        assertFalse(EditorValidation.isValidPhone("0800-CALL-NOW"))
    }

    @Test fun draftCleansDuplicates() {
        val draft = ContactDraft(
            firstName = "Ada",
            numbers = listOf(
                EditorField("0801 234 5678"), EditorField("08012345678"),
                EditorField("  ")
            ),
            groups = listOf("Family", "family", " Work ")
        )
        assertEquals(1, draft.cleanNumbers.size)
        assertEquals(listOf("Family", "Work"), draft.cleanGroups)
    }

    // --- Name formatting / sorting ---

    @Test fun formatNameFirstLastAndLastFirst() {
        assertEquals(
            "Ada Lovelace",
            ContactDisplay.formatName("Ada Lovelace", "Ada", "Lovelace", lastFirst = false)
        )
        assertEquals(
            "Lovelace Ada",
            ContactDisplay.formatName("Ada Lovelace", "Ada", "Lovelace", lastFirst = true)
        )
    }

    @Test fun formatNameFallsBackToSplittingDisplayName() {
        assertEquals(
            "Adeyemi David",
            ContactDisplay.formatName("David Adeyemi", null, null, lastFirst = true)
        )
        assertEquals(
            "Madonna",
            ContactDisplay.formatName("Madonna", null, null, lastFirst = true)
        )
    }

    @Test fun sortKeyByLastName() {
        assertEquals(
            "adeyemi david",
            ContactDisplay.sortKey("David Adeyemi", null, null, sortByLastName = true)
        )
        assertEquals(
            "david adeyemi",
            ContactDisplay.sortKey("David Adeyemi", null, null, sortByLastName = false)
        )
        assertEquals("A", ContactDisplay.sectionLetterFor("adeyemi david"))
        assertEquals("#", ContactDisplay.sectionLetterFor("123 Main"))
    }

    private fun summary(
        id: Long, name: String, number: String?, favorite: Boolean = false,
        first: String? = null, last: String? = null
    ) = ContactSummary(
        id = id, displayName = name, firstName = first, lastName = last,
        photoUri = null, isFavorite = favorite, primaryNumber = number,
        primaryLabel = "mobile", callCount = 0, lastCallEpoch = null
    )

    @Test fun applyPreferencesSortsByLastName() {
        val contacts = listOf(
            summary(1, "Zainab Bello", "0801"),
            summary(2, "Ada Adeyemi", "0802")
        )
        val byLast = ContactDisplay.applyPreferences(contacts, true, false, "all")
        assertEquals(listOf(2L, 1L), byLast.map { it.id })
        val byFirst = ContactDisplay.applyPreferences(contacts, false, false, "all")
        assertEquals(listOf(2L, 1L), byFirst.map { it.id })
    }

    @Test fun applyPreferencesHidesDuplicatesAndFilters() {
        val contacts = listOf(
            summary(1, "Ada Lovelace", "+234 801 234 5678", favorite = true),
            summary(2, "Ada Lovelace", "08012345678"),
            summary(3, "No Number", null)
        )
        val deduped = ContactDisplay.applyPreferences(contacts, false, true, "all")
        assertEquals(listOf(1L, 3L), deduped.map { it.id })

        val phoneOnly = ContactDisplay.applyPreferences(contacts, false, false, "phone")
        assertEquals(listOf(1L, 2L), phoneOnly.map { it.id })

        val favoritesOnly =
            ContactDisplay.applyPreferences(contacts, false, false, "favorites")
        assertEquals(listOf(1L), favoritesOnly.map { it.id })
    }

    // --- Recents swipe mapping + blocking ---

    @Test fun swipeDirectionsMapToCallAndDelete() {
        assertEquals(SwipeAction.CALL, RecentsSwipe.actionFor(startToEnd = true))
        assertEquals(SwipeAction.DELETE, RecentsSwipe.actionFor(startToEnd = false))
    }

    @Test fun blockedMatchingIgnoresFormattingAndCountryCode() {
        val blocked = setOf("8012345678")
        assertTrue(isBlocked("+234 801 234 5678", blocked))
        assertTrue(isBlocked("0801-234-5678", setOf("+2348012345678")))
        assertFalse(isBlocked("0809 999 9999", blocked))
        assertFalse(isBlocked("", blocked))
    }
}
