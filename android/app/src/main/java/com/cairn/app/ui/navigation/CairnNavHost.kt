package com.cairn.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.screens.appearance.AppearanceScreen
import com.cairn.app.ui.screens.archive.ArchiveExplorerScreen
import com.cairn.app.ui.screens.backup.BackupScreen
import com.cairn.app.ui.screens.calldetail.CallDetailScreen
import com.cairn.app.ui.screens.contactdetail.ContactDetailScreen
import com.cairn.app.ui.screens.contacts.ContactsScreen
import com.cairn.app.ui.screens.dashboard.DashboardScreen
import com.cairn.app.ui.screens.dbhealth.DatabaseHealthScreen
import com.cairn.app.ui.screens.favorites.FavoritesScreen
import com.cairn.app.ui.screens.home.HomeScreen
import com.cairn.app.ui.screens.lock.LockScreen
import com.cairn.app.ui.screens.onboarding.OnboardingScreen
import com.cairn.app.ui.screens.permissions.PermissionsScreen
import com.cairn.app.ui.screens.search.SearchScreen
import com.cairn.app.ui.screens.security.SecurityScreen
import com.cairn.app.ui.screens.settings.SettingsScreen
import com.cairn.app.ui.screens.splash.SplashScreen
import com.cairn.app.ui.screens.tags.TagsScreen
import com.cairn.app.ui.screens.timeline.TimelineScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val PERMISSIONS = "permissions"
    const val PERMISSIONS_SETTINGS = "permissions_settings"
    const val LOCK = "lock"
    const val HOME = "home"
    const val SEARCH = "search"
    const val CONTACTS = "contacts"
    const val CONTACT_DETAIL = "contact/{contactId}"
    const val TIMELINE = "timeline"
    const val CALL_DETAIL = "call/{callId}"
    const val DASHBOARD = "dashboard"
    const val FAVORITES = "favorites"
    const val TAGS = "tags"
    const val ARCHIVE = "archive"
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val SECURITY = "security"
    const val APPEARANCE = "appearance"
    const val DB_HEALTH = "db_health"

    fun contactDetail(id: Long) = "contact/$id"
    fun callDetail(id: Long) = "call/$id"
}

/**
 * Routes where auto-lock must never interrupt: the lock screen itself, the
 * first-run flow, and the system permission dialog (which backgrounds the
 * activity while it's up, exactly like the biometric prompt's device-PIN
 * fallback does from LOCK).
 */
private val AUTO_LOCK_EXEMPT_ROUTES = setOf(
    Routes.SPLASH,
    Routes.ONBOARDING,
    Routes.PERMISSIONS,
    Routes.PERMISSIONS_SETTINGS,
    Routes.LOCK
)

@HiltViewModel
class CairnNavViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setOnboardingDone() {
        viewModelScope.launch { preferencesRepository.setOnboardingDone(true) }
    }
}

private fun NavHostController.navigateSingleTop(route: String) {
    navigate(route) { launchSingleTop = true }
}

