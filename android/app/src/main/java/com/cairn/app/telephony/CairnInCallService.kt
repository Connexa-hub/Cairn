package com.cairn.app.telephony

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.cairn.app.R
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Cairn's in-call service: bound by Telecom only while Cairn is the default
 * phone app. Owns bringing the in-call UI forward and the call
 * notification. Surface rules (see [CallScreenLogic.notificationMode]):
 * outgoing/active calls get a silent low-importance shade entry and NEVER
 * a heads-up banner; a ringing call gets a heads-up Answer/Decline banner
 * only when the user is in another app on an unlocked device, full-screen
 * UI when locked/screen-off, and no banner when the call UI is already in
 * front of them. Call state itself lives in [CallManager].
 */
class CairnInCallService : InCallService() {

    // Calls we have already launched the UI for, so state churn doesn't
    // relaunch (and yank the user back) repeatedly for the same call.
    private val launchedFor = mutableSetOf<Call>()

    // Latest preferences (flash-call, blocked numbers, vibrate). Collected
    // for the service's lifetime; defaults until DataStore first emits,
    // with an explicit reload on each new call so a blocked number is
    // still rejected even if the collector has not emitted yet.
    @Volatile
    private var prefs: CairnPreferences = CairnPreferences()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var flashJob: Job? = null
    private var torchCameraId: String? = null
    private var wasActive = false

    // Signature of the last posted call notification. syncUiAndNotification
    // runs on every call/preference change; reposting an identical
    // notification is what made the old banner keep re-alerting.
    private var lastNotificationSignature: String? = null

    // Missed-call tracking (v1.5.2): calls that rang and were never
    // answered get Cairn's own missed-call notification when they end.
    private data class MissedCandidate(
        var number: String? = null,
        var displayName: String? = null,
        var wasRinging: Boolean = false,
        var wasAnswered: Boolean = false
    )
    private val missedCandidates = mutableMapOf<Call, MissedCandidate>()

    // Cached PhoneLookup result per number (name + photo) for the banner.
    private var cachedCallerNumber: String? = null
    private var cachedCallerName: String? = null
    private var cachedCallerPhoto: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        CallManager.onCallsChanged = { syncUiAndNotification() }
        CallManager.attachService(this)
        scope.launch {
            runCatching {
                PreferencesRepository(applicationContext).preferences.collect { latest ->
                    prefs = latest
                    syncUiAndNotification()
                }
            }
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        // Blocked numbers never surface: reject before UI/notification
        // when the cached prefs already know, and re-check with freshly
        // loaded prefs in case the collector had not emitted yet.
        if (rejectIfBlocked(call)) return
        CallManager.onCallAdded(call)
        scope.launch {
            val fresh = withTimeoutOrNull(2_000) {
                runCatching { PreferencesRepository(applicationContext).current() }.getOrNull()
            }
            if (fresh != null) {
                prefs = fresh
                if (rejectIfBlocked(call)) {
                    launchedFor.remove(call)
                    CallManager.onCallRemoved(call)
                    syncUiAndNotification()
                    return@launch
                }
            }
            syncUiAndNotification()
        }
        // Outgoing calls get the UI immediately — the user just dialed.
        // Incoming calls do NOT: syncUiAndNotification decides between
        // full-screen UI (locked/screen-off) and a heads-up banner (user
        // is in another app), so we never yank them out of what they are
        // doing. A call arriving in STATE_NEW is decided when it rings.
        if (!isIncoming(call)) launchInCallUi(call)
        syncUiAndNotification()
    }

    private fun isIncoming(call: Call): Boolean {
        val state = runCatching { call.state }.getOrNull() ?: return false
        if (state == Call.STATE_RINGING) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            runCatching {
                call.details?.callDirection == Call.Details.DIRECTION_INCOMING
            }.getOrDefault(false)
    }

