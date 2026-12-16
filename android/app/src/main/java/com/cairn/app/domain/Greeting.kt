package com.cairn.app.domain

/**
 * Time-of-day greeting, pure so the boundaries are unit-tested.
 *
 * The name is only ever the one the user chose for themselves (onboarding /
 * My Profile / Settings, persisted as `profileName`). It is never
 * hard-coded: blank means the greeting carries no name at all.
 */
object Greeting {

    /**
     * "Good morning" 05:00–11:59, "Good afternoon" 12:00–16:59,
     * "Good evening" 17:00–04:59. With a non-blank [name]:
     * "Good morning, <name>".
     */
    fun greetingForHour(hour: Int, name: String?): String {
        val base = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening" // 17..23 and 0..4
        }
        val trimmed = name?.trim().orEmpty()
        return if (trimmed.isEmpty()) base else "$base, $trimmed"
    }
}
