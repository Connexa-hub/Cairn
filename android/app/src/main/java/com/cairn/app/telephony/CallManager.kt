package com.cairn.app.telephony

import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Process-wide view of the calls Telecom has handed to [CairnInCallService].
 *
 * The service is bound by the system, not by us, so this singleton is the
 * bridge between it and the in-call UI. Everything here is defensive:
 * Telecom objects can be in odd transitional states, details/handles can be
 * null, and a crash in the phone app during a call is the worst outcome.
 */
object CallManager {

    /** Immutable snapshot of one call for Compose; [call] is the live handle for actions. */
    data class CallSnapshot(
        val call: Call,
        val state: Int,
        val number: String?,
        val displayName: String?,
        val connectTimeMillis: Long,
        val isIncoming: Boolean,
        val canHold: Boolean,
        val canMerge: Boolean,
        val canSwap: Boolean,
        val isConference: Boolean,
        val conferenceableCount: Int,
        val disconnectCause: String?,
        val disconnectCauseCode: Int = DisconnectCause.UNKNOWN,
        /** Telecom account id for the SIM badge; match via [SimSelection]. */
        val accountHandleId: String? = null
    ) {
        val isRinging: Boolean get() = state == Call.STATE_RINGING
        val isActive: Boolean get() = state == Call.STATE_ACTIVE
        val isOnHold: Boolean get() = state == Call.STATE_HOLDING
        val isDisconnected: Boolean
            get() = state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING
        val isDialing: Boolean
            get() = state == Call.STATE_DIALING || state == Call.STATE_CONNECTING ||
                state == Call.STATE_NEW || state == Call.STATE_SELECT_PHONE_ACCOUNT
    }

    private val _calls = MutableStateFlow<List<CallSnapshot>>(emptyList())
    val calls: StateFlow<List<CallSnapshot>> = _calls.asStateFlow()

    private val _audioState = MutableStateFlow<CallAudioState?>(null)
    val audioState: StateFlow<CallAudioState?> = _audioState.asStateFlow()

    // Live calls in arrival order; callbacks registered exactly once per call.
    private val liveCalls = mutableListOf<Call>()
    private val callbacks = mutableMapOf<Call, Call.Callback>()

    @Volatile
    private var serviceRef: WeakReference<CairnInCallService>? = null

    /** Notified (on the main thread, where Telecom calls us) after every change. */
    @Volatile
    var onCallsChanged: (() -> Unit)? = null

    /**
     * True while [InCallActivity] is started (in front of the user).
     * Drives notification behaviour: a ringing call only gets a heads-up
     * banner when the call UI is NOT already showing, and an active call
     * never banners at all.
     */
    @Volatile
    var inCallUiForeground: Boolean = false
        private set

    fun setInCallUiForeground(foreground: Boolean) {
        if (inCallUiForeground == foreground) return
        inCallUiForeground = foreground
        runCatching { onCallsChanged?.invoke() }
    }

    private fun service(): CairnInCallService? = serviceRef?.get()

    internal fun attachService(service: CairnInCallService) {
        serviceRef = WeakReference(service)
        runCatching { _audioState.value = service.callAudioState }
        refresh()
    }

    internal fun detachService(service: CairnInCallService) {
        if (serviceRef?.get() === service) serviceRef = null
        synchronized(liveCalls) {
            liveCalls.forEach { call -> callbacks.remove(call)?.let { cb -> runCatching { call.unregisterCallback(cb) } } }
            liveCalls.clear()
        }
        _audioState.value = null
        refresh()
    }

    internal fun onCallAdded(call: Call) {
        synchronized(liveCalls) {
            if (liveCalls.contains(call)) return
            liveCalls.add(call)
            val callback = object : Call.Callback() {
                override fun onStateChanged(c: Call, state: Int) = refresh()
                override fun onDetailsChanged(c: Call, details: Call.Details) = refresh()
                override fun onConferenceableCallsChanged(c: Call, conferenceableCalls: MutableList<Call>) = refresh()
                override fun onParentChanged(c: Call, parent: Call?) = refresh()
                override fun onChildrenChanged(c: Call, children: MutableList<Call>) = refresh()
                override fun onPostDialWait(c: Call, remainingPostDialSequence: String) {
                    // Post-dial (pause/wait) sequences: proceed automatically
                    // rather than stranding the call waiting for input.
                    runCatching { c.postDialContinue(true) }
                    refresh()
                }
            }
            callbacks[call] = callback
            runCatching { call.registerCallback(callback) }
        }
        refresh()
    }

    internal fun onCallRemoved(call: Call) {
        synchronized(liveCalls) {
            liveCalls.remove(call)
            callbacks.remove(call)?.let { cb -> runCatching { call.unregisterCallback(cb) } }
        }
        refresh()
    }

    internal fun onAudioStateChanged(state: CallAudioState?) {
        _audioState.value = state
    }

    /** Rebuild snapshots, most-important call first (ringing > active > dialing > hold). */
    fun refresh() {
        val snapshot = synchronized(liveCalls) { liveCalls.toList() }
            .mapNotNull { call -> runCatching { snapshotOf(call) }.getOrNull() }
            .sortedBy { priority(it.state) }
        _calls.value = snapshot
        runCatching { onCallsChanged?.invoke() }
    }

