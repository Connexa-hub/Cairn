package com.cairn.app.domain

/**
 * Recents dialpad show/hide rules (Akinade, 2026-12-20):
 * swipe up -> pad disappears sliding down; tap the dialer button ->
 * pad appears sliding up from the bottom; scrolling the number list
 * -> pad disappears so the list has the full screen. Pure thresholds
 * so the triggers are unit-tested; gesture feel is a device test.
 */
object DialpadLogic {

    /** Upward drag (px) on the pad's handle area that hides it. */
    const val SWIPE_UP_HIDE_PX = -48f

    /** Downward drag (px) on the handle that dismisses it (existing). */
    const val DRAG_DOWN_DISMISS_PX = 90f

    /** Accumulated list-scroll distance (px) that hides the pad. */
    const val LIST_SCROLL_HIDE_PX = 24f

    fun shouldHideOnSwipeUp(totalDragY: Float): Boolean =
        totalDragY <= SWIPE_UP_HIDE_PX

    fun shouldDismissOnDragDown(dragOffsetY: Float): Boolean =
        dragOffsetY > DRAG_DOWN_DISMISS_PX

    /**
     * Hide only while the pad is up and the user is actually scrolling
     * the list past a small threshold — a resting finger or the pad's
     * own opening animation must never hide it.
     */
    fun shouldHideOnListScroll(
        padVisible: Boolean,
        isScrolling: Boolean,
        accumulatedScrollPx: Float
    ): Boolean = padVisible && isScrolling &&
        kotlin.math.abs(accumulatedScrollPx) >= LIST_SCROLL_HIDE_PX

    /** Back closes the pad first; only then does it leave Recents. */
    fun backClosesPad(padVisible: Boolean): Boolean = padVisible
}
