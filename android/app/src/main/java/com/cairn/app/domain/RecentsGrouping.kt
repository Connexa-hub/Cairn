package com.cairn.app.domain

import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallType

/**
 * Pure grouping logic for Recents (v1.5.2): repeated calls from the same
 * number catalog into ONE row with a count, like a flagship dialer,
 * instead of listing the same number down the whole screen.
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

    /**
     * Group an already-loaded, newest-first list of call summaries into
     * one row per number. The latest call is the row; [CallSummary]
     * groupCount/missedCount carry the catalog totals. With
     * [missedOnly], only missed/rejected calls form groups and the count
     * is the missed count (the Missed tab). Input order is preserved by
     * each group's latest call.
     */
    fun group(
        calls: List<CallSummary>,
        missedOnly: Boolean = false
    ): List<CallSummary> {
        val source = if (missedOnly) {
            calls.filter {
                it.callType == CallType.MISSED || it.callType == CallType.REJECTED
            }
        } else {
            calls
        }
        val byKey = LinkedHashMap<String, MutableList<CallSummary>>()
        for (call in source) {
            byKey.getOrPut(canonicalKey(call.rawNumber)) { mutableListOf() }
                .add(call)
        }
        return byKey.entries.map { (key, groupCalls) ->
            val latest = groupCalls.maxWithOrNull(
                compareBy<CallSummary> { it.timestampEpoch }.thenBy { it.id }
            ) ?: groupCalls.first()
            latest.copy(
                groupKey = key,
                groupCount = groupCalls.size,
                missedCount = groupCalls.count {
                    it.callType == CallType.MISSED || it.callType == CallType.REJECTED
                }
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
