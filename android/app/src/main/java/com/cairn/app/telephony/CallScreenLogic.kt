package com.cairn.app.telephony

import android.telecom.CallAudioState
import android.telecom.DisconnectCause

/**
 * Pure decision logic for the call screen, kept free of Android runtime
 * objects so it is unit-testable: which notification surface a call gets,
 * when the proximity sensor may blank the screen, and which controls are
 * visible (so no control can ever render twice).
 */
object CallScreenLogic {

    /** How a call is surfaced outside the in-call UI. */
    enum class NotificationMode {
        /** No call (or it ended): no notification at all. */
        NONE,

        /**
         * Ringing while the user is in another app on an unlocked, awake
         * device: a heads-up banner with Answer/Decline; tapping it opens
         * the full-screen incoming UI. The UI is NOT launched for them.
         */
        INCOMING_BANNER,

        /**
         * Ringing while locked or screen-off: full-screen incoming UI
         * (direct launch + full-screen intent), as a phone should.
         */
        INCOMING_FULL_SCREEN,

        /**
         * Ringing while the in-call UI is already in front of the user
         * (e.g. call waiting): quiet shade entry only, no banner over
         * the call screen they are already looking at.
         */
        INCOMING_IN_UI,

        /**
         * Dialing/active/held call: silent, low-importance ongoing entry
         * in the shade. Never a heads-up banner — the disturbing banner
         * over outgoing/active calls was the v1.4.1 bug.
         */
        ONGOING_QUIET
    }

    /** How a ringing call is guaranteed to surface. Never "nothing". */
    enum class RingingSurface {
        BANNER, FULL_SCREEN, IN_UI, LAUNCH_UI_FALLBACK, NONE
    }

    /**
     * Decide the ringing surface taking notification health into account.
     * v1.4.2 could strand a ringing call with no visible surface at all:
     * if POST_NOTIFICATIONS was not granted, notifications were switched
     * off, or the (reused) call channel had been silenced by the user,
     * the banner was never posted and the only fallback was a background
     * activity launch some OEMs block. Now: whenever notifications can't
     * be trusted, launch the in-call UI directly — a ringing phone must
     * always show something answerable.
     */
    fun ringingSurface(
        ringing: Boolean,
        uiForeground: Boolean,
        lockedOrScreenOff: Boolean,
        notificationsUsable: Boolean,
        fullScreenIntentAllowed: Boolean
    ): RingingSurface = when {
        !ringing -> RingingSurface.NONE
        uiForeground -> RingingSurface.IN_UI
        !notificationsUsable -> RingingSurface.LAUNCH_UI_FALLBACK
        lockedOrScreenOff && fullScreenIntentAllowed -> RingingSurface.FULL_SCREEN
        lockedOrScreenOff -> RingingSurface.LAUNCH_UI_FALLBACK
        else -> RingingSurface.BANNER
    }

    fun notificationMode(
        hasCall: Boolean,
        ringing: Boolean,
        disconnected: Boolean,
        uiForeground: Boolean,
        lockedOrScreenOff: Boolean
    ): NotificationMode = when {
        !hasCall || disconnected -> NotificationMode.NONE
        !ringing -> NotificationMode.ONGOING_QUIET
        uiForeground -> NotificationMode.INCOMING_IN_UI
        lockedOrScreenOff -> NotificationMode.INCOMING_FULL_SCREEN
        else -> NotificationMode.INCOMING_BANNER
    }

    /**
     * The proximity sensor may blank the screen only while a call is
     * dialing or active AND the audio route is the earpiece. Loudspeaker,
     * Bluetooth and wired headset mean the phone is not at the ear, so the
     * screen must stay on; ringing must stay visible so the user can
     * answer. [route] is a [CallAudioState] route constant.
     */
    fun shouldHoldProximityLock(dialing: Boolean, active: Boolean, route: Int): Boolean =
        (dialing || active) && route == CallAudioState.ROUTE_EARPIECE

    // ---- Control layout (single source of truth, no duplicates) ----

    const val CONTROL_RECORD = "record"
    const val CONTROL_MUTE = "mute"
    const val CONTROL_HOLD = "hold"
    const val CONTROL_ADD_OR_SWAP = "add_or_swap"
    const val CONTROL_CLEAR_CALLING = "clear_calling"
    const val CONTROL_MORE = "more"
    const val CONTROL_MERGE = "merge"
    const val CONTROL_ADD_CALL = "add_call"
    const val CONTROL_WHATSAPP = "whatsapp"
    const val CONTROL_MESSAGE = "message"

    /**
     * The one and only audio-route control (Earpiece/Speaker/Bluetooth/
     * Headset). v1.4.1 rendered this in the expanded More row AND a
     * separate Speaker button in the bottom row — the duplication
     * Akinade reported. There is deliberately no separate speaker id.
     */
    const val CONTROL_AUDIO_ROUTE = "audio_route"
    const val CONTROL_END = "end"
    const val CONTROL_KEYPAD = "keypad"

    /**
     * Secondary actions revealed by More: only actions not already
     * visible in the main grid or bottom row.
     */
    fun secondaryActions(
        canMerge: Boolean,
        swapShownInMainRow: Boolean,
        whatsappAvailable: Boolean,
        hasNumber: Boolean
    ): List<String> = buildList {
        if (canMerge) add(CONTROL_MERGE)
        // Add call is already in the main row unless Swap took its slot.
        if (swapShownInMainRow) add(CONTROL_ADD_CALL)
        if (whatsappAvailable) add(CONTROL_WHATSAPP)
        if (hasNumber) add(CONTROL_MESSAGE)
    }

    /** Every control visible in the given More state, in layout order. */
    fun visibleControls(
        showMore: Boolean,
        canMerge: Boolean,
        swapShownInMainRow: Boolean,
        whatsappAvailable: Boolean,
        hasNumber: Boolean
    ): List<String> {
        val secondary = secondaryActions(
            canMerge, swapShownInMainRow, whatsappAvailable, hasNumber
        )
        return buildList {
            add(CONTROL_RECORD)
            add(CONTROL_MUTE)
            add(CONTROL_HOLD)
            add(CONTROL_ADD_OR_SWAP)
            add(CONTROL_CLEAR_CALLING)
            if (secondary.isNotEmpty()) add(CONTROL_MORE)
            if (showMore) addAll(secondary)
            add(CONTROL_AUDIO_ROUTE)
            add(CONTROL_END)
            add(CONTROL_KEYPAD)
        }
    }

    /**
     * Was this call missed (v1.5.2 missed-call notification)? It rang,
     * was never answered, and the user did not reject it themselves.
     * Blocked numbers are rejected by Cairn before surfacing and must
     * never post a missed notification either — the service excludes
     * them before calling this.
     */
    fun isMissedCall(
        wasIncomingRinging: Boolean,
        wasAnswered: Boolean,
        disconnectCauseCode: Int
    ): Boolean {
        if (!wasIncomingRinging || wasAnswered) return false
        return disconnectCauseCode != DisconnectCause.REJECTED &&
            disconnectCauseCode != DisconnectCause.LOCAL
    }
}