    /**
     * Reject an incoming call from a blocked number. Returns true when the
     * call was rejected. Only ringing/incoming calls are touched — an
     * outgoing call to a blocked-listed number is the user's choice.
     */
    private fun rejectIfBlocked(call: Call): Boolean {
        val state = runCatching { call.state }.getOrNull() ?: return false
        val incoming = state == Call.STATE_RINGING ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                runCatching {
                    call.details?.callDirection == Call.Details.DIRECTION_INCOMING
                }.getOrDefault(false))
        if (!incoming) return false
        val number = runCatching {
            call.details?.handle?.schemeSpecificPart
        }.getOrNull()
        if (!BlockedNumbers.isBlocked(number, prefs.blockedNumbers)) return false
        runCatching { call.reject(false, null) }
        missedCandidates.remove(call)
        stopFlash()
        // No notification cancel here: a different (active) call may own
        // the notification; syncUiAndNotification reconciles it.
        return true
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        launchedFor.remove(call)
        // Snapshot before removal carries the disconnect cause.
        val snapshot = CallManager.calls.value.firstOrNull { it.call == call }
        val candidate = missedCandidates.remove(call)
        CallManager.onCallRemoved(call)
        if (candidate != null && snapshot != null &&
            CallScreenLogic.isMissedCall(
                wasIncomingRinging = candidate.wasRinging,
                wasAnswered = candidate.wasAnswered,
                disconnectCauseCode = snapshot.disconnectCauseCode
            )
        ) {
            val (name, _) = callerIdentity(snapshot)
            MissedCallNotifier.post(
                this,
                MissedCallNotifier.MissedEntry(
                    number = candidate.number ?: snapshot.number,
                    displayName = name ?: candidate.displayName,
                    atMillis = System.currentTimeMillis()
                )
            )
        }
        syncUiAndNotification()
    }

    /** Track ringing/answered per call for missed-call detection. */
    private fun trackMissedCandidates() {
        for (snapshot in CallManager.calls.value) {
            if (!snapshot.isIncoming) continue
            val candidate = missedCandidates.getOrPut(snapshot.call) {
                MissedCandidate()
            }
            if (snapshot.number != null) candidate.number = snapshot.number
            if (snapshot.displayName != null) {
                candidate.displayName = snapshot.displayName
            }
            if (snapshot.isRinging) candidate.wasRinging = true
            if (snapshot.isActive || snapshot.isOnHold) {
                candidate.wasAnswered = true
            }
        }
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        CallManager.onAudioStateChanged(audioState)
    }

    override fun onDestroy() {
        if (CallRecorder.isRecording()) CallRecorder.stop()
        stopFlash()
        scope.cancel()
        CallManager.onCallsChanged = null
        CallManager.detachService(this)
        cancelCallNotification()
        super.onDestroy()
    }

    private fun syncUiAndNotification() {
        trackMissedCandidates()
        val primary = CallManager.primary()
        // Auto-record: start when a call becomes ACTIVE (never while
        // ringing/dialing), stop/save when it ends. Manual recording from
        // the call screen shares CallRecorder, so auto-start is a no-op
        // if the user already pressed Record. Without RECORD_AUDIO this
        // silently does nothing — permission is asked contextually in
        // Call Settings / on the call screen, never from the service.
        when {
            primary != null && primary.isActive && prefs.autoRecordCalls ->
                CallRecorder.start(this, primary.number, primary.displayName)
            primary == null || primary.isDisconnected ->
                if (CallRecorder.isRecording()) CallRecorder.stop()
        }
        // Flash-call: blink the torch only while actually ringing.
        if (primary?.isRinging == true && prefs.flashCall) startFlash() else stopFlash()
        // Short buzz when a call connects, if the user wants it.
        val active = primary?.isActive == true
        if (active && !wasActive && prefs.vibrateOnCall) vibrateBriefly()
        wasActive = active
        if (primary != null && primary.isRinging && rejectIfBlocked(primary.call)) {
            launchedFor.remove(primary.call)
            CallManager.onCallRemoved(primary.call)
            syncUiAndNotification()
            return
        }
        val mode = CallScreenLogic.notificationMode(
            hasCall = primary != null,
            ringing = primary?.isRinging == true,
            disconnected = primary?.isDisconnected == true,
            uiForeground = CallManager.inCallUiForeground,
            lockedOrScreenOff = isLockedOrScreenOff()
        )
        when (mode) {
            CallScreenLogic.NotificationMode.NONE -> cancelCallNotification()
            CallScreenLogic.NotificationMode.INCOMING_FULL_SCREEN -> {
                // Locked/screen-off: full-screen incoming UI, launched
                // directly (default dialer) with the full-screen intent
                // notification as the sanctioned fallback.
                if (primary != null && primary.call !in launchedFor) {
                    launchInCallUi(primary.call)
                }
                if (primary != null) showCallNotification(primary, mode)
            }
            // Banner (in another app), in-UI ringing, and quiet ongoing:
            // notification only, never launch/yank the UI.
            else -> if (primary != null) showCallNotification(primary, mode)
        }
    }

    private fun isLockedOrScreenOff(): Boolean {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked == true) return true
        val power = getSystemService(PowerManager::class.java)
        return power?.isInteractive == false
    }

    // ---- Flash-call (torch blink while ringing) ----

    private fun startFlash() {
        if (flashJob?.isActive == true) return
        val cameraManager = getSystemService(CameraManager::class.java) ?: return
        val cameraId = torchCameraId ?: runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()?.also { torchCameraId = it } ?: return
        flashJob = scope.launch {
            var on = false
            try {
                while (true) {
                    on = !on
                    runCatching { cameraManager.setTorchMode(cameraId, on) }
                    delay(350)
                }
            } finally {
                runCatching { cameraManager.setTorchMode(cameraId, false) }
            }
        }
    }

    private fun stopFlash() {
        val job = flashJob ?: return
        flashJob = null
        job.cancel() // finally-block in startFlash turns the torch off
        // Belt and braces if the job had not started running yet.
        val cameraId = torchCameraId
        if (cameraId != null) {
            runCatching {
                getSystemService(CameraManager::class.java)?.setTorchMode(cameraId, false)
            }
        }
    }

    private fun vibrateBriefly() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(60)
            }
        }
    }

    private fun launchInCallUi(call: Call) {
        launchedFor.add(call)
        runCatching {
            startActivity(
                Intent(this, InCallActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            )
        }
    }

    private fun showCallNotification(
        primary: CallManager.CallSnapshot,
        mode: CallScreenLogic.NotificationMode
    ) {
        val ringingMode = mode == CallScreenLogic.NotificationMode.INCOMING_BANNER ||
            mode == CallScreenLogic.NotificationMode.INCOMING_FULL_SCREEN ||
            mode == CallScreenLogic.NotificationMode.INCOMING_IN_UI
        if (!notificationsUsable()) {
            // No banner is possible (permission not granted, notifications
            // off, or the incoming channel blocked). A ringing call must
            // never be invisible: launch the in-call UI directly, in
            // every ringing mode — v1.4.2 only did this for the banner
            // case and could strand the call with nothing on screen and
            // nothing in the shade.
            if (ringingMode && !CallManager.inCallUiForeground &&
                primary.call !in launchedFor
            ) {
                launchInCallUi(primary.call)
            }
            return
        }
        val (callerName, callerPhoto) = callerIdentity(primary)
        val title = callerName ?: primary.number ?: "Unknown caller"
        val ringing = mode == CallScreenLogic.NotificationMode.INCOMING_BANNER ||
            mode == CallScreenLogic.NotificationMode.INCOMING_FULL_SCREEN ||
            mode == CallScreenLogic.NotificationMode.INCOMING_IN_UI
        val text = when {
            ringing -> "Incoming call"
            primary.isOnHold -> "Call on hold"
            primary.isDialing -> "Calling…"
            else -> "Call in progress"
        }
        // Dedupe: identical reposts must not re-alert. This sync runs on
        // every call/preference change, which is exactly how the old
        // high-priority banner kept disturbing outgoing/active calls.
        val signature = "$mode|$title|$text|${primary.number}"
        if (signature == lastNotificationSignature) return

        val contentIntent = PendingIntent.getActivity(
            this, REQUEST_CONTENT,
            Intent(this, InCallActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val answerIntent = actionIntent(CallActionReceiver.ACTION_ANSWER, REQUEST_ANSWER)
        val declineIntent = actionIntent(CallActionReceiver.ACTION_DECLINE, REQUEST_DECLINE)
        val endIntent = actionIntent(CallActionReceiver.ACTION_END, REQUEST_END)

        val channelId = if (mode == CallScreenLogic.NotificationMode.ONGOING_QUIET ||
            mode == CallScreenLogic.NotificationMode.INCOMING_IN_UI
        ) {
            CHANNEL_ONGOING
        } else {
            CHANNEL_INCOMING
        }
        val person = Person.Builder()
            .setName(title)
            .setImportant(true)
            .apply {
                if (callerPhoto != null) {
                    setIcon(IconCompat.createWithBitmap(callerPhoto))
                }
            }
            .build()

        fun build(withCallStyle: Boolean): Notification {
            val builder = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                // Ringing must alert even when it replaces the quiet
                // ongoing entry under the same notification id
                // (call-waiting); onlyAlertOnce would swallow the banner.
                .setOnlyAlertOnce(
                    mode == CallScreenLogic.NotificationMode.ONGOING_QUIET ||
                        mode == CallScreenLogic.NotificationMode.INCOMING_IN_UI
                )
                .setContentIntent(contentIntent)
                .addPerson(person)
            if (callerPhoto != null) builder.setLargeIcon(callerPhoto)
            when (mode) {
                CallScreenLogic.NotificationMode.INCOMING_BANNER -> {
                    // The beautiful banner: high importance heads-up with
                    // Answer/Decline; tap opens full-screen incoming UI.
                    // No full-screen intent here — that is what would
                    // take over the app the user is currently in.
                    builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                    if (withCallStyle) {
                        builder.setStyle(
                            NotificationCompat.CallStyle.forIncomingCall(
                                person, declineIntent, answerIntent
                            )
                        )
                    } else {
                        builder.addAction(R.drawable.ic_stat_call, "Decline", declineIntent)
                        builder.addAction(R.drawable.ic_stat_call, "Answer", answerIntent)
                    }
                }
                CallScreenLogic.NotificationMode.INCOMING_FULL_SCREEN -> {
                    // Locked/screen-off: full-screen intent is the
                    // sanctioned surface (USE_FULL_SCREEN_INTENT is
                    // granted to the default dialer; Android 14+ limits
                    // it to calling/alarm apps, which Cairn is).
                    builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                    builder.setFullScreenIntent(contentIntent, true)
                    if (withCallStyle) {
                        builder.setStyle(
                            NotificationCompat.CallStyle.forIncomingCall(
                                person, declineIntent, answerIntent
                            )
                        )
                    } else {
                        builder.addAction(R.drawable.ic_stat_call, "Decline", declineIntent)
                        builder.addAction(R.drawable.ic_stat_call, "Answer", answerIntent)
                    }
                }
                CallScreenLogic.NotificationMode.INCOMING_IN_UI -> {
                    // Call UI already in front of the user: quiet shade
                    // entry with actions, no banner over their screen.
                    builder.setPriority(NotificationCompat.PRIORITY_LOW)
                    builder.setSilent(true)
                    builder.addAction(R.drawable.ic_stat_call, "Decline", declineIntent)
                    builder.addAction(R.drawable.ic_stat_call, "Answer", answerIntent)
                }
                else -> {
                    // ONGOING_QUIET: outgoing/active/held. Silent,
                    // low-importance, no heads-up, no full-screen intent.
                    builder.setPriority(NotificationCompat.PRIORITY_LOW)
                    builder.setSilent(true)
                    if (withCallStyle) {
                        builder.setStyle(
                            NotificationCompat.CallStyle.forOngoingCall(person, endIntent)
                        )
                    } else {
                        builder.addAction(R.drawable.ic_stat_call, "End call", endIntent)
                    }
                }
            }
            return builder.build()
        }

        val notification = runCatching { build(withCallStyle = true) }
            .getOrElse { build(withCallStyle = false) }
        val posted = runCatching {
            notificationManager().notify(NOTIFICATION_ID, notification)
            lastNotificationSignature = signature
            true
        }.getOrDefault(false)
        if (ringing && !CallManager.inCallUiForeground) {
            // Verify the post actually landed. If the system/OEM dropped
            // it (blocked channel, revoked permission mid-call, oversized
            // payload), fall back to launching the in-call UI so the
            // ringing call is never invisible.
            if (!posted && primary.call !in launchedFor) {
                launchInCallUi(primary.call)
            } else {
                scope.launch {
                    delay(700)
                    val stillRinging = CallManager.primary()?.let {
                        it.isRinging && it.call == primary.call
                    } == true
                    val visible = runCatching {
                        notificationManager().activeNotifications
                            .any { it.id == NOTIFICATION_ID }
                    }.getOrDefault(true)
                    if (stillRinging && !visible &&
                        !CallManager.inCallUiForeground &&
                        primary.call !in launchedFor
                    ) {
                        lastNotificationSignature = null
                        launchInCallUi(primary.call)
                    }
                }
            }
        }
    }

    /**
     * Caller name + photo for the banner: Telecom's display name first,
     * else a cached PhoneLookup against the phone contacts. Any failure
     * (no permission, unknown number) degrades to number-only.
     */
    private fun callerIdentity(
        primary: CallManager.CallSnapshot
    ): Pair<String?, Bitmap?> {
        val number = primary.number
        if (!number.isNullOrBlank() && number != cachedCallerNumber) {
            cachedCallerNumber = number
            cachedCallerName = null
            cachedCallerPhoto = null
            runCatching {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                contentResolver.query(
                    uri,
                    arrayOf(
                        ContactsContract.PhoneLookup.DISPLAY_NAME,
                        ContactsContract.PhoneLookup.PHOTO_URI
                    ),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cachedCallerName = cursor.getString(0)?.takeIf { it.isNotBlank() }
                        val photoUri = cursor.getString(1)
                        if (!photoUri.isNullOrBlank()) {
                            cachedCallerPhoto = contentResolver
                                .openInputStream(Uri.parse(photoUri))?.use { stream ->
                                    // Cap the bitmap: a full-size contact
                                    // photo can exceed the notification
                                    // transaction limit and get the whole
                                    // banner silently dropped.
                                    BitmapFactory.decodeStream(stream)?.let { bmp ->
                                        val max = 256
                                        if (bmp.width <= max && bmp.height <= max) bmp
                                        else {
                                            val scale = max.toFloat() /
                                                maxOf(bmp.width, bmp.height)
                                            Bitmap.createScaledBitmap(
                                                bmp,
                                                (bmp.width * scale).toInt().coerceAtLeast(1),
                                                (bmp.height * scale).toInt().coerceAtLeast(1),
                                                true
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }
        return (primary.displayName ?: cachedCallerName) to cachedCallerPhoto
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this, requestCode,
            Intent(this, CallActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /**
     * Can a call notification actually reach the user right now?
     * Permission granted (API 33+), notifications enabled for the app,
     * and the incoming channel not blocked (importance NONE).
     */
    private fun notificationsUsable(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = notificationManager()
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = manager.getNotificationChannel(CHANNEL_INCOMING)
            if (channel != null &&
                channel.importance == NotificationManager.IMPORTANCE_NONE
            ) {
                return false
            }
        }
        return true
    }

    private fun cancelCallNotification() {
        lastNotificationSignature = null
        runCatching { notificationManager().cancel(NOTIFICATION_ID) }
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // Incoming: high importance so the banner heads-up over another
        // app. Telecom owns ringtone/vibration; never double-ring.
        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            getString(R.string.call_notification_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming Cairn calls"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        // Ongoing: low importance, silent, shade-only. This separate
        // channel is the fix for the disturbing banner during
        // outgoing/active calls (they previously shared the high
        // channel above at maximum priority).
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            getString(R.string.ongoing_call_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Call in progress"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        runCatching {
            notificationManager().createNotificationChannels(listOf(incoming, ongoing))
            // Retire the pre-v1.5.1 channel so its (possibly user-silenced)
            // settings can't shadow the fresh incoming channel.
            notificationManager().deleteNotificationChannel(CHANNEL_INCOMING_LEGACY)
        }
    }

    companion object {
        // Fresh channel id (v1.5.1): the old "cairn_calls" channel was
        // the one that banner-ed during outgoing calls, so a user who
        // silenced/blocked it in system settings would silently lose
        // incoming-call banners too — Android preserves per-channel
        // settings across updates and importance changes are ignored.
        // A new id starts from the declared IMPORTANCE_HIGH again.
        const val CHANNEL_INCOMING = "cairn_incoming_calls_v2"
        private const val CHANNEL_INCOMING_LEGACY = "cairn_calls"
        const val CHANNEL_ONGOING = "cairn_ongoing_call"
        private const val NOTIFICATION_ID = 4201
        private const val REQUEST_CONTENT = 1
        private const val REQUEST_ANSWER = 2
        private const val REQUEST_DECLINE = 3
        private const val REQUEST_END = 4

        /** Dismiss the call notification from outside the service (e.g. UI finished). */
        fun cancelNotification(context: Context) {
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
        }
    }
}
