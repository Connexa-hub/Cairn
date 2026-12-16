package com.cairn.app

import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.domain.PhoneGrouping.HistoryBucket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class PhoneGroupingTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private lateinit var previousLocale: Locale

    @Before
    fun pinLocale() {
        // historyHeader formats weekday/month names with Locale.getDefault().
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(previousLocale)
    }

    private fun epoch(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    // --- initials ---

    @Test fun initialsFirstAndLast() {
        assertEquals("DA", PhoneGrouping.initials("David Adeyemi"))
        assertEquals("DA", PhoneGrouping.initials("  david   adeyemi  "))
        assertEquals("MW", PhoneGrouping.initials("Mary Jane Watson")) // first + last
    }

    @Test fun initialsSingleName() {
        assertEquals("D", PhoneGrouping.initials("David"))
        assertEquals("A", PhoneGrouping.initials("a"))
    }

    @Test fun initialsEmptyAndSymbolOnly() {
        assertEquals("#", PhoneGrouping.initials(null))
        assertEquals("#", PhoneGrouping.initials(""))
        assertEquals("#", PhoneGrouping.initials("   "))
        assertEquals("#", PhoneGrouping.initials("!!! ???"))
    }

    @Test fun initialsSkipsLeadingSymbolsAndNeverShowsDigits() {
        assertEquals("DA", PhoneGrouping.initials("!David Adeyemi"))
        // Letters only: digits are never initials (unknown-caller numbers).
        assertEquals("#", PhoneGrouping.initials("123 Main"))
        assertEquals("#", PhoneGrouping.initials("+234 801 234 5678"))
        assertEquals("#", PhoneGrouping.initials("08031234567"))
    }

    // --- sectionLetter ---

    @Test fun sectionLetterUppercasesLetters() {
        assertEquals("A", PhoneGrouping.sectionLetter("adeyemi"))
        assertEquals("Z", PhoneGrouping.sectionLetter("Zainab"))
        assertEquals("É", PhoneGrouping.sectionLetter("émile"))
        assertEquals("B", PhoneGrouping.sectionLetter("  Bola"))
    }

    @Test fun sectionLetterBucketsNonLettersUnderHash() {
        assertEquals("#", PhoneGrouping.sectionLetter(null))
        assertEquals("#", PhoneGrouping.sectionLetter(""))
        assertEquals("#", PhoneGrouping.sectionLetter("   "))
        assertEquals("#", PhoneGrouping.sectionLetter("0803 123 4567"))
        assertEquals("#", PhoneGrouping.sectionLetter("+234 801"))
        assertEquals("#", PhoneGrouping.sectionLetter("★ Favorites"))
    }

    // --- historyBucket / historyHeader ---

    @Test fun bucketTodayAndYesterday() {
        assertEquals(HistoryBucket.TODAY, PhoneGrouping.historyBucket(epoch(today), today, zone))
        assertEquals(
            HistoryBucket.TODAY,
            PhoneGrouping.historyBucket(epoch(today, hour = 0), today, zone)
        )
        assertEquals(
            HistoryBucket.YESTERDAY,
            PhoneGrouping.historyBucket(epoch(today.minusDays(1)), today, zone)
        )
    }

    @Test fun bucketThisWeekBoundaries() {
        // 2..6 days ago is "this week"; 7 days ago falls to earlier.
        assertEquals(
            HistoryBucket.THIS_WEEK,
            PhoneGrouping.historyBucket(epoch(today.minusDays(2)), today, zone)
        )
        assertEquals(
            HistoryBucket.THIS_WEEK,
            PhoneGrouping.historyBucket(epoch(today.minusDays(6)), today, zone)
        )
        assertEquals(
            HistoryBucket.EARLIER,
            PhoneGrouping.historyBucket(epoch(today.minusDays(7)), today, zone)
        )
        assertEquals(
            HistoryBucket.EARLIER,
            PhoneGrouping.historyBucket(epoch(today.minusYears(3)), today, zone)
        )
    }

    @Test fun bucketFutureDateIsEarlier() {
        assertEquals(
            HistoryBucket.EARLIER,
            PhoneGrouping.historyBucket(epoch(today.plusDays(1)), today, zone)
        )
    }

    @Test fun bucketAcrossYearBoundary() {
        val newYearsDay = LocalDate.of(2027, 1, 1)
        assertEquals(
            HistoryBucket.YESTERDAY,
            PhoneGrouping.historyBucket(epoch(LocalDate.of(2026, 12, 31)), newYearsDay, zone)
        )
        // 6 days before Jan 1 is Dec 26 of the previous year — still this week.
        assertEquals(
            HistoryBucket.THIS_WEEK,
            PhoneGrouping.historyBucket(epoch(LocalDate.of(2026, 12, 26)), newYearsDay, zone)
        )
        assertEquals(
            HistoryBucket.EARLIER,
            PhoneGrouping.historyBucket(epoch(LocalDate.of(2026, 12, 25)), newYearsDay, zone)
        )
    }

    @Test fun bucketRespectsZone() {
        // 23:30 UTC on Dec 15 is already Dec 16 in Tokyo (UTC+9).
        val instant = LocalDate.of(2026, 12, 15).atTime(23, 30)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            HistoryBucket.YESTERDAY,
            PhoneGrouping.historyBucket(instant, today, zone)
        )
        assertEquals(
            HistoryBucket.TODAY,
            PhoneGrouping.historyBucket(instant, today, ZoneId.of("Asia/Tokyo"))
        )
    }

    @Test fun headerTodayAndYesterday() {
        assertEquals("Today", PhoneGrouping.historyHeader(epoch(today), today, zone))
        assertEquals(
            "Yesterday",
            PhoneGrouping.historyHeader(epoch(today.minusDays(1)), today, zone)
        )
    }

    @Test fun headerThisWeekIsWeekdayName() {
        // 2026-12-14 is a Monday (two days before Wed 2026-12-16).
        assertEquals(
            "Monday",
            PhoneGrouping.historyHeader(epoch(LocalDate.of(2026, 12, 14)), today, zone)
        )
    }

    @Test fun headerEarlierSameYearIncludesWeekday() {
        // 2026-03-04 is a Wednesday.
        assertEquals(
            "Wednesday, Mar 4",
            PhoneGrouping.historyHeader(epoch(LocalDate.of(2026, 3, 4)), today, zone)
        )
    }

    @Test fun headerEarlierPreviousYearIncludesYear() {
        assertEquals(
            "Mar 4, 2025",
            PhoneGrouping.historyHeader(epoch(LocalDate.of(2025, 3, 4)), today, zone)
        )
        assertEquals(
            "Dec 25, 2026",
            PhoneGrouping.historyHeader(
                epoch(LocalDate.of(2026, 12, 25)),
                LocalDate.of(2027, 1, 1),
                zone
            )
        )
    }

    // --- t9Digits ---

    @Test fun t9DigitsMapsLetters() {
        assertEquals("32843", PhoneGrouping.t9Digits("David"))
        assertEquals("7777", PhoneGrouping.t9Digits("pqrs"))
        assertEquals("9999", PhoneGrouping.t9Digits("WXYZ"))
        assertEquals("222333444555666", PhoneGrouping.t9Digits("abcdefghi jklmno"))
    }

    @Test fun t9DigitsDropsNonLetters() {
        assertEquals("", PhoneGrouping.t9Digits(""))
        assertEquals("", PhoneGrouping.t9Digits("123 +()-"))
        assertEquals("328432339364", PhoneGrouping.t9Digits("David Adeyemi"))
        assertEquals("627436", PhoneGrouping.t9Digits("O'Brien"))
    }

    // --- dialerMatches ---

    @Test fun dialerMatchesNumberSubstring() {
        assertTrue(PhoneGrouping.dialerMatches("801", "David Adeyemi", "+234 801 234 5678"))
        assertTrue(PhoneGrouping.dialerMatches("234801", null, "+234 801 234 5678"))
        assertTrue(PhoneGrouping.dialerMatches("5678", null, "0801-234-5678"))
        // Typed symbols are ignored, only digits count.
        assertTrue(PhoneGrouping.dialerMatches("+234", null, "+234 801 234 5678"))
    }

    @Test fun dialerMatchesT9NamePrefix() {
        assertTrue(PhoneGrouping.dialerMatches("328", "David Adeyemi", ""))
        assertTrue(PhoneGrouping.dialerMatches("32843", "David Adeyemi", null))
        // Any word can match by prefix, not just the first.
        assertTrue(PhoneGrouping.dialerMatches("233", "David Adeyemi", null))
        assertTrue(PhoneGrouping.dialerMatches("2339364", "David Adeyemi", null))
    }

    @Test fun dialerMatchesWholeNameT9() {
        // Digits spanning the first/last name boundary match via whole-name T9:
        // "David Adeyemi" -> 32843 2339364, so 843233 crosses the join.
        assertTrue(PhoneGrouping.dialerMatches("843233", "David Adeyemi", null))
        assertTrue(PhoneGrouping.dialerMatches("328432339364", "David Adeyemi", null))
    }

    @Test fun dialerMatchesNoMatch() {
        assertFalse(PhoneGrouping.dialerMatches("999", "David Adeyemi", "+234 801 234 5678"))
        assertFalse(PhoneGrouping.dialerMatches("328", "Bola Ahmed", "0700 111 2222"))
        assertFalse(PhoneGrouping.dialerMatches("1", "David", null))
        assertFalse(PhoneGrouping.dialerMatches("328", null, null))
        assertFalse(PhoneGrouping.dialerMatches("328", "  ", ""))
    }

    @Test fun dialerMatchesEmptyTypedNeverMatches() {
        assertFalse(PhoneGrouping.dialerMatches("", "David", "08012345678"))
        assertFalse(PhoneGrouping.dialerMatches("+()-", "David", "08012345678"))
    }

    // --- formatDuration ---

    @Test fun formatDurationZeroAndNegativeAreEmpty() {
        assertEquals("", PhoneGrouping.formatDuration(0))
        assertEquals("", PhoneGrouping.formatDuration(-5))
    }

    @Test fun formatDurationSecondsOnly() {
        assertEquals("1s", PhoneGrouping.formatDuration(1))
        assertEquals("45s", PhoneGrouping.formatDuration(45))
        assertEquals("59s", PhoneGrouping.formatDuration(59))
    }

    @Test fun formatDurationMinutesAndSeconds() {
        assertEquals("1m 0s", PhoneGrouping.formatDuration(60))
        assertEquals("2m 5s", PhoneGrouping.formatDuration(125))
        assertEquals("59m 59s", PhoneGrouping.formatDuration(3599))
    }

    @Test fun formatDurationHoursDropSeconds() {
        assertEquals("1h 0m", PhoneGrouping.formatDuration(3600))
        assertEquals("1h 1m", PhoneGrouping.formatDuration(3661))
        assertEquals("2h 30m", PhoneGrouping.formatDuration(2 * 3600 + 30 * 60 + 45))
    }
}
