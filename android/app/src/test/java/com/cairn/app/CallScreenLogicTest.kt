package com.cairn.app

import android.telecom.CallAudioState
import com.cairn.app.telephony.CallScreenLogic
import com.cairn.app.telephony.CallScreenLogic.NotificationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.4.2 call-screen regressions from Akinade's device screenshot:
 * More duplicating the speaker control, no proximity blanking at the
 * ear, and the disturbing heads-up banner during outgoing/active calls.
 */
class CallNotificationModeTest {

    private fun mode(
        hasCall: Boolean = true,
        ringing: Boolean = false,
        disconnected: Boolean = false,
        uiForeground: Boolean = false,
        lockedOrScreenOff: Boolean = false
    ) = CallScreenLogic.notificationMode(
        hasCall, ringing, disconnected, uiForeground, lockedOrScreenOff
    )

    @Test fun outgoingAndActiveCallsNeverBanner() {
        // Dialing/active/held, in any UI/lock state: quiet shade only.
        for (ui in listOf(true, false)) {
            for (locked in listOf(true, false)) {
                assertEquals(
                    NotificationMode.ONGOING_QUIET,
                    mode(ringing = false, uiForeground = ui, lockedOrScreenOff = locked)
                )
            }
        }
    }

    @Test fun incomingInAnotherAppGetsBanner() {
        assertEquals(
            NotificationMode.INCOMING_BANNER,
            mode(ringing = true, uiForeground = false, lockedOrScreenOff = false)
        )
    }

    @Test fun incomingWhileLockedGetsFullScreen() {
        assertEquals(
            NotificationMode.INCOMING_FULL_SCREEN,
            mode(ringing = true, uiForeground = false, lockedOrScreenOff = true)
        )
    }

    @Test fun incomingWhileCallUiShowingGetsNoBanner() {
        for (locked in listOf(true, false)) {
            assertEquals(
                NotificationMode.INCOMING_IN_UI,
                mode(ringing = true, uiForeground = true, lockedOrScreenOff = locked)
            )
        }
    }

    // v1.5.1: a ringing call must never have no visible surface.
    @Test fun ringingAlwaysSurfacesSomewhere() {
        val surfaces = CallScreenLogic.RingingSurface.entries
        for (ui in listOf(true, false)) {
            for (locked in listOf(true, false)) {
                for (usable in listOf(true, false)) {
                    for (fsi in listOf(true, false)) {
                        val surface = CallScreenLogic.ringingSurface(
                            ringing = true, uiForeground = ui,
                            lockedOrScreenOff = locked,
                            notificationsUsable = usable,
                            fullScreenIntentAllowed = fsi
                        )
                        assertTrue(surface in surfaces)
                        assertTrue(
                            surface != CallScreenLogic.RingingSurface.NONE
                        )
                    }
                }
            }
        }
    }

    @Test fun ringingWithNotificationsOffLaunchesUi() {
        // The v1.4.2 invisible-incoming-call bug: no permission / blocked
        // channel must fall back to launching the in-call UI, in every
        // lock state, instead of posting nothing.
        for (locked in listOf(true, false)) {
            assertEquals(
                CallScreenLogic.RingingSurface.LAUNCH_UI_FALLBACK,
                CallScreenLogic.ringingSurface(
                    ringing = true, uiForeground = false,
                    lockedOrScreenOff = locked,
                    notificationsUsable = false,
                    fullScreenIntentAllowed = true
                )
            )
        }
    }

    @Test fun ringingSurfacesByContext() {
        assertEquals(
            CallScreenLogic.RingingSurface.BANNER,
            CallScreenLogic.ringingSurface(true, false, false, true, true)
        )
        assertEquals(
            CallScreenLogic.RingingSurface.FULL_SCREEN,
            CallScreenLogic.ringingSurface(true, false, true, true, true)
        )
        assertEquals(
            CallScreenLogic.RingingSurface.LAUNCH_UI_FALLBACK,
            CallScreenLogic.ringingSurface(true, false, true, true, false)
        )
        assertEquals(
            CallScreenLogic.RingingSurface.IN_UI,
            CallScreenLogic.ringingSurface(true, true, false, false, false)
        )
        assertEquals(
            CallScreenLogic.RingingSurface.NONE,
            CallScreenLogic.ringingSurface(false, false, false, true, true)
        )
    }

