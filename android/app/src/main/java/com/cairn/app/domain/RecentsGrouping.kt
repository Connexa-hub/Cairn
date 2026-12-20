package com.cairn.app.domain

import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure grouping logic for Recents. v1.5.2 cataloged by number alone,
 * which mixed directions into one total; Akinade corrected that on
 * 2026-12-20: a row is one number + ONE direction + ONE local day.
 * Ten incoming calls today stay x10 when he then calls back once —
 * that outgoing call is its own row with its own count.
 *
 * The heavy grouping happens in SQL (CallLogDao grouped queries) so
 * paging stays cheap; this object owns the canonical number key the SQL
 * expression mirrors, plus the in-memory grouping used by tests and any
 * already-loaded list. Keep [canonicalKey] and the SQL CASE expression
 * in CallLogDao in step — RecentsGroupingTest pins the Kotlin side.
 */
object RecentsGrouping {

    /** Group key for withheld/private/unknown numbers: they catalog together. */
    const val WITHHELD_KEY = "withheld"

    private val withheldLabels = setOf(
        "", "-1", "-2", "unknown", "private", "withheld",
        "anonymous", "restricted", "unknown number", "private number"
    )

    /**
     * Canonical identity of a phone number for grouping:
     * - formatting/spaces/parentheses ignored, leading + dropped
     * - Nigerian equivalence: +234…, 00234…, 234… and 0… are one number,
     *   as is the bare 10-digit national form (80…, 70…, 90…)
     * - other international 00… prefixes collapse to the + form's digits
     * - withheld/private/blank numbers share [WITHHELD_KEY]
     */
    fun canonicalKey(rawNumber: String?): String {
        val raw = rawNumber?.trim().orEmpty()
        if (raw.lowercase() in withheldLabels) return WITHHELD_KEY
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty() || digits == "1" && raw.startsWith("-") ||
            digits == "2" && raw.startsWith("-")
        ) {
            return WITHHELD_KEY
        }
        return when {
            // +234 / 00234 / 234 followed by the 10-digit national number.
            digits.startsWith("00234") && digits.length == 15 ->
                "0" + digits.substring(5)
            digits.startsWith("234") && digits.length == 13 ->
                "0" + digits.substring(3)
            // Bare Nigerian national number without the trunk 0.
            digits.length == 10 && digits[0] in "789" -> "0$digits"
            // Generic international access prefix.
            digits.startsWith("00") && digits.length > 4 -> digits.substring(2)
            else -> digits
        }
    }

    fun isWithheld(rawNumber: String?): Boolean =
        canonicalKey(rawNumber) == WITHHELD_KEY

    /** Local calendar day (yyyy-MM-dd) a call belongs to. */
    fun dayKey(timestampEpoch: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(timestampEpoch).atZone(zone).toLocalDate().toString()

    /** Direction word for a row; directions are never summed together. */
    fun directionLabel(type: CallType): String = when (type) {
        CallType.INCOMING -> "Incoming"
        CallType.OUTGOING -> "Outgoing"
        CallType.MISSED -> "Missed"
        CallType.REJECTED -> "Rejected"
        CallType.BLOCKED -> "Blocked"
        CallType.UNKNOWN -> "Call"
    }

    /** "Today" / "Yesterday" / "Mon, Dec 14" for a yyyy-MM-dd group day. */
    fun dayLabel(
        day: String,
        today: LocalDate = LocalDate.now(),
        locale: Locale = Locale.getDefault()
    ): String {
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return day
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date.format(
                DateTimeFormatter.ofPattern(
                    if (date.year == today.year) "EEE, MMM d" else "EEE, MMM d, yyyy",
                    locale
                )
            )
        }
    }

    /**
     * Group an already-loaded, newest-first list into one row per
     * number + direction + local day. The latest call is the row;
     * [CallSummary.groupCount] is that direction's count that day only.
     * With [missedOnly], only missed and rejected calls form groups
     * (still separate rows per direction and day — the Missed tab).
     * Input order is preserved by each group's latest call.
     */
    fun group(
        calls: List<CallSummary>,
        missedOnly: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<CallSummary> {
        val source = if (missedOnly) {
            calls.filter {
                it.callType == CallType.MISSED || it.callType == CallType.REJECTED
            }
        } else {
            calls
        }
        data class RowKey(val number: String, val type: CallType, val day: String)
        val byKey = LinkedHashMap<RowKey, MutableList<CallSummary>>()
        for (call in source) {
            val key = RowKey(
                canonicalKey(call.rawNumber),
                call.callType,
                dayKey(call.timestampEpoch, zone)
            )
            byKey.getOrPut(key) { mutableListOf() }.add(call)
        }
        return byKey.entries.map { (key, groupCalls) ->
            val latest = groupCalls.maxWithOrNull(
                compareBy<CallSummary> { it.timestampEpoch }.thenBy { it.id }
            ) ?: groupCalls.first()
            latest.copy(
                groupKey = key.number,
                groupCount = groupCalls.size,
                missedCount = if (
                    key.type == CallType.MISSED || key.type == CallType.REJECTED
                ) groupCalls.size else 0,
                groupDay = key.day
            )
        }.sortedWith(
            compareByDescending<CallSummary> { it.timestampEpoch }
                .thenByDescending { it.id }
        )
    }

    /**
     * Search over grouped rows: name or number (digits, so +234 and 0
     * forms both find the group) matches the one catalog row.
     */
    fun matchesSearch(group: CallSummary, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (group.displayName.contains(q, ignoreCase = true)) return true
        val queryDigits = q.filter { it.isDigit() }
        if (queryDigits.isEmpty()) return false
        val numberDigits = group.rawNumber.filter { it.isDigit() }
        return numberDigits.contains(queryDigits) ||
            canonicalKey(group.rawNumber).contains(queryDigits) ||
            canonicalKey(q) == canonicalKey(group.rawNumber)
    }

    /** "×10" chip text, or null for a single call (no chip). */
    fun countLabel(groupCount: Int): String? =
        if (groupCount > 1) "×$groupCount" else null
}
