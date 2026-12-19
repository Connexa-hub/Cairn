package com.cairn.app

import androidx.compose.ui.graphics.luminance
import com.cairn.app.domain.Greeting
import com.cairn.app.telephony.CallRecorder
import com.cairn.app.ui.navigation.LockRouting
import com.cairn.app.ui.navigation.Routes
import com.cairn.app.ui.theme.DarkColors
import com.cairn.app.ui.theme.LightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.4.0 regressions: greeting boundaries + chosen-name handling, lock
 * gating of every entry path, and the dark/light content-colour contrast
 * whose absence made contact names invisible (black on black).
 */
class GreetingTest {

    @Test fun morningBoundaries() {
        assertEquals("Good morning", Greeting.greetingForHour(5, null))
        assertEquals("Good morning", Greeting.greetingForHour(11, null))
    }

    @Test fun afternoonBoundaries() {
        assertEquals("Good afternoon", Greeting.greetingForHour(12, null))
        assertEquals("Good afternoon", Greeting.greetingForHour(16, null))
    }

    @Test fun eveningBoundaries() {
        assertEquals("Good evening", Greeting.greetingForHour(17, null))
        assertEquals("Good evening", Greeting.greetingForHour(23, null))
        assertEquals("Good evening", Greeting.greetingForHour(0, null))
        assertEquals("Good evening", Greeting.greetingForHour(4, null))
    }

    @Test fun chosenNameIsUsed() {
        assertEquals("Good morning, Ada", Greeting.greetingForHour(9, "Ada"))
        assertEquals("Good evening, Ada Lovelace", Greeting.greetingForHour(20, " Ada Lovelace "))
    }

    @Test fun blankNameMeansNoName() {
        assertEquals("Good morning", Greeting.greetingForHour(9, ""))
        assertEquals("Good morning", Greeting.greetingForHour(9, "   "))
        assertEquals("Good morning", Greeting.greetingForHour(9, null))
    }
}

class LockRoutingTest {

    @Test fun coldStartLocksRegardlessOfExternalRoute() {
        assertEquals(
            Routes.LOCK,
            LockRouting.coldStartDestination(
                onboardingDone = true, lockEnabled = true,
                externalRoute = Routes.dialer("123"), startRoute = "recents"
            )
        )
        assertEquals(
            Routes.LOCK,
            LockRouting.coldStartDestination(
                onboardingDone = true, lockEnabled = true,
                externalRoute = null, startRoute = "home"
            )
        )
    }

    @Test fun coldStartOnboardingFirst() {
        assertEquals(
            Routes.ONBOARDING,
            LockRouting.coldStartDestination(
                onboardingDone = false, lockEnabled = true,
                externalRoute = Routes.SEARCH, startRoute = "recents"
            )
        )
    }

    @Test fun coldStartUnlockedHonoursExternalThenStartRoute() {
        assertEquals(
            Routes.SEARCH,
            LockRouting.coldStartDestination(
                onboardingDone = true, lockEnabled = false,
                externalRoute = Routes.SEARCH, startRoute = "recents"
            )
        )
        assertEquals(
            Routes.CONTACTS,
            LockRouting.coldStartDestination(
                onboardingDone = true, lockEnabled = false,
                externalRoute = null, startRoute = "contacts"
            )
        )
    }

    @Test fun externalRouteAllowlist() {
        assertEquals(Routes.dialer("123"), LockRouting.sanitizeExternalRoute(Routes.dialer("123")))
        assertEquals(Routes.SEARCH, LockRouting.sanitizeExternalRoute(Routes.SEARCH))
        assertEquals(Routes.HOME, LockRouting.sanitizeExternalRoute(Routes.HOME))
        assertEquals(Routes.CONTACTS, LockRouting.sanitizeExternalRoute(Routes.CONTACTS))
        assertEquals(Routes.TIMELINE, LockRouting.sanitizeExternalRoute(Routes.TIMELINE))
        // Archive/settings/deep links and junk are rejected.
        assertNull(LockRouting.sanitizeExternalRoute(Routes.SETTINGS))
        assertNull(LockRouting.sanitizeExternalRoute(Routes.contactDetail(42)))
        assertNull(LockRouting.sanitizeExternalRoute(Routes.SECURITY))
        assertNull(LockRouting.sanitizeExternalRoute("nonsense"))
        assertNull(LockRouting.sanitizeExternalRoute(""))
        assertNull(LockRouting.sanitizeExternalRoute(null))
    }