    private fun priority(state: Int): Int = when (state) {
        Call.STATE_RINGING -> 0
        Call.STATE_ACTIVE -> 1
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW,
        Call.STATE_SELECT_PHONE_ACCOUNT -> 2
        Call.STATE_HOLDING -> 3
        Call.STATE_DISCONNECTING -> 4
        else -> 5
    }

    private fun snapshotOf(call: Call): CallSnapshot {
        val details = runCatching { call.details }.getOrNull()
        val state = runCatching { call.state }.getOrDefault(Call.STATE_DISCONNECTED)
        val handle = runCatching { details?.handle }.getOrNull()
        val number = handle?.schemeSpecificPart?.takeIf { it.isNotBlank() }
        val capabilities = details?.callCapabilities ?: 0
        val properties = details?.callProperties ?: 0
        val directionIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { details?.callDirection == Call.Details.DIRECTION_INCOMING }.getOrDefault(false)
        } else {
            state == Call.STATE_RINGING
        }
        return CallSnapshot(
            call = call,
            state = state,
            number = number,
            displayName = runCatching { details?.callerDisplayName }.getOrNull()
                ?.takeIf { it.isNotBlank() },
            connectTimeMillis = details?.connectTimeMillis ?: 0L,
            isIncoming = directionIncoming || state == Call.STATE_RINGING,
            canHold = capabilities and Call.Details.CAPABILITY_HOLD != 0 ||
                capabilities and Call.Details.CAPABILITY_SUPPORT_HOLD != 0,
            canMerge = capabilities and Call.Details.CAPABILITY_MERGE_CONFERENCE != 0,
            canSwap = capabilities and Call.Details.CAPABILITY_SWAP_CONFERENCE != 0,
            isConference = properties and Call.Details.PROPERTY_CONFERENCE != 0,
            conferenceableCount = runCatching { call.conferenceableCalls?.size ?: 0 }.getOrDefault(0),
            disconnectCause = if (state == Call.STATE_DISCONNECTED) {
                runCatching { details?.disconnectCause?.label?.toString() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            } else null,
            disconnectCauseCode = runCatching {
                details?.disconnectCause?.code
            }.getOrNull() ?: DisconnectCause.UNKNOWN,
            accountHandleId = runCatching { details?.accountHandle?.id }.getOrNull()
        )
    }

    fun primary(): CallSnapshot? = _calls.value.firstOrNull { !it.isDisconnected }
        ?: _calls.value.firstOrNull()

    fun hasLiveCalls(): Boolean = _calls.value.any { !it.isDisconnected }

    // ---- Actions (all no-throw; Telecom rejects invalid transitions itself) ----

    fun answer(call: Call) {
        runCatching { call.answer(0) } // 0 = audio only, no video state
        refresh()
    }

    /** Decline a ringing call, or end any other call. */
    fun declineOrEnd(call: Call) {
        runCatching {
            if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
        }
        refresh()
    }

    fun hold(call: Call) {
        runCatching { call.hold() }
        refresh()
    }

    fun unhold(call: Call) {
        runCatching { call.unhold() }
        refresh()
    }

    fun toggleHold(snapshot: CallSnapshot) =
        if (snapshot.isOnHold) unhold(snapshot.call) else hold(snapshot.call)

    /** Merge the primary call with another conferenceable call, when Telecom allows. */
    fun merge(snapshot: CallSnapshot) {
        val call = snapshot.call
        runCatching {
            when {
                snapshot.canMerge -> call.mergeConference()
                else -> call.conferenceableCalls?.firstOrNull()?.let { call.conference(it) }
            }
        }
        refresh()
    }

    fun swap(snapshot: CallSnapshot) {
        runCatching { snapshot.call.swapConference() }
        refresh()
    }

    fun playDtmf(call: Call, digit: Char) {
        runCatching { call.playDtmfTone(digit) }
    }

    fun stopDtmf(call: Call) {
        runCatching { call.stopDtmfTone() }
    }

    fun setMuted(muted: Boolean) {
        runCatching { service()?.setMuted(muted) }
    }

    fun toggleMuted() {
        val muted = _audioState.value?.isMuted ?: false
        setMuted(!muted)
    }

    fun setAudioRoute(route: Int) {
        runCatching { service()?.setAudioRoute(route) }
    }

    /** Cycle speaker → bluetooth → wired → earpiece through routes the device supports. */
    fun cycleAudioRoute() {
        val state = _audioState.value ?: return
        val supported = state.supportedRouteMask
        val order = listOf(
            CallAudioState.ROUTE_SPEAKER,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_WIRED_HEADSET,
            CallAudioState.ROUTE_EARPIECE
        ).filter { supported and it != 0 }
        if (order.isEmpty()) return
        val currentIndex = order.indexOf(state.route)
        setAudioRoute(order[(currentIndex + 1) % order.size])
    }

    fun audioRouteLabel(route: Int): String = when (route) {
        CallAudioState.ROUTE_SPEAKER -> "Speaker"
        CallAudioState.ROUTE_BLUETOOTH -> "Bluetooth"
        CallAudioState.ROUTE_WIRED_HEADSET -> "Headset"
        CallAudioState.ROUTE_EARPIECE -> "Earpiece"
        else -> "Audio"
    }
}
