package com.cairn.app.telephony

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cairn.app.R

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

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        CallManager.onCallsChanged = { syncUiAndNotification() }
        CallManager.attachService(this)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.onCallAdded(call)
        // Outgoing/dialing and ringing calls both get the UI immediately;
        // as the default dialer we are exempt from background-launch limits.
        launchInCallUi(call)
        syncUiAndNotification()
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
        CallManager.onCallsChanged = null
        CallManager.detachService(this)
        cancelCallNotification()
        super.onDestroy()
    }

    private fun syncUiAndNotification() {
        val primary = CallManager.primary()
        when {
            primary == null || primary.isDisconnected -> cancelCallNotification()
            primary.isRinging -> {
                // A call can arrive in STATE_NEW and only later ring.
                if (primary.call !in launchedFor) launchInCallUi(primary.call)
                showCallNotification(primary, ringing = true)
            }
            else -> showCallNotification(primary, ringing = false)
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
