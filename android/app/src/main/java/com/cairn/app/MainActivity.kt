package com.cairn.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.navigation.CairnNavHost
import com.cairn.app.ui.navigation.LockRouting
import com.cairn.app.ui.navigation.Routes
import com.cairn.app.ui.theme.CairnTheme
import com.cairn.app.widget.WidgetFavorite
import com.cairn.app.widget.WidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

// FragmentActivity (not ComponentActivity) because BiometricPrompt requires it.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var contactRepository: ContactRepository

    /** Route requested by an external intent (dialer role, widget, tel: link). */
    private var initialRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialRoute = routeFromIntent(intent)
        observeFavoritesForWidget()
        setContent {
            val prefs by preferences.preferences.collectAsState(initial = CairnPreferences())
            // Keep the launcher icon in step with the saved accent
            // (covers accents chosen before v1.4.1 and custom colours).
            LaunchedEffect(prefs.accentColorArgb) {
                LauncherIcons.sync(this@MainActivity, prefs.accentColorArgb)
            }
            LaunchedEffect(prefs.screenshotProtection) {
                if (prefs.screenshotProtection) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            val dark = when (prefs.themeMode) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                else -> true
            }
            CairnTheme(darkTheme = dark, dynamicColor = prefs.dynamicColor, accentColor = Color(prefs.accentColorArgb),
                avatarStyle = prefs.avatarStyle,
                customAvatarPath = prefs.customAvatarPath
            ) {
                CairnNavHost(initialRoute = initialRoute)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Only replace the route when the new intent actually asks for one,
        // so a plain relaunch doesn't yank the user somewhere else.
        routeFromIntent(intent)?.let { initialRoute = it }
    }

    /**
     * Keep the home-screen widget's favorite cache fresh. The widget cannot
     * open the encrypted DB, so it renders from this cache (see WidgetUpdater).
     */
    private fun observeFavoritesForWidget() {
        lifecycleScope.launch {
            try {
                contactRepository.favoriteSummaries().collect { favorites ->
                    val widgetFavorites = favorites
                        .filter { !it.primaryNumber.isNullOrBlank() }
                        .map { WidgetFavorite(it.displayName, it.primaryNumber.orEmpty()) }
                    withContext(Dispatchers.IO) {
                        WidgetUpdater.cacheFavorites(this@MainActivity, widgetFavorites)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Widget cache is best-effort; never crash the phone app for it.
            }
        }
    }

    companion object {
        /** Widget / in-call "add call" extra carrying a NavHost route string. */
        const val EXTRA_ROUTE = "extra_route"

        /**
         * Map an incoming intent to a route, or null for a normal launch.
         * EXTRA_ROUTE is allowlisted (dialer/search/home/contacts/recents)
         * so another app can't deep-link into archive/settings screens,
         * and CairnNavHost still gates every external route behind the
         * app lock when it is enabled.
         */
        fun routeFromIntent(intent: Intent?): String? {
            if (intent == null) return null
            LockRouting.sanitizeExternalRoute(intent.getStringExtra(EXTRA_ROUTE))
                ?.let { return it }
            return when (intent.action) {
                Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                    val number = intent.data?.schemeSpecificPart.orEmpty()
                    Routes.dialer(number)
                }
                // Hardware call button / headset hook: open the dialer empty.
                Intent.ACTION_CALL_BUTTON -> Routes.dialer()
                else -> null
            }
        }
    }
}
