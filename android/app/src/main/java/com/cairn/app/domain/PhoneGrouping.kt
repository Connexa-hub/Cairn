package com.cairn.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure, unit-tested grouping / matching logic for the phone UI. */
object PhoneGrouping {

    /**
     * First + last name initials, LETTERS ONLY — never digits. A bare
     * phone number (unknown caller) has no initials, so it returns "#"
     * rather than showing number digits as if they were a name.
     */
    fun initials(name: String?): String {
        val parts = name?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() } ?: emptyList()
        if (parts.isEmpty()) return "#"
        val first = parts.first().firstOrNull { it.isLetter() } ?: return "#"
        val last = if (parts.size > 1) parts.last().firstOrNull { it.isLetter() } else null
        return (first.toString() + (last?.toString() ?: "")).uppercase(Locale.ROOT)
    }

    /** A-Z section letter for a contact name; digits/symbols bucket under "#". */
    fun sectionLetter(name: String?): String {
        val c = name?.trim()?.firstOrNull() ?: return "#"
        return if (c.isLetter()) c.uppercaseChar().toString() else "#"
    }

    enum class HistoryBucket { TODAY, YESTERDAY, THIS_WEEK, EARLIER }

    fun historyBucket(epochMillis: Long, today: LocalDate, zone: ZoneId): HistoryBucket {
        val date = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        return when {
            date == today -> HistoryBucket.TODAY
            date == today.minusDays(1) -> HistoryBucket.YESTERDAY
            !date.isBefore(today.minusDays(6)) && date.isBefore(today) -> HistoryBucket.THIS_WEEK
            else -> HistoryBucket.EARLIER
        }
    }

    /** Header label for a history group: Today / Yesterday / weekday / full date. */
    fun historyHeader(epochMillis: Long, today: LocalDate, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        return when (historyBucket(epochMillis, today, zone)) {
            HistoryBucket.TODAY -> "Today"
            HistoryBucket.YESTERDAY -> "Yesterday"
            HistoryBucket.THIS_WEEK ->
                date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
            HistoryBucket.EARLIER ->
                if (date.year == today.year) date.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
                else date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
        }
    }

    private val t9 = mapOf(
        '2' to "abc", '3' to "def", '4' to "ghi", '5' to "jkl",
        '6' to "mno", '7' to "pqrs", '8' to "tuv", '9' to "wxyz"
    )

    /** Letters -> T9 digits, e.g. "David" -> "32843". Non-letters dropped. */
    fun t9Digits(text: String): String = buildString {
        for (ch in text.lowercase(Locale.ROOT)) {
            val digit = t9.entries.firstOrNull { ch in it.value }?.key
            if (digit != null) append(digit)
        }
    }

    /**
     * Dialer matching: typed digits match if they appear in the number,
     * or as a T9 prefix/subsequence of any name word (so 328 finds David).
     */
    fun dialerMatches(typed: String, name: String?, number: String?): Boolean {
        val digits = typed.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        val numberDigits = number?.filter { it.isDigit() } ?: ""
        if (numberDigits.contains(digits)) return true
        if (name.isNullOrBlank()) return false
        val words = name.split(Regex("[^A-Za-z]+")).filter { it.isNotEmpty() }
        if (words.any { t9Digits(it).startsWith(digits) }) return true
        // Whole-name T9 (first+last run together, e.g. 32843 for David…)
        return t9Digits(name).contains(digits)
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    fun formatCallTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone)
            .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

    fun formatCallDateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone)
            .format(DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.getDefault()))
}
