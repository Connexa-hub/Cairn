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
    private var initialRouteNonce by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialRoute = routeFromIntent(intent)
        observeFavoritesForWidget()
        setContent {
            val prefs by preferences.preferences.collectAsState(initial = CairnPreferences())
            // Keep the launcher icon in step with the saved accent
            // (covers accents chosen before v1.4.1 and custom colours).
            LaunchedEffect(prefs.accentColorArgb, prefs.showPhoneIcon) {
                LauncherIcons.sync(
                    this@MainActivity, prefs.accentColorArgb, prefs.showPhoneIcon
                )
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
                CairnNavHost(initialRoute = initialRoute, initialRouteNonce = initialRouteNonce)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Only replace the route when the new intent actually asks for one,
        // so a plain relaunch doesn't yank the user somewhere else.
        routeFromIntent(intent)?.let {
            initialRoute = it
            initialRouteNonce++
        }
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
            // Separate "Phone" launcher entry (activity-alias): opens
            // Recents with the dialpad up, like a stock phone app. The
            // Cairn entry keeps the user's chosen start route.
            val component = intent.component?.className.orEmpty()
            if (component.contains(".PhoneActivity")) {
                return Routes.timeline(dialpad = true)
            }
            return when (intent.action) {
                Intent.ACTION_DIAL -> {
                    val number = intent.data?.schemeSpecificPart.orEmpty()
                    Routes.dialer(number)
                }
                Intent.ACTION_VIEW -> {
                    val data = intent.data
                    when {
                        // System missed-call notification / call-log
                        // VIEW intent: land on Recents, Missed tab.
                        isCallLogIntent(intent) ->
                            Routes.timeline(missed = true)
                        data?.scheme == "tel" ->
                            Routes.dialer(data.schemeSpecificPart.orEmpty())
                        else -> null
                    }
                }
                // Hardware call button / headset hook: Phone surface.
                Intent.ACTION_CALL_BUTTON -> Routes.timeline(dialpad = true)
                else -> null
            }
        }

        /**
         * Does this intent ask for the call log? The system missed-call
         * notification fires ACTION_VIEW on the call-log URI / calls
         * MIME type; Cairn handles it in the manifest so it is listed
         * (and, as default phone app, chosen) instead of a contacts
         * chooser that never listed Cairn.
         */
        fun isCallLogIntent(intent: Intent): Boolean {
            val type = intent.type.orEmpty()
            if (type == "vnd.android.cursor.dir/calls" ||
                type == "vnd.android.cursor.item/calls"
            ) {
                return true
            }
            val data = intent.data ?: return false
            return data.scheme == "content" &&
                (data.host == "call_log" ||
                    data.path.orEmpty().contains("call_log") ||
                    data.path.orEmpty().endsWith("/calls"))
        }
    }
}
