package com.cairn.app.telephony

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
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
 * phone app. Owns bringing the in-call UI forward and the ringing
 * notification (full-screen intent, so incoming calls show over the lock
 * screen / when the app is backgrounded). Call state itself lives in
 * [CallManager]; this class never holds UI state.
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

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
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
        // Outgoing/dialing and ringing calls both get the UI immediately;
        // as the default dialer we are exempt from background-launch limits.
        launchInCallUi(call)
        syncUiAndNotification()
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
        stopFlash()
        // No notification cancel here: a different (active) call may own
        // the notification; syncUiAndNotification reconciles it.
        return true
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        launchedFor.remove(call)
        CallManager.onCallRemoved(call)
        syncUiAndNotification()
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
        when {
            primary == null || primary.isDisconnected -> cancelCallNotification()
            primary.isRinging -> {
                if (rejectIfBlocked(primary.call)) {
                    launchedFor.remove(primary.call)
                    CallManager.onCallRemoved(primary.call)
                    syncUiAndNotification()
                    return
                }
                // A call can arrive in STATE_NEW and only later ring.
                if (primary.call !in launchedFor) launchInCallUi(primary.call)
                showCallNotification(primary, ringing = true)
            }
            else -> showCallNotification(primary, ringing = false)
        }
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

    private fun showCallNotification(primary: CallManager.CallSnapshot, ringing: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            // Without the permission the direct activity launch above is our
            // only surface — which, as default dialer, still works.
            return
        }
        val title = primary.displayName ?: primary.number ?: "Unknown caller"
        val text = when {
            ringing -> "Incoming call"
            primary.isOnHold -> "Call on hold"
            primary.isDialing -> "Calling…"
            else -> "Call in progress"
        }
        val contentIntent = PendingIntent.getActivity(
            this, REQUEST_CONTENT,
            Intent(this, InCallActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_MAX)
        if (ringing) {
            // Full-screen intent: the sanctioned way to surface a ringing
            // call over the lock screen. USE_FULL_SCREEN_INTENT is granted
            // to the default dialer.
            builder.setFullScreenIntent(contentIntent, true)
            builder.addAction(
                R.drawable.ic_stat_call, "Answer",
                actionIntent(CallActionReceiver.ACTION_ANSWER, REQUEST_ANSWER)
            )
            builder.addAction(
                R.drawable.ic_stat_call, "Decline",
                actionIntent(CallActionReceiver.ACTION_DECLINE, REQUEST_DECLINE)
            )
        } else {
            builder.addAction(
                R.drawable.ic_stat_call, "End call",
                actionIntent(CallActionReceiver.ACTION_END, REQUEST_END)
            )
        }
        runCatching {
            notificationManager().notify(NOTIFICATION_ID, builder.build())
        }
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this, requestCode,
            Intent(this, CallActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun cancelCallNotification() {
        runCatching { notificationManager().cancel(NOTIFICATION_ID) }
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_CALLS,
            getString(R.string.call_notification_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming and ongoing Cairn calls"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            // Telecom owns ringtone/vibration for calls; the channel must
            // not double-ring.
            setSound(null, null)
            enableVibration(false)
        }
        runCatching { notificationManager().createNotificationChannel(channel) }
    }

    companion object {
        const val CHANNEL_CALLS = "cairn_calls"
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