    @Test fun warmIntentWhileLockedIsStashed() {
        assertTrue(LockRouting.shouldStashWarmIntent(Routes.LOCK, lockEnabled = true))
        assertFalse(LockRouting.shouldStashWarmIntent(Routes.LOCK, lockEnabled = false))
        assertFalse(LockRouting.shouldStashWarmIntent(Routes.TIMELINE, lockEnabled = true))
    }

    @Test fun destinationAfterUnlockPrefersPending() {
        assertEquals(
            Routes.SEARCH,
            LockRouting.destinationAfterUnlock(Routes.SEARCH, "recents")
        )
        assertEquals(
            Routes.timeline(),
            LockRouting.destinationAfterUnlock(null, "recents")
        )
    }

    @Test fun autoLockTiming() {
        val exempt = setOf(Routes.SPLASH, Routes.ONBOARDING, Routes.PERMISSIONS, Routes.LOCK)
        fun check(route: String?, awayMs: Long, minutes: Int) =
            LockRouting.shouldAutoLock(
                onboardingDone = true, lockEnabled = true, currentRoute = route,
                exemptRoutes = exempt, backgroundedAtElapsed = 10_000L,
                nowElapsed = 10_000L + awayMs, autoLockMinutes = minutes
            )
        assertFalse(check(Routes.TIMELINE, 30_000L, 1))
        assertTrue(check(Routes.TIMELINE, 60_000L, 1))
        assertTrue(check(Routes.TIMELINE, 0L, 0))
        assertFalse(check(Routes.LOCK, 999_000L, 0))
        assertFalse(check(Routes.PERMISSIONS, 999_000L, 0))
        assertFalse(check(null, 999_000L, 0))
    }

    @Test fun autoLockRequiresLockAndOnboarding() {
        assertFalse(
            LockRouting.shouldAutoLock(
                onboardingDone = true, lockEnabled = false,
                currentRoute = Routes.TIMELINE, exemptRoutes = emptySet(),
                backgroundedAtElapsed = 1L, nowElapsed = 999_999L,
                autoLockMinutes = 0
            )
        )
        assertFalse(
            LockRouting.shouldAutoLock(
                onboardingDone = false, lockEnabled = true,
                currentRoute = Routes.TIMELINE, exemptRoutes = emptySet(),
                backgroundedAtElapsed = 1L, nowElapsed = 999_999L,
                autoLockMinutes = 0
            )
        )
        // Not backgrounded (0) never locks.
        assertFalse(
            LockRouting.shouldAutoLock(
                onboardingDone = true, lockEnabled = true,
                currentRoute = Routes.TIMELINE, exemptRoutes = emptySet(),
                backgroundedAtElapsed = 0L, nowElapsed = 999_999L,
                autoLockMinutes = 0
            )
        )
    }
}

class ThemeContrastTest {

    /**
     * The v1.3.0 invisible-names bug: default content colour was black on
     * a black background. CairnTheme now provides LocalContentColor =
     * onBackground; these assertions pin the scheme values that provider
     * relies on (dark: light text on dark bg; light: dark text on light bg).
     */
    @Test fun darkSchemeContentContrastsBackground() {
        assertTrue(DarkColors.background.luminance() < 0.1f)
        assertTrue(DarkColors.onBackground.luminance() > 0.9f)
        assertTrue(DarkColors.onSurface.luminance() > 0.9f)
        assertTrue(DarkColors.surface.luminance() < 0.1f)
    }

    @Test fun lightSchemeContentContrastsBackground() {
        assertTrue(LightColors.background.luminance() > 0.8f)
        assertTrue(LightColors.onBackground.luminance() < 0.1f)
        assertTrue(LightColors.onSurface.luminance() < 0.1f)
        assertTrue(LightColors.surface.luminance() > 0.9f)
    }
}
