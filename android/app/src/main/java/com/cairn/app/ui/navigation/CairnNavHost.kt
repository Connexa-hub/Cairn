package com.cairn.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.*
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.security.BiometricAuthManager
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.screens.appearance.AppearanceScreen
import com.cairn.app.ui.screens.archive.ArchiveExplorerScreen
import com.cairn.app.ui.screens.backup.BackupScreen
import com.cairn.app.ui.screens.calldetail.CallDetailScreen
import com.cairn.app.ui.screens.contactdetail.ContactDetailScreen
import com.cairn.app.ui.screens.contacts.ContactsScreen
import com.cairn.app.ui.screens.dashboard.DashboardScreen
import com.cairn.app.ui.screens.dbhealth.DatabaseHealthScreen
import com.cairn.app.ui.screens.dialer.DialerScreen
import com.cairn.app.ui.screens.favorites.FavoritesScreen
import com.cairn.app.ui.screens.home.HomeScreen
import com.cairn.app.ui.screens.lock.LockScreen
import com.cairn.app.ui.screens.onboarding.OnboardingScreen
import com.cairn.app.ui.screens.permissions.PermissionsScreen
import com.cairn.app.ui.screens.search.SearchScreen
import com.cairn.app.ui.screens.security.SecurityScreen
import com.cairn.app.ui.screens.editor.ContactEditorScreen
import com.cairn.app.ui.screens.settings.CallSettingsScreen
import com.cairn.app.ui.screens.settings.ContactsSettingsScreen
import com.cairn.app.ui.screens.settings.SettingsScreen
import com.cairn.app.ui.screens.splash.SplashScreen
import com.cairn.app.ui.screens.tags.TagsScreen
import com.cairn.app.ui.screens.timeline.TimelineScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.net.URLEncoder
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
    const val TIMELINE = "timeline?dialpad={dialpad}&missed={missed}"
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
    const val DIALER = "dialer?number={number}"
    const val CALL_SETTINGS = "call_settings"
    const val CONTACTS_SETTINGS = "contacts_settings"
    const val EDITOR = "editor?contactId={contactId}&number={number}"

    /** Recents, optionally with dialpad up (Phone entry) or Missed tab. */
    fun timeline(dialpad: Boolean = false, missed: Boolean = false) =
        "timeline?dialpad=$dialpad&missed=$missed"

    fun contactDetail(id: Long) = "contact/$id"
    fun callDetail(id: Long) = "call/$id"
    fun dialer(number: String = "") =
        "dialer?number=" + URLEncoder.encode(number, "UTF-8")

    /** Cairn-native editor: contactId 0 = create, number pre-fills a new contact. */
    fun editor(contactId: Long = 0L, number: String = "") =
        "editor?contactId=$contactId&number=" + URLEncoder.encode(number, "UTF-8")

    /**
     * Map the persisted "Open Cairn to" preference
     * (recents | contacts | home | dialpad) to a navigable route.
     * Unknown/legacy values fall back to Recents. Pure, so it is unit-tested.
     */
    fun startDestination(startRoute: String): String = when (startRoute) {
        "contacts" -> CONTACTS
        "home" -> HOME
        "dialpad" -> dialer()
        else -> timeline() // "recents" and anything unrecognised
    }
}

private val AUTO_LOCK_EXEMPT_ROUTES = setOf(
    Routes.SPLASH, Routes.ONBOARDING, Routes.PERMISSIONS,
    Routes.PERMISSIONS_SETTINGS, Routes.LOCK
)

