package com.cairn.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.navigation.CairnNavHost
import com.cairn.app.ui.theme.CairnTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// FragmentActivity (not ComponentActivity) because BiometricPrompt requires it.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferences: PreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep archive content out of the recents thumbnail and screenshots.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val prefs by preferences.preferences.collectAsState(initial = CairnPreferences())
            CairnTheme(darkTheme = prefs.darkTheme, dynamicColor = prefs.dynamicColor) {
                CairnNavHost()
            }
        }
    }
}
