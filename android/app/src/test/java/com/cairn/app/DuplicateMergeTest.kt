package com.cairn.app

import com.cairn.app.domain.DuplicateMerge
import com.cairn.app.domain.DuplicateMerge.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateMergeTest {

    @Test fun normalizeIgnoresCasePunctuationDiacriticsAndWordOrder() {
        assertEquals(
            DuplicateMerge.normalizeName("José  Smith"),
            DuplicateMerge.normalizeName("smith, jose")
        )
        assertEquals("ada lovelace", DuplicateMerge.normalizeName("  ADA   Lovelace "))
        assertEquals("", DuplicateMerge.normalizeName("  --  "))
    }

    @Test fun groupsSameNameOldestIsSurvivor() {
        val groups = DuplicateMerge.groupDuplicates(
            listOf(
                Candidate(id = 3, name = "Ada Lovelace", createdAt = 300),
                Candidate(id = 1, name = "ada lovelace", createdAt = 100),
                Candidate(id = 2, name = "Lovelace, Ada", createdAt = 200),
                Candidate(id = 4, name = "Charles Babbage", createdAt = 50)
            )
        )

        assertEquals(1, groups.size)
        val group = groups.single()
        assertEquals(1L, group.survivor.id)
        assertEquals(listOf(2L, 3L), group.duplicates.map { it.id })
    }

    @Test fun singletonsAndBlankNamesAreNotGrouped() {
        val groups = DuplicateMerge.groupDuplicates(
            listOf(
                Candidate(id = 1, name = "Solo Person", createdAt = 1),
                Candidate(id = 2, name = "", createdAt = 2),
                Candidate(id = 3, name = "   ", createdAt = 3)
            )
        )
        assertTrue(groups.isEmpty())
    }

    @Test fun groupsSortedLargestFirst() {
        val groups = DuplicateMerge.groupDuplicates(
            listOf(
                Candidate(1, "Pair Person", 1),
                Candidate(2, "Pair Person", 2),
                Candidate(3, "Triple Person", 3),
                Candidate(4, "Triple Person", 4),
                Candidate(5, "Triple Person", 5)
            )
        )
        assertEquals(listOf(3, 2), groups.map { it.members.size })
    }

    @Test fun dedupeByKeepsFirstOccurrence() {
        val numbers = listOf("+234 801", "0801", "+234801", "0902")
        val deduped = DuplicateMerge.dedupeBy(numbers) { it.filter(Char::isDigit).takeLast(3) }
        assertEquals(listOf("+234 801", "0902"), deduped)
    }
}