    @Test fun noCallOrEndedCallGetsNoNotification() {
        assertEquals(NotificationMode.NONE, mode(hasCall = false))
        assertEquals(NotificationMode.NONE, mode(disconnected = true))
        assertEquals(NotificationMode.NONE, mode(ringing = true, disconnected = true))
    }
}

class ProximityLockTest {

    @Test fun earpieceDialingAndActiveBlankAtEar() {
        assertTrue(
            CallScreenLogic.shouldHoldProximityLock(
                dialing = true, active = false, route = CallAudioState.ROUTE_EARPIECE
            )
        )
        assertTrue(
            CallScreenLogic.shouldHoldProximityLock(
                dialing = false, active = true, route = CallAudioState.ROUTE_EARPIECE
            )
        )
    }

    @Test fun loudspeakerBluetoothAndHeadsetStayOn() {
        for (route in listOf(
            CallAudioState.ROUTE_SPEAKER,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_WIRED_HEADSET
        )) {
            assertFalse(
                CallScreenLogic.shouldHoldProximityLock(
                    dialing = false, active = true, route = route
                )
            )
            assertFalse(
                CallScreenLogic.shouldHoldProximityLock(
                    dialing = true, active = false, route = route
                )
            )
        }
    }

    @Test fun ringingHeldAndNoCallStayVisible() {
        // Not dialing and not active covers ringing (must see Answer),
        // on-hold, disconnected and no-call states.
        assertFalse(
            CallScreenLogic.shouldHoldProximityLock(
                dialing = false, active = false, route = CallAudioState.ROUTE_EARPIECE
            )
        )
    }
}

class CallControlsTest {

    @Test fun everyControlAppearsExactlyOnceInEveryState() {
        for (showMore in listOf(true, false)) {
            for (canMerge in listOf(true, false)) {
                for (swap in listOf(true, false)) {
                    for (whatsapp in listOf(true, false)) {
                        for (hasNumber in listOf(true, false)) {
                            val controls = CallScreenLogic.visibleControls(
                                showMore, canMerge, swap, whatsapp, hasNumber
                            )
                            assertEquals(
                                "duplicates in $controls",
                                controls.size, controls.toSet().size
                            )
                            // The audio route is the single speaker/earpiece
                            // control — exactly once, expanded or not.
                            assertEquals(
                                1,
                                controls.count {
                                    it == CallScreenLogic.CONTROL_AUDIO_ROUTE
                                }
                            )
                            assertFalse(controls.contains("speaker"))
                            assertEquals(
                                1,
                                controls.count { it == CallScreenLogic.CONTROL_END }
                            )
                            assertEquals(
                                1,
                                controls.count { it == CallScreenLogic.CONTROL_KEYPAD }
                            )
                        }
                    }
                }
            }
        }
    }

    @Test fun moreOnlyRevealsSecondaryActions() {
        val collapsed = CallScreenLogic.visibleControls(
            showMore = false, canMerge = true, swapShownInMainRow = true,
            whatsappAvailable = true, hasNumber = true
        )
        val expanded = CallScreenLogic.visibleControls(
            showMore = true, canMerge = true, swapShownInMainRow = true,
            whatsappAvailable = true, hasNumber = true
        )
        assertEquals(
            listOf(
                CallScreenLogic.CONTROL_MERGE,
                CallScreenLogic.CONTROL_ADD_CALL,
                CallScreenLogic.CONTROL_WHATSAPP,
                CallScreenLogic.CONTROL_MESSAGE
            ),
            expanded - collapsed.toSet()
        )
        // Collapsed keeps the main grid + bottom row, nothing hidden lost.
        assertTrue(collapsed.contains(CallScreenLogic.CONTROL_MORE))
        assertTrue(collapsed.contains(CallScreenLogic.CONTROL_AUDIO_ROUTE))
    }

    @Test fun addCallNotDuplicatedWhenAlreadyInMainRow() {
        val secondary = CallScreenLogic.secondaryActions(
            canMerge = false, swapShownInMainRow = false,
            whatsappAvailable = false, hasNumber = true
        )
        assertEquals(listOf(CallScreenLogic.CONTROL_MESSAGE), secondary)
    }

    @Test fun noSecondaryActionsMeansNoMoreButton() {
        val controls = CallScreenLogic.visibleControls(
            showMore = true, canMerge = false, swapShownInMainRow = false,
            whatsappAvailable = false, hasNumber = false
        )
        assertFalse(controls.contains(CallScreenLogic.CONTROL_MORE))
    }
}