/** Top-level tabs that show the floating pill navigation. */
private val MAIN_ROUTES = setOf(
    Routes.HOME, Routes.CONTACTS, Routes.TIMELINE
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

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun CairnNavHost(
    navController: NavHostController = rememberNavController(),
    viewModel: CairnNavViewModel = hiltViewModel(),
    /** Route requested by an external intent (dialer/widget), if any. */
    initialRoute: String? = null,
    /** Bumps on every external intent so repeat taps re-navigate. */
    initialRouteNonce: Int = 0
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = null)
    var splashFinished by remember { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // The lock gates the session, not the entry path (v1.4.0): external
    // routes are allowlisted, a cold start with the lock on always lands
    // on LOCK first, and a warm intent arriving while locked is stashed
    // in pendingRoute and honoured only after unlock.
    val externalRoute = remember(initialRoute) {
        LockRouting.sanitizeExternalRoute(initialRoute)
    }
    var pendingRoute by rememberSaveable { mutableStateOf<String?>(null) }
    var handledExternalRoute by rememberSaveable { mutableStateOf<String?>(null) }
    val externalRouteKey = externalRoute?.let { "$it#$initialRouteNonce" }
    // True when LOCK was pushed over an existing stack (auto-lock / Lock
    // now): unlocking pops back to where the user was instead of
    // navigating to the start route.
    var lockReturnsToPrevious by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(splashFinished, preferences) {
        val prefs = preferences ?: return@LaunchedEffect
        if (!splashFinished) return@LaunchedEffect
        if (navController.currentDestination?.route != Routes.SPLASH) return@LaunchedEffect
        val destination = LockRouting.coldStartDestination(
            onboardingDone = prefs.onboardingDone,
            lockEnabled = prefs.lockEnabled,
            externalRoute = externalRoute,
            startRoute = prefs.startRoute
        )
        if (destination == Routes.LOCK) {
            pendingRoute = externalRoute
            lockReturnsToPrevious = false
        }
        handledExternalRoute = externalRouteKey
        navController.navigate(destination) {
            popUpTo(Routes.SPLASH) { inclusive = true }
            launchSingleTop = true
        }
    }

    // External intents arriving while already running (onNewIntent).
    LaunchedEffect(externalRouteKey, currentRoute, preferences) {
        val route = externalRoute ?: return@LaunchedEffect
        if (externalRouteKey == handledExternalRoute) return@LaunchedEffect
        val current = currentRoute ?: return@LaunchedEffect
        if (current == Routes.SPLASH) return@LaunchedEffect // cold start handles it
        val prefs = preferences ?: return@LaunchedEffect
        handledExternalRoute = externalRouteKey
        when {
            // Locked (or still in first-run): stash, never navigate past
            // the gate. Honoured after unlock / after first run.
            LockRouting.shouldStashWarmIntent(current, prefs.lockEnabled) ||
                current == Routes.ONBOARDING || current == Routes.PERMISSIONS ->
                pendingRoute = route
            else -> navController.navigateSingleTop(route)
        }
    }

    val latestPreferences by rememberUpdatedState(preferences)
    val lifecycleOwner = LocalLifecycleOwner.current
    // elapsedRealtime (immune to clock changes), persisted across process
    // death / configuration change via rememberSaveable.
    var backgroundedAt by rememberSaveable { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner, navController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // The biometric prompt pauses the activity on some
                    // OEMs; that pause must not start the auto-lock clock.
                    if (!BiometricAuthManager.promptShowing) {
                        backgroundedAt = SystemClock.elapsedRealtime()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val prefs = latestPreferences
                    val since = backgroundedAt
                    backgroundedAt = 0L
                    if (BiometricAuthManager.promptShowing) {
                        // Returning from our own prompt: never auto-lock.
                        return@LifecycleEventObserver
                    }
                    val route = navController.currentDestination?.route
                    if (prefs != null && LockRouting.shouldAutoLock(
                            onboardingDone = prefs.onboardingDone,
                            lockEnabled = prefs.lockEnabled,
                            currentRoute = route,
                            exemptRoutes = AUTO_LOCK_EXEMPT_ROUTES,
                            backgroundedAtElapsed = since,
                            nowElapsed = SystemClock.elapsedRealtime(),
                            autoLockMinutes = prefs.autoLockMinutes
                        )
                    ) {
                        lockReturnsToPrevious = true
                        navController.navigate(Routes.LOCK) {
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

    var recentsDialpadVisible by remember { mutableStateOf(false) }

    // No Scaffold here: a Scaffold bottomBar reserved a full-width strip
    // (and its insets) under every screen. Instead the NavHost fills the
    // window and the compact pill + circular action float over it, like
    // the stock dialer. Nothing here consumes status-bar insets, so each
    // screen's own Scaffold/statusBarsPadding applies exactly once; main
    // screens add their own bottom content padding to clear the overlay.
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
            navController = navController,
            startDestination = Routes.SPLASH,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                slideInHorizontally(tween(300)) { it / 4 } + fadeIn(tween(300)) +
                    scaleIn(tween(300), initialScale = 0.98f)
            },
            exitTransition = { fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.99f) },
            popEnterTransition = {
                slideInHorizontally(tween(300)) { -it / 4 } + fadeIn(tween(300))
            },
            popExitTransition = {
                slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(240))
            }
        ) {
            composable(Routes.SPLASH) { SplashScreen(onFinished = { splashFinished = true }) }

            composable(Routes.ONBOARDING) {
                OnboardingScreen(onDone = {
                    viewModel.setOnboardingDone()
                    navController.navigate(Routes.PERMISSIONS) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                        launchSingleTop = true
                    }
                })
            }

            composable(Routes.PERMISSIONS) {
                PermissionsScreen(firstRun = true, onGranted = {
                    // First run routes through the lock once when it is
                    // enabled, so the user sees it works before relying
                    // on it; any stashed external route waits behind it.
                    val prefs = preferences
                    if (prefs != null && prefs.lockEnabled) {
                        lockReturnsToPrevious = false
                        navController.navigate(Routes.LOCK) {
                            popUpTo(Routes.PERMISSIONS) { inclusive = true }
                            launchSingleTop = true
                        }
                    } else {
                        navController.navigate(
                            LockRouting.destinationAfterUnlock(
                                pendingRoute, prefs?.startRoute ?: "recents"
                            )
                        ) {
                            popUpTo(Routes.PERMISSIONS) { inclusive = true }
                            launchSingleTop = true
                        }
                        pendingRoute = null
                    }
                })
            }

            composable(Routes.PERMISSIONS_SETTINGS) {
                PermissionsScreen(onGranted = { navController.popBackStack() })
            }

            composable(Routes.LOCK) {
                LockScreen(onUnlocked = {
                    if (lockReturnsToPrevious && pendingRoute == null &&
                        navController.previousBackStackEntry != null
                    ) {
                        // Auto-lock / Lock now: back to where the user was.
                        lockReturnsToPrevious = false
                        navController.popBackStack()
                    } else {
                        // Cold start / first run: a stashed external route
                        // wins over the user's chosen start route.
                        val destination = LockRouting.destinationAfterUnlock(
                            pendingRoute, preferences?.startRoute ?: "recents"
                        )
                        pendingRoute = null
                        lockReturnsToPrevious = false
                        navController.navigate(destination) {
                            popUpTo(Routes.LOCK) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                })
            }

            composable(Routes.HOME) {
                HomeScreen(
                    onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                    onOpenContacts = { navController.navigateTab(Routes.CONTACTS) },
                    onOpenTimeline = { navController.navigateTab(Routes.timeline()) },
                    onOpenDashboard = { navController.navigateTab(Routes.DASHBOARD) },
                    onOpenFavorites = { navController.navigateSingleTop(Routes.FAVORITES) },
                    onOpenBackup = { navController.navigateSingleTop(Routes.BACKUP) },
                    onOpenSettings = { navController.navigateSingleTop(Routes.SETTINGS) },
                    onOpenTags = { navController.navigateSingleTop(Routes.TAGS) },
                    onOpenArchive = { navController.navigateSingleTop(Routes.ARCHIVE) },
                    onOpenDialer = { navController.navigateSingleTop(Routes.dialer()) },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) }
                )
            }

            composable(Routes.CONTACTS) {
                ContactsScreen(
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onOpenDialer = { navController.navigateSingleTop(Routes.dialer()) },
                    onOpenGroups = { navController.navigateSingleTop(Routes.TAGS) },
                    onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                    onOpenSettings = { navController.navigateSingleTop(Routes.CONTACTS_SETTINGS) },
                    onAddContact = { navController.navigateSingleTop(Routes.editor()) }
                )
            }

            composable(
                Routes.TIMELINE,
                arguments = listOf(
                    navArgument("dialpad") {
                        type = NavType.BoolType; defaultValue = false
                    },
                    navArgument("missed") {
                        type = NavType.BoolType; defaultValue = false
                    }
                )
            ) { entry ->
                TimelineScreen(
                    initialDialpad = entry.arguments?.getBoolean("dialpad") ?: false,
                    initialMissed = entry.arguments?.getBoolean("missed") ?: false,
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                    onOpenSettings = { navController.navigateSingleTop(Routes.CALL_SETTINGS) },
                    onOpenHome = { navController.navigateTab(Routes.HOME) },
                    onOpenArchive = { navController.navigateSingleTop(Routes.ARCHIVE) },
                    onAddContact = { number ->
                        navController.navigateSingleTop(Routes.editor(number = number))
                    },
                    onAddToExistingContact = { contactId, number ->
                        navController.navigateSingleTop(
                            Routes.editor(contactId = contactId, number = number)
                        )
                    },
                    dialpadVisible = recentsDialpadVisible,
                    onDialpadVisibleChange = { recentsDialpadVisible = it }
                )
            }

            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    onBack = { navController.popBackStack() },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onOpenSettings = { navController.navigateSingleTop(Routes.SETTINGS) }
                )
            }

            composable(
                Routes.DIALER,
                arguments = listOf(navArgument("number") {
                    type = NavType.StringType; nullable = true; defaultValue = ""
                }),
                enterTransition = {
                    slideInVertically(tween(340)) { it / 3 } + fadeIn(tween(340))
                },
                popExitTransition = {
                    slideOutVertically(tween(260)) { it / 3 } + fadeOut(tween(260))
                }
            ) { entry ->
                DialerScreen(
                    initialNumber = entry.arguments?.getString("number").orEmpty(),
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onBack = { navController.popBackStack() },
                    onAddContact = { number ->
                        navController.navigateSingleTop(Routes.editor(number = number))
                    }
                )
            }

            composable(Routes.CALL_SETTINGS) {
                CallSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAppearance = { navController.navigateSingleTop(Routes.APPEARANCE) },
                    onOpenSecurity = { navController.navigateSingleTop(Routes.SECURITY) },
                    onOpenBackup = { navController.navigateSingleTop(Routes.BACKUP) }
                )
            }

            composable(Routes.CONTACTS_SETTINGS) {
                ContactsSettingsScreen(onBack = { navController.popBackStack() })
            }

            composable(
                Routes.EDITOR,
                arguments = listOf(
                    navArgument("contactId") {
                        type = NavType.LongType; defaultValue = 0L
                    },
                    navArgument("number") {
                        type = NavType.StringType; nullable = true; defaultValue = ""
                    }
                )
            ) {
                ContactEditorScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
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
                    onOpenPermissions = { navController.navigateSingleTop(Routes.PERMISSIONS_SETTINGS) },
                    onOpenCallSettings = { navController.navigateSingleTop(Routes.CALL_SETTINGS) },
                    onOpenContactsSettings = { navController.navigateSingleTop(Routes.CONTACTS_SETTINGS) }
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                Routes.CONTACT_DETAIL,
                arguments = listOf(navArgument("contactId") { type = NavType.LongType })
            ) { entry ->
                val contactId = entry.arguments?.getLong("contactId") ?: 0L
                ContactDetailScreen(
                    contactId = contactId,
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                    onBack = { navController.popBackStack() },
                    onEditContact = { id ->
                        navController.navigateSingleTop(Routes.editor(contactId = id))
                    }
                )
            }

            composable(
                Routes.CALL_DETAIL,
                arguments = listOf(navArgument("callId") { type = NavType.LongType })
            ) { entry ->
                val callId = entry.arguments?.getLong("callId") ?: 0L
                CallDetailScreen(
                    callId = callId,
                    onBack = { navController.popBackStack() },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onCreateContact = { number ->
                        navController.navigateSingleTop(Routes.editor(number = number))
                    },
                    onAddToExistingContact = { contactId, number ->
                        navController.navigateSingleTop(
                            Routes.editor(contactId = contactId, number = number)
                        )
                    }
                )
            }

            composable(Routes.FAVORITES) {
                FavoritesScreen(
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.TAGS) {
                TagsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) }
                )
            }
            composable(Routes.ARCHIVE) {
                ArchiveExplorerScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) }
                )
            }
            composable(Routes.BACKUP) { BackupScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.SECURITY) {
                SecurityScreen(
                    onBack = { navController.popBackStack() },
                    onLockNow = {
                        lockReturnsToPrevious = true
                        navController.navigateSingleTop(Routes.LOCK)
                    }
                )
            }
            composable(Routes.APPEARANCE) { AppearanceScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.DB_HEALTH) { DatabaseHealthScreen(onBack = { navController.popBackStack() }) }
        }

        // Floating bottom overlay, main screens only: compact
        // Recents|Contacts pill bottom-left, separate circular action
        // bottom-right (dialpad toggle on Recents, + on Contacts,
        // dialpad on Home). Drawn after the NavHost so it stays visible
        // below/over the Recents dialpad sheet.
        AnimatedVisibility(
            visible = currentRoute in MAIN_ROUTES,
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(320)),
            exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(240)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            FloatingPillNav(
                currentRoute = currentRoute,
                recentsDialpadVisible = recentsDialpadVisible,
                onRecents = {
                    if (currentRoute != Routes.TIMELINE) recentsDialpadVisible = false
                    navController.navigateTab(Routes.timeline())
                },
                onContacts = {
                    recentsDialpadVisible = false
                    navController.navigateTab(Routes.CONTACTS)
                },
                onAction = {
                    when (currentRoute) {
                        // Toggle the pull-up dialpad sheet both ways.
                        Routes.TIMELINE ->
                            recentsDialpadVisible = !recentsDialpadVisible
                        Routes.CONTACTS ->
                            navController.navigateSingleTop(Routes.editor())
                        else ->
                            navController.navigateSingleTop(Routes.dialer())
                    }
                }
            )
        }
    }
}

