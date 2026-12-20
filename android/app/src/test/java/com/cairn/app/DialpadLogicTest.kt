package com.cairn.app

import com.cairn.app.domain.DialpadLogic
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recents dialpad show/hide triggers (Akinade, 2026-12-20). */
class DialpadLogicTest {

    @Test fun swipeUpHidesPadDown() {
        assertFalse(DialpadLogic.shouldHideOnSwipeUp(0f))
        assertFalse(DialpadLogic.shouldHideOnSwipeUp(-20f))
        assertTrue(DialpadLogic.shouldHideOnSwipeUp(-48f))
        assertTrue(DialpadLogic.shouldHideOnSwipeUp(-120f))
        // Downward drag is the dismiss gesture, not swipe-up.
        assertFalse(DialpadLogic.shouldHideOnSwipeUp(80f))
    }

    @Test fun dragDownDismisses() {
        assertFalse(DialpadLogic.shouldDismissOnDragDown(40f))
        assertTrue(DialpadLogic.shouldDismissOnDragDown(120f))
    }

    @Test fun scrollingListHidesPadOnlyWhenUpAndReallyScrolling() {
        assertTrue(DialpadLogic.shouldHideOnListScroll(true, true, 30f))
        assertTrue(DialpadLogic.shouldHideOnListScroll(true, true, -30f))
        // Resting finger / tiny jitter keeps the pad.
        assertFalse(DialpadLogic.shouldHideOnListScroll(true, true, 5f))
        assertFalse(DialpadLogic.shouldHideOnListScroll(true, false, 200f))
        // Already hidden: nothing to do.
        assertFalse(DialpadLogic.shouldHideOnListScroll(false, true, 200f))
    }

    @Test fun backClosesPadFirst() {
        assertTrue(DialpadLogic.backClosesPad(true))
        assertFalse(DialpadLogic.backClosesPad(false))
    }
}
