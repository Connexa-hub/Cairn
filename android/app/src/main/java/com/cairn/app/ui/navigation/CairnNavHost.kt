package com.cairn.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    const val DIALER = "dialer?number={number}"
    const val CALL_SETTINGS = "call_settings"
    const val CONTACTS_SETTINGS = "contacts_settings"
    const val EDITOR = "editor?contactId={contactId}&number={number}"

    fun contactDetail(id: Long) = "contact/$id"
    fun callDetail(id: Long) = "call/$id"
    fun dialer(number: String = "") =
        "dialer?number=" + URLEncoder.encode(number, "UTF-8")

    /** Cairn-native editor: contactId 0 = create, number pre-fills a new contact. */
    fun editor(contactId: Long = 0L, number: String = "") =
        "editor?contactId=$contactId&number=" + URLEncoder.encode(number, "UTF-8")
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
    initialRoute: String? = null
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = null)
    var splashFinished by remember { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(splashFinished, preferences) {
        val prefs = preferences ?: return@LaunchedEffect
        if (!splashFinished) return@LaunchedEffect
        if (navController.currentDestination?.route != Routes.SPLASH) return@LaunchedEffect
        val destination = when {
            !prefs.onboardingDone -> Routes.ONBOARDING
            prefs.lockEnabled && initialRoute == null -> Routes.LOCK
            initialRoute != null -> initialRoute
            else -> Routes.TIMELINE
        }
        navController.navigate(destination) {
            popUpTo(Routes.SPLASH) { inclusive = true }
            launchSingleTop = true
        }
    }

    // External intents arriving while already running (onNewIntent).
    LaunchedEffect(initialRoute) {
        val route = initialRoute ?: return@LaunchedEffect
        val current = navController.currentDestination?.route
        if (current != null && current != Routes.SPLASH && current != route) {
            navController.navigateSingleTop(route)
        }
    }

    val latestPreferences by rememberUpdatedState(preferences)
    val lifecycleOwner = LocalLifecycleOwner.current
    var backgroundedAt by remember { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner, navController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundedAt = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> {
                    val prefs = latestPreferences
                    val since = backgroundedAt
                    backgroundedAt = 0L
                    val route = navController.currentDestination?.route
                    if (prefs != null && since != 0L && prefs.onboardingDone &&
                        prefs.lockEnabled && route != null &&
                        route !in AUTO_LOCK_EXEMPT_ROUTES &&
                        System.currentTimeMillis() - since >= prefs.autoLockMinutes * 60_000L
                    ) {
                        navController.navigate(Routes.LOCK) {
                            popUpTo(Routes.TIMELINE) { inclusive = false }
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            AnimatedVisibility(
                visible = currentRoute in MAIN_ROUTES,
                enter = slideInVertically(tween(320)) { it } + fadeIn(tween(320)),
                exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(240))
            ) {
                FloatingPillNav(
                    currentRoute = currentRoute,
                    onHome = { navController.navigateTab(Routes.HOME) },
                    onContacts = { navController.navigateTab(Routes.CONTACTS) },
                    onDialer = {
                        // On Recents the center button pulls the dialpad sheet
                        // up over the list; elsewhere it opens the dialer.
                        if (currentRoute == Routes.TIMELINE) {
                            recentsDialpadVisible = true
                        } else {
                            navController.navigateSingleTop(Routes.dialer())
                        }
                    },
                    onRecents = { navController.navigateTab(Routes.TIMELINE) }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.SPLASH,
            modifier = Modifier.padding(bottom = if (currentRoute in MAIN_ROUTES) padding.calculateBottomPadding() else 0.dp),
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
                PermissionsScreen(onGranted = {
                    navController.navigate(Routes.TIMELINE) {
                        popUpTo(Routes.PERMISSIONS) { inclusive = true }
                        launchSingleTop = true
                    }
                })
            }

            composable(Routes.PERMISSIONS_SETTINGS) {
                PermissionsScreen(onGranted = { navController.popBackStack() })
            }

            composable(Routes.LOCK) {
                LockScreen(onUnlocked = {
                    navController.navigate(Routes.TIMELINE) {
                        popUpTo(Routes.LOCK) { inclusive = true }
                        launchSingleTop = true
                    }
                })
            }

            composable(Routes.HOME) {
                HomeScreen(
                    onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                    onOpenContacts = { navController.navigateTab(Routes.CONTACTS) },
                    onOpenTimeline = { navController.navigateTab(Routes.TIMELINE) },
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

            composable(Routes.TIMELINE) {
                TimelineScreen(
                    onOpenCall = { id -> navController.navigateSingleTop(Routes.callDetail(id)) },
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) },
                    onOpenSearch = { navController.navigateSingleTop(Routes.SEARCH) },
                    onOpenSettings = { navController.navigateSingleTop(Routes.CALL_SETTINGS) },
                    onOpenHome = { navController.navigateTab(Routes.HOME) },
                    onAddContact = { number ->
                        navController.navigateSingleTop(Routes.editor(number = number))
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
                    onOpenContact = { id -> navController.navigateSingleTop(Routes.contactDetail(id)) }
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
            composable(Routes.SECURITY) { SecurityScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.APPEARANCE) { AppearanceScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.DB_HEALTH) { DatabaseHealthScreen(onBack = { navController.popBackStack() }) }
        }
    }
}

/**
 * Floating pill bottom navigation, v1.2: Recents | Contacts dominate like
 * the stock dialer, with a raised green dialpad in the center (pull-up
 * sheet on Recents, dialer elsewhere) and a compact Home entry so the
 * Cairn greeting/dashboard stay one tap away. Stats live on Home.
 */
@Composable
private fun FloatingPillNav(
    currentRoute: String?,
    onHome: () -> Unit,
    onContacts: () -> Unit,
    onDialer: () -> Unit,
    onRecents: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Compact Home entry (icon only).
                val homeInteraction = remember { MutableInteractionSource() }
                val homeSelected = currentRoute == Routes.HOME
                Surface(
                    color = if (homeSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                        .pressScale(homeInteraction)
                        .clickable(
                            interactionSource = homeInteraction,
                            indication = null, onClick = onHome
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Home, contentDescription = "Home",
                            tint = if (homeSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                NavPillItem(
                    Icons.Filled.History, "Recents",
                    currentRoute == Routes.TIMELINE, onRecents
                )
                // Center dialpad — big green circle, slightly raised.
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                    shadowElevation = 10.dp,
                    modifier = Modifier.size(62.dp).offset(y = (-10).dp)
                        .pressScale(interaction)
                        .clickable(interactionSource = interaction, indication = null, onClick = onDialer)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Dialpad, contentDescription = "Dialpad",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                NavPillItem(
                    Icons.Filled.People, "Contacts",
                    currentRoute == Routes.CONTACTS, onContacts
                )
                // Balance the Home icon so Recents/Contacts stay centered.
                Spacer(Modifier.size(48.dp))
            }
        }
    }
}

@Composable
private fun NavPillItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceVariant, label = "navPillBg"
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant, label = "navPillFg"
    )
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(CircleShape).background(bg)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(23.dp))
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium)
    }
}