/**
 * Floating bottom overlay, v1.3 (stock-dialer layout): a compact
 * Recents|Contacts pill bottom-left and a separate circular action
 * bottom-right — dialpad toggle on Recents (accent-filled while the
 * sheet is open), + (add contact) on Contacts, dialpad on Home.
 * Home itself is reached from the screens, not from this pill.
 */
@Composable
private fun FloatingPillNav(
    currentRoute: String?,
    recentsDialpadVisible: Boolean,
    onRecents: () -> Unit,
    onContacts: () -> Unit,
    onAction: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            shadowElevation = 12.dp
        ) {
            Row(
                Modifier.height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavPillItem(
                    Icons.Filled.History, "Recents",
                    currentRoute == Routes.TIMELINE, onRecents
                )
                NavPillItem(
                    Icons.Filled.People, "Contacts",
                    currentRoute == Routes.CONTACTS, onContacts
                )
            }
        }
        Spacer(Modifier.weight(1f))
        val dialpadOpen = currentRoute == Routes.TIMELINE && recentsDialpadVisible
        val actionBg by animateColorAsState(
            if (dialpadOpen) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
            label = "navActionBg"
        )
        val actionInteraction = remember { MutableInteractionSource() }
        Surface(
            color = actionBg,
            shape = CircleShape,
            shadowElevation = 12.dp,
            modifier = Modifier.size(56.dp)
                .pressScale(actionInteraction)
                .clickable(
                    interactionSource = actionInteraction,
                    indication = null, onClick = onAction
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (currentRoute == Routes.CONTACTS) Icons.Filled.Add
                    else Icons.Filled.Dialpad,
                    contentDescription = when (currentRoute) {
                        Routes.CONTACTS -> "Add contact"
                        Routes.TIMELINE ->
                            if (recentsDialpadVisible) "Hide dialpad" else "Show dialpad"
                        else -> "Dialpad"
                    },
                    tint = if (dialpadOpen) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun NavPillItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    // Reference look: no filled chip behind the selected tab — the accent
    // colour on icon+label is the selection indicator, grey otherwise.
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant, label = "navPillFg"
    )
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(CircleShape)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(22.dp))
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium)
    }
}