@Composable
fun CairnNavHost(
    navController: NavHostController = rememberNavController(),
    viewModel: CairnNavViewModel = hiltViewModel()
) {
    // Null until DataStore emits, so splash routing never guesses from defaults.
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = null)
    var splashFinished by remember { mutableStateOf(false) }

    // Splash routing: first run -> onboarding; returning user with the lock
    // on -> lock screen; otherwise straight home.
    LaunchedEffect(splashFinished, preferences) {
        val prefs = preferences ?: return@LaunchedEffect
        if (!splashFinished) return@LaunchedEffect
        if (navController.currentDestination?.route != Routes.SPLASH) return@LaunchedEffect
        val destination = when {
            !prefs.onboardingDone -> Routes.ONBOARDING
            prefs.lockEnabled -> Routes.LOCK
            else -> Routes.HOME
        }
        navController.navigate(destination) {
            popUpTo(Routes.SPLASH) { inclusive = true }
            launchSingleTop = true
        }
    }

    // Auto-lock: remember when the app leaves the foreground; on return, if
    // the configured timeout has elapsed, go to the lock screen. A timeout
    // of 0 minutes means "immediately" (any backgrounding locks). Locking
    // clears the stack back to HOME with LOCK on top, and the lock screen
    // swallows Back (see LockScreen), so archive content is never reachable
    // without unlocking.
    val latestPreferences by rememberUpdatedState(preferences)
    val lifecycleOwner = LocalLifecycleOwner.current
    var backgroundedAt by remember { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner, navController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    backgroundedAt = System.currentTimeMillis()
                }
                Lifecycle.Event.ON_START -> {
                    val prefs = latestPreferences
                    val since = backgroundedAt
                    backgroundedAt = 0L
                    val currentRoute = navController.currentDestination?.route
                    if (prefs != null &&
                        since != 0L &&
                        prefs.onboardingDone &&
                        prefs.lockEnabled &&
                        currentRoute != null &&
                        currentRoute !in AUTO_LOCK_EXEMPT_ROUTES &&
                        System.currentTimeMillis() - since >=
                        prefs.autoLockMinutes * 60_000L
                    ) {
                        // Clear everything above HOME so the lock screen sits
                        // directly on it; unlocking then pops LOCK and reuses
                        // HOME (singleTop), leaving a clean [HOME] stack.
                        navController.navigate(Routes.LOCK) {
                            popUpTo(Routes.HOME) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    NavHost(navController = navController, startDestination = Routes.SPLASH) {

        composable(Routes.SPLASH) {
            SplashScreen(onFinished = { splashFinished = true })
        }

        composable(Routes.ONBOARDING) {
            OnboardingScreen(onDone = {
                viewModel.setOnboardingDone()
                navController.navigate(Routes.PERMISSIONS) {
                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                    launchSingleTop = true
                }
            })
        }

        // First-run permissions: proceed to HOME, clearing the entry flow.
        composable(Routes.PERMISSIONS) {
            PermissionsScreen(onGranted = {
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.PERMISSIONS) { inclusive = true }
                    launchSingleTop = true
                }
            })
        }

        // Permissions re-entry from Settings: just come back.
        composable(Routes.PERMISSIONS_SETTINGS) {
            PermissionsScreen(onGranted = { navController.popBackStack() })
        }

        composable(Routes.LOCK) {
            LockScreen(onUnlocked = {
                // Pop LOCK (inclusive) and land on HOME. Cold start stack is
                // [LOCK] -> [HOME]; auto-lock stack is [HOME, LOCK] -> [HOME]
                // via singleTop reuse.
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.LOCK) { inclusive = true }
                    launchSingleTop = true
                }
            })
        }

        composable(Routes.HOME) {
            HomeScreen(
                onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                onOpenContacts = { navController.navigateSingleTop(Routes.CONTACTS) },
                onOpenTimeline = { navController.navigateSingleTop(Routes.TIMELINE) },
                onOpenDashboard = { navController.navigateSingleTop(Routes.DASHBOARD) },
                onOpenFavorites = { navController.navigateSingleTop(Routes.FAVORITES) },
                onOpenBackup = { navController.navigateSingleTop(Routes.BACKUP) },
                onOpenSettings = { navController.navigateSingleTop(Routes.SETTINGS) },
                onOpenTags = { navController.navigateSingleTop(Routes.TAGS) },
                onOpenArchive = { navController.navigateSingleTop(Routes.ARCHIVE) },
                onOpenContact = { id ->
                    navController.navigateSingleTop(Routes.contactDetail(id))
                },
                onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenBackup = { navController.navigateSingleTop(Routes.BACKUP) },
                onOpenSecurity = { navController.navigateSingleTop(Routes.SECURITY) },
                onOpenAppearance = { navController.navigateSingleTop(Routes.APPEARANCE) },
                onOpenDbHealth = { navController.navigateSingleTop(Routes.DB_HEALTH) },
                onOpenTags = { navController.navigateSingleTop(Routes.TAGS) },
                onOpenArchive = { navController.navigateSingleTop(Routes.ARCHIVE) },
                onOpenPermissions = {
                    navController.navigateSingleTop(Routes.PERMISSIONS_SETTINGS)
                }
            )
        }

        composable(Routes.SEARCH) {
            SearchScreen(
                onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                onOpenContact = { id ->
                    navController.navigateSingleTop(Routes.contactDetail(id))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.CONTACTS) {
            ContactsScreen(
                onOpenContact = { id ->
                    navController.navigateSingleTop(Routes.contactDetail(id))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            Routes.CONTACT_DETAIL,
            arguments = listOf(navArgument("contactId") { type = NavType.LongType })
        ) { backStackEntry ->
            val contactId = backStackEntry.arguments?.getLong("contactId") ?: 0L
            ContactDetailScreen(
                contactId = contactId,
                onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.TIMELINE) {
            TimelineScreen(
                onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            Routes.CALL_DETAIL,
            arguments = listOf(navArgument("callId") { type = NavType.LongType })
        ) { backStackEntry ->
            val callId = backStackEntry.arguments?.getLong("callId") ?: 0L
            CallDetailScreen(callId = callId, onBack = { navController.popBackStack() })
        }

        composable(Routes.DASHBOARD) {
            DashboardScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.FAVORITES) {
            FavoritesScreen(
                onOpenContact = { id ->
                    navController.navigateSingleTop(Routes.contactDetail(id))
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.TAGS) {
            TagsScreen(
                onBack = { navController.popBackStack() },
                onOpenContact = { id ->
                    navController.navigateSingleTop(Routes.contactDetail(id))
                }
            )
        }
        composable(Routes.ARCHIVE) {
            ArchiveExplorerScreen(
                onBack = { navController.popBackStack() },
                onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) }
            )
        }
        composable(Routes.BACKUP) { BackupScreen(onBack = { navController.popBackStack() }) }
        composable(Routes.SECURITY) { SecurityScreen(onBack = { navController.popBackStack() }) }
        composable(Routes.APPEARANCE) {
            AppearanceScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.DB_HEALTH) {
            DatabaseHealthScreen(onBack = { navController.popBackStack() })
        }
    }
}
