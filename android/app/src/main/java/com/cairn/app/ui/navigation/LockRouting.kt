package com.cairn.app.ui.navigation

/**
 * Pure lock-gating decisions for [CairnNavHost], unit-tested.
 *
 * The rule (v1.4.0): the lock gates the *session*, not the entry path.
 * Whenever onboarding is done and the app lock is on, a cold start lands on
 * the lock screen no matter which route an external intent asked for, and a
 * warm intent arriving while locked is stashed until unlock. External
 * routes are additionally allowlisted so an arbitrary EXTRA_ROUTE string
 * from another app can never deep-link past the gate into archive screens.
 */
object LockRouting {

    /** Routes an external intent may ask for (patterns, as in [Routes]). */
    private val EXTERNAL_ROUTE_PATTERNS = setOf(
        Routes.DIALER, Routes.SEARCH, Routes.HOME, Routes.CONTACTS, Routes.TIMELINE
    )

    /**
     * Normalise a route arriving from outside the app. Concrete dialer
     * routes ("dialer?number=…") map to their pattern for the allowlist
     * check but keep their concrete form when allowed. Anything else
     * (settings, contact detail, junk) is rejected -> null.
     */
    fun sanitizeExternalRoute(route: String?): String? {
        val trimmed = route?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pattern = when {
            trimmed == Routes.DIALER || trimmed.startsWith("dialer?") -> Routes.DIALER
            trimmed == Routes.TIMELINE || trimmed.startsWith("timeline?") ||
                trimmed == "timeline" -> Routes.TIMELINE
            else -> trimmed.substringBefore('?')
        }
        return trimmed.takeIf { pattern in EXTERNAL_ROUTE_PATTERNS }
    }

    /** Cold start must show the lock before anything else. */
    fun coldStartRequiresLock(onboardingDone: Boolean, lockEnabled: Boolean): Boolean =
        onboardingDone && lockEnabled

    /**
     * Where a cold start goes once splash finishes: onboarding first, then
     * the lock (regardless of [externalRoute]), then the external route,
     * then the user's start route.
     */
    fun coldStartDestination(
        onboardingDone: Boolean,
        lockEnabled: Boolean,
        externalRoute: String?,
        startRoute: String
    ): String = when {
        !onboardingDone -> Routes.ONBOARDING
        coldStartRequiresLock(onboardingDone, lockEnabled) -> Routes.LOCK
        externalRoute != null -> externalRoute
        else -> Routes.startDestination(startRoute)
    }

    /**
     * A warm intent (onNewIntent) while the lock screen is showing must not
     * navigate anywhere: the route is stashed and honoured after unlock.
     * Returns true when the intent should be stashed instead of followed.
     */
    fun shouldStashWarmIntent(currentRoute: String?, lockEnabled: Boolean): Boolean =
        lockEnabled && currentRoute == Routes.LOCK

    /** After unlocking: the stashed/external route wins over the start route. */
    fun destinationAfterUnlock(pendingRoute: String?, startRoute: String): String =
        pendingRoute ?: Routes.startDestination(startRoute)

    /**
     * Auto-lock on resume: lock when the app was backgrounded for at least
     * [autoLockMinutes] (0 = immediately). [backgroundedAtElapsed] and
     * [nowElapsed] are elapsedRealtime values; 0 backgrounded means "not
     * backgrounded / already handled". Exempt routes (splash, onboarding,
     * permissions, the lock itself) never auto-lock.
     */
    fun shouldAutoLock(
        onboardingDone: Boolean,
        lockEnabled: Boolean,
        currentRoute: String?,
        exemptRoutes: Set<String>,
        backgroundedAtElapsed: Long,
        nowElapsed: Long,
        autoLockMinutes: Int
    ): Boolean {
        if (!onboardingDone || !lockEnabled) return false
        if (currentRoute == null || currentRoute in exemptRoutes) return false
        if (backgroundedAtElapsed <= 0L) return false
        val awayMs = nowElapsed - backgroundedAtElapsed
        if (awayMs < 0L) return false
        return awayMs >= autoLockMinutes.coerceAtLeast(0) * 60_000L
    }
}
