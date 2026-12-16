package com.cairn.app.telephony

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.telecom.CallAudioState
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.navigation.Routes
import com.cairn.app.ui.theme.CairnTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Full-screen in-call UI, launched by [CairnInCallService] (and by the
 * ringing notification's full-screen intent / banner tap).
 *
 * Deliberately NOT FLAG_SECURE (unlike MainActivity): this screen must be
 * visible over the lock screen and in recents while a call is live. It shows
 * only the current caller's name/number, never archive content.
 *
 * Proximity: while a call is dialing/active on the earpiece, a
 * PROXIMITY_SCREEN_OFF_WAKE_LOCK blanks the screen at the ear and wakes it
 * when the phone moves away — standard dialer behaviour, missing before
 * v1.4.2. On loudspeaker/Bluetooth/headset the lock is released and the
 * screen stays on. FLAG_KEEP_SCREEN_ON is only held when the proximity
 * lock is not, so the two never fight.
 */
@AndroidEntryPoint
class InCallActivity : ComponentActivity() {

    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var contactRepository: ContactRepository

    private var proximityLock: PowerManager.WakeLock? = null
    private var proximityChecked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        observeCallForProximity()
        setContent {
            val prefs by preferences.preferences.collectAsState(initial = CairnPreferences())
            val darkTheme = when (prefs.themeMode) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                else -> true // "dark" (darkTheme flag kept in sync by prefs)
            }
            CairnTheme(
                darkTheme = darkTheme,
                dynamicColor = prefs.dynamicColor,
                accentColor = Color(prefs.accentColorArgb),
                avatarStyle = prefs.avatarStyle,
                customAvatarPath = prefs.customAvatarPath
            ) {
                InCallScreen(
                    contactRepository = contactRepository,
                    prefs = prefs,
                    onFinished = { finish() },
                    onAddCall = { openDialer() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        CallManager.setInCallUiForeground(true)
    }

    override fun onStop() {
        // Note: proximity blanking also stops the activity. That is safe:
        // the proximity lock is only held for dialing/active earpiece
        // calls, whose notification is quiet regardless of UI visibility,
        // and the lock itself is managed from the call/audio flows, not
        // from the activity lifecycle, so it is not released here.
        CallManager.setInCallUiForeground(false)
        super.onStop()
    }

    override fun onDestroy() {
        releaseProximityLock()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showOverLockScreen()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        // FLAG_KEEP_SCREEN_ON is managed by updateProximity(): held while
        // a call is live and the proximity lock is not, cleared while the
        // proximity lock is held so it can blank the screen at the ear.
    }

    /**
     * Follow call state + audio route for the activity's whole lifetime
     * (not lifecycle-gated: collection must continue while the proximity
     * lock has the screen off, so a route change to loudspeaker or the
     * call ending releases the lock and wakes the screen).
     */
    private fun observeCallForProximity() {
        lifecycleScope.launch {
            combine(CallManager.calls, CallManager.audioState) { calls, audio ->
                val primary = calls.firstOrNull { !it.isDisconnected }
                Triple(
                    primary?.isDialing == true,
                    primary?.isActive == true,
                    audio?.route ?: CallAudioState.ROUTE_EARPIECE
                ) to (primary != null)
            }.collect { (state, hasLiveCall) ->
                val (dialing, active, route) = state
                updateProximity(
                    hold = CallScreenLogic.shouldHoldProximityLock(dialing, active, route),
                    hasLiveCall = hasLiveCall
                )
            }
        }
    }

    private fun updateProximity(hold: Boolean, hasLiveCall: Boolean) {
        if (hold) {
            val lock = proximityLock ?: createProximityLock()?.also { proximityLock = it }
            if (lock != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (!lock.isHeld) runCatching { lock.acquire() }
                return
            }
            // No proximity sensor / unsupported wake lock: fall through
            // and simply keep the screen on, as before.
        }
        releaseProximityLock()
        if (hasLiveCall) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun createProximityLock(): PowerManager.WakeLock? {
        if (proximityChecked) return null
        proximityChecked = true
        val sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY) == null) return null
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return null
        if (!powerManager.isWakeLockLevelSupported(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK
            )
        ) {
            return null
        }
        return runCatching {
            powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "cairn:proximity"
            ).apply { setReferenceCounted(false) }
        }.getOrNull()
    }

    private fun releaseProximityLock() {
        val lock = proximityLock ?: return
        if (lock.isHeld) runCatching { lock.release() }
    }

    private fun openDialer() {
        runCatching {
            startActivity(
                Intent(this, com.cairn.app.MainActivity::class.java)
                    .putExtra(com.cairn.app.MainActivity.EXTRA_ROUTE, Routes.dialer())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }
}
