package com.cairn.app.telephony

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.navigation.Routes
import com.cairn.app.ui.theme.CairnTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Full-screen in-call UI, launched by [CairnInCallService] (and by the
 * ringing notification's full-screen intent).
 *
 * Deliberately NOT FLAG_SECURE (unlike MainActivity): this screen must be
 * visible over the lock screen and in recents while a call is live. It shows
 * only the current caller's name/number, never archive content.
 */
@AndroidEntryPoint
class InCallActivity : ComponentActivity() {

    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var contactRepository: ContactRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
