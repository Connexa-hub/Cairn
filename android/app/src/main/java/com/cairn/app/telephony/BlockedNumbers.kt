package com.cairn.app.telephony

/**
 * Blocked-number matching for incoming calls. Pure logic, unit-tested.
 *
 * Numbers are compared on digits only, tolerant of the formats the same
 * line shows up in: "+234 803 …", "00234 803 …" and the local "0803 …"
 * must all match each other, while short codes must not fuzzy-match.
 */
object BlockedNumbers {

    /** Digits only, with an international "00" prefix folded away. */
    fun normalize(number: String?): String {
        val digits = number.orEmpty().filter { it.isDigit() }
        return if (digits.startsWith("00") && digits.length > 2) digits.drop(2) else digits
    }

    /**
     * True when [number] matches any entry in [blocked]. Exact digit
     * equality always matches; otherwise, when both sides look like real
     * subscriber numbers (>= 9 digits), the last 9 digits decide — that is
     * what makes local and international forms of one line equivalent.
     */
    fun isBlocked(number: String?, blocked: Set<String>): Boolean {
        val incoming = normalize(number)
        if (incoming.isEmpty() || blocked.isEmpty()) return false
        return blocked.any { entry ->
            val candidate = normalize(entry)
            when {
                candidate.isEmpty() -> false
                candidate == incoming -> true
                candidate.length >= 9 && incoming.length >= 9 ->
                    candidate.takeLast(9) == incoming.takeLast(9)
                else -> false
            }
        }
    }
}
