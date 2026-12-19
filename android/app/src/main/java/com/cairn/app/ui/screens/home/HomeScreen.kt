package com.cairn.app.ui.screens.home

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.domain.Greeting
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.worker.ArchiveSync
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.callTypeColor
import com.cairn.app.ui.components.callTypeIcon
import com.cairn.app.ui.components.callTypeLabel
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SearchPill
import com.cairn.app.ui.components.animatedCardBrush
import com.cairn.app.ui.components.cardEntrance
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cairn's front door: a phone app first, an archive second. Wordmark below
 * the status bar, one-tap search, the default-dialer pitch (until Cairn
 * *is* the phone app), big-avatar favorites, smart groups, chunky
 * color-blocked tiles and the latest activity. No phone icon beside any
 * contact/activity row: tap calls (SIM picker), long-press opens detail.
 * Bottom padding clears the NavHost overlay pill.
 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenContacts: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenDialer: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onOpenCall: (Long) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launchCall = rememberCallLauncher()

    // Default-dialer state: checked on entry, after the role request
    // returns, and on every resume (it can also flip in system settings).
    var isDefaultDialer by remember { mutableStateOf(CallActions.isDefaultDialer(context)) }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = CallActions.isDefaultDialer(context)
        // Becoming the phone app can unlock call-log access: archive now.
        if (isDefaultDialer) ArchiveSync.enqueueSyncNow(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultDialer = CallActions.isDefaultDialer(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item(key = "header") {
            Entrance(0) {
                HomeHeader(
                    profileName = rememberCairnPreferences().profileName,
                    onOpenDialer = onOpenDialer,
                    onOpenSettings = onOpenSettings
                )
            }
        }
        item(key = "search") {
            Entrance(60) {
                // Read-only pill: the whole surface is one big tap target into
                // Search (which autofocuses), so no keyboard pops up here.
                Box {
                    SearchPill(
                        query = "",
                        onQueryChange = {},
                        placeholder = "Search people, numbers, dates…"
                    )
                    Box(
                        Modifier.matchParentSize().clip(CircleShape)
                            .clickable(onClick = onOpenSearch)
                    )
                }
            }
        }
        // Banner + stats share one item so hiding the banner leaves no
        // double spacing gap in the column.
        item(key = "banner-stats") {
            Column {
                AnimatedVisibility(
                    visible = !isDefaultDialer && !bannerDismissed,
                    enter = expandVertically(tween(360)) + fadeIn(tween(360)),
                    exit = shrinkVertically(tween(280)) + fadeOut(tween(200))
                ) {
                    Column {
                        DefaultDialerBanner(
                            onMakeDefault = {
                                requestDefaultDialer(context) { intent ->
                                    roleLauncher.launch(intent)
                                }
                            },
                            onDismiss = { bannerDismissed = true }
                        )
                        Spacer(Modifier.height(22.dp))
                    }
                }
                Entrance(120) { StatsStrip(state, onOpenDashboard = onOpenDashboard) }
            }
        }

        if (!state.loaded) {
            item(key = "loading") {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (state.isEmptyArchive) {
            item(key = "empty") {
                Entrance(180) {
                    EmptyState(
                        icon = Icons.Filled.Phone,
                        title = "Your phone story starts here",
                        message = "Once Cairn can see your contacts and call log, this " +
                            "screen fills up with your people, your favorites and " +
                            "every call — archived forever, on this device.",
                        actionLabel = "Check permissions",
                        onAction = onOpenSettings
                    )
                }
            }
        } else {
            if (state.favorites.isNotEmpty()) {
                item(key = "favorites") {
                    Entrance(180) {
                        Column {
                            SectionRow("Favorites", actionLabel = "See all", onAction = onOpenFavorites)
                            Spacer(Modifier.height(14.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                items(state.favorites, key = { it.id }) { contact ->
                                    FavoriteBubble(
                                        contact = contact,
                                        onOpen = { onOpenContact(contact.id) },
                                        onCall = contact.primaryNumber?.let { number ->
                                            { launchCall(number, contact.id) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(key = "smart-groups") {
                Entrance(240) {
                    SmartGroups(
                        state = state,
                        onFrequent = onOpenContacts,
                        onRecent = onOpenTimeline,
                        onMissed = onOpenArchive,
                        onFavorites = onOpenFavorites
                    )
                }
            }
        }

        item(key = "tiles") {
            Entrance(300) {
                QuickTiles(
                    onOpenContacts = onOpenContacts,
                    onOpenTimeline = onOpenTimeline,
                    onOpenDashboard = onOpenDashboard,
                    onOpenTags = onOpenTags,
                    onOpenArchive = onOpenArchive,
                    onOpenBackup = onOpenBackup,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        if (state.loaded && !state.isEmptyArchive) {
            item(key = "recent-header") {
                SectionRow("Recent activity", actionLabel = "See all", onAction = onOpenTimeline)
            }
            if (state.recentCalls.isEmpty()) {
                item(key = "recent-empty") {
                    EmptyState(
                        icon = Icons.Filled.History,
                        title = "No calls yet",
                        message = "Make or receive a call and it will land here — " +
                            "then stay in your archive for good.",
                        actionLabel = "Open dialer",
                        onAction = onOpenDialer
                    )
                }
            } else {
                val today = LocalDate.now()
                val zone = ZoneId.systemDefault()
                var lastHeader: String? = null
                state.recentCalls.forEach { call ->
                    val header = PhoneGrouping.historyHeader(call.timestampEpoch, today, zone)
                    val showHeader = header != lastHeader
                    lastHeader = header
                    item(key = if (call.groupCount > 1) "group-${call.groupKey}" else "call-${call.id}") {
                        Column {
                            if (showHeader) {
                                Text(
                                    header.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                )
                            }
                            RecentActivityRow(
                                name = call.displayName,
                                number = call.rawNumber,
                                type = call.callType,
                                timestampEpoch = call.timestampEpoch,
                                durationSeconds = call.durationSeconds,
                                photoUri = call.photoUri,
                                groupCount = call.groupCount,
                                onCall = {
                                    if (call.rawNumber.isNotBlank()) {
                                        launchCall(call.rawNumber, call.contactId)
                                    } else {
                                        onOpenCall(call.id)
                                    }
                                },
                                onOpenDetail = { onOpenCall(call.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Staggered fade-and-rise entrance; runs once per section, not on re-scroll. */
@Composable
private fun Entrance(delayMs: Long, content: @Composable () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!visible) {
            delay(delayMs)
            visible = true
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 5 }
    ) { content() }
}

@Composable
private fun HomeHeader(
    profileName: String,
    onOpenDialer: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // Full-width greeting + full date, sentence case, allowed to wrap —
    // never squeezed into one tiny caps line beside the buttons (v1.3.0).
    val greeting = Greeting.greetingForHour(LocalTime.now().hour, profileName)
    val date = LocalDate.now().format(
        DateTimeFormatter.ofPattern(
            "EEEE, d MMMM yyyy",
            androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        )
    )
    Column(Modifier.fillMaxWidth()) {
        Text(
            greeting,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            date,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Cairn",
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            CircleIconButton(
                icon = Icons.Filled.Settings,
                description = "Settings",
                container = MaterialTheme.colorScheme.surfaceVariant,
                content = MaterialTheme.colorScheme.onSurface,
                onClick = onOpenSettings
            )
            Spacer(Modifier.width(10.dp))
            CircleIconButton(
                icon = Icons.Filled.Dialpad,
                description = "Open dialer",
                container = MaterialTheme.colorScheme.primary,
                content = MaterialTheme.colorScheme.onPrimary,
                onClick = onOpenDialer
            )
        }
    }
}

@Composable
private fun CircleIconButton(
    icon: ImageVector,
    description: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    size: Dp = 52.dp
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = container,
        shape = CircleShape,
        modifier = Modifier.size(size).pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = content, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun SectionRow(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/** The green pitch card: shown until Cairn is the default phone app. */
@Composable
private fun DefaultDialerBanner(onMakeDefault: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(
                animatedCardBrush(
                    base = MaterialTheme.colorScheme.primary,
                    glow = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                )
            )
            .cardEntrance()
    ) {
        Box {
            Column(Modifier.padding(24.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.onPrimary, shape = CircleShape,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Phone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Make Cairn your\nphone app",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Dial, answer and archive every call from one place — " +
                        "your history stays yours, on this device.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                )
                Spacer(Modifier.height(18.dp))
                PillButton(
                    text = "Set as default",
                    onClick = onMakeDefault,
                    icon = Icons.Filled.Call,
                    containerColor = MaterialTheme.colorScheme.onPrimary,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                shape = CircleShape,
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp).size(36.dp)
                    .clickable(onClick = onDismiss)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Dismiss for now",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * RoleManager request on API 29+; the pre-29 ACTION_CHANGE_DEFAULT_DIALER
 * intent below that (and as a fallback if the role is unavailable).
 */
private fun requestDefaultDialer(context: Context, launch: (Intent) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null &&
            roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
            !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
        ) {
            runCatching { launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)) }
                .onSuccess { return }
        }
    }
    runCatching {
        launch(
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(
                    TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                    context.packageName
                )
        )
    }
}

@Composable
private fun StatsStrip(state: HomeUiState, onOpenDashboard: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(
                animatedCardBrush(
                    base = MaterialTheme.colorScheme.surfaceVariant,
                    glow = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                )
            )
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpenDashboard)
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatCell(formatCount(state.contactCount.toLong()), "Contacts", Modifier.weight(1f))
            StatDivider()
            StatCell(formatCount(state.totalCalls), "Calls archived", Modifier.weight(1f))
            StatDivider()
            StatCell(
                formatCount(state.missedToday.toLong()),
                "Missed today",
                Modifier.weight(1f),
                valueColor = if (state.missedToday > 0) CairnColors.danger
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StatCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = valueColor, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun StatDivider() {
    Box(Modifier.width(1.dp).height(44.dp).background(MaterialTheme.colorScheme.outline))
}

/** Big favorite avatar + name only: tap calls (SIM picker), long-press opens the person. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteBubble(contact: ContactSummary, onOpen: () -> Unit, onCall: (() -> Unit)?) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(84.dp).pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onCall ?: onOpen,
                onLongClick = onOpen
            )
    ) {
        CairnAvatar(contact.displayName, contact.photoUri, size = 76.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            contact.displayName.substringBefore(' '),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SmartGroups(
    state: HomeUiState,
    onFrequent: () -> Unit,
    onRecent: () -> Unit,
    onMissed: () -> Unit,
    onFavorites: () -> Unit
) {
    Column {
        SectionRow("Smart groups")
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SmartGroupCard(
                icon = Icons.Filled.Whatshot,
                count = cappedCount(state.frequent.size),
                label = "Frequent",
                subtitle = state.frequent.firstOrNull()?.displayName ?: "Your regulars",
                color = CairnColors.blue,
                contentColor = Color.White,
                onClick = onFrequent,
                modifier = Modifier.weight(1f)
            )
            SmartGroupCard(
                icon = Icons.Filled.History,
                count = cappedCount(state.recentContacts.size),
                label = "Recent",
                subtitle = state.recentContacts.firstOrNull()?.displayName ?: "Latest people",
                color = CairnColors.purple,
                contentColor = Color.White,
                onClick = onRecent,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SmartGroupCard(
                icon = Icons.AutoMirrored.Filled.CallMissed,
                count = cappedCount(state.missedContacts.size),
                label = "Missed",
                subtitle = if (state.missedToday > 0) "${state.missedToday} today"
                else "Nobody waiting",
                color = CairnColors.danger,
                contentColor = Color.White,
                onClick = onMissed,
                modifier = Modifier.weight(1f)
            )
            SmartGroupCard(
                icon = Icons.Filled.Star,
                count = state.favorites.size.toString(),
                label = "Favorites",
                subtitle = state.favorites.firstOrNull()?.displayName ?: "Star your people",
                color = CairnColors.amber,
                contentColor = Color.Black,
                onClick = onFavorites,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SmartGroupCard(
    icon: ImageVector,
    count: String,
    label: String,
    subtitle: String,
    color: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.clip(RoundedCornerShape(28.dp))
            .background(
                animatedCardBrush(
                    base = color,
                    glow = color.copy(alpha = 0.68f)
                )
            )
            .cardEntrance()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(24.dp))
                Spacer(Modifier.weight(1f))
                Text(count, style = MaterialTheme.typography.headlineMedium, color = contentColor)
            }
            Spacer(Modifier.height(14.dp))
            Text(label, style = MaterialTheme.typography.titleLarge, color = contentColor)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class QuickTile(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val contentColor: Color,
    val onClick: () -> Unit
)

@Composable
private fun QuickTiles(
    onOpenContacts: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val tiles = listOf(
        QuickTile("Contacts", Icons.Filled.People, CairnColors.green, Color.Black, onOpenContacts),
        QuickTile("History", Icons.Filled.History, CairnColors.blue, Color.White, onOpenTimeline),
        QuickTile("Stats", Icons.Filled.BarChart, CairnColors.pink, Color.White, onOpenDashboard),
        QuickTile("Groups", Icons.Filled.Label, CairnColors.purple, Color.White, onOpenTags),
        QuickTile("Archive", Icons.Filled.Archive, CairnColors.amber, Color.Black, onOpenArchive),
        QuickTile(
            "Backup", Icons.Filled.Backup, MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurface, onOpenBackup
        ),
        QuickTile(
            "Settings", Icons.Filled.Settings, MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurface, onOpenSettings
        )
    )
    Column {
        SectionRow("Jump in")
        Spacer(Modifier.height(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(tiles, key = { it.label }) { tile ->
                val interaction = remember { MutableInteractionSource() }
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.size(width = 104.dp, height = 104.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            animatedCardBrush(
                                base = tile.color,
                                glow = tile.color.copy(alpha = 0.68f)
                            )
                        )
                        .pressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = tile.onClick
                        )
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Icon(
                            tile.icon,
                            contentDescription = tile.label,
                            tint = tile.contentColor,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            tile.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = tile.contentColor
                        )
                    }
                }
            }
        }
    }
}

/**
 * Recent-activity row with NO phone icon beside it (like Recents): avatar,
 * name, type/time/duration subtitle. Tap calls back via the SIM picker;
 * long-press opens the call detail.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentActivityRow(
    name: String,
    number: String,
    type: com.cairn.app.data.local.entity.CallType,
    timestampEpoch: Long,
    durationSeconds: Int,
    photoUri: String?,
    groupCount: Int = 1,
    onCall: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val missed = type == com.cairn.app.data.local.entity.CallType.MISSED ||
        type == com.cairn.app.data.local.entity.CallType.REJECTED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onCall,
                onLongClick = onOpenDetail
            )
            .padding(horizontal = 4.dp, vertical = 9.dp)
    ) {
        CairnAvatar(name, photoUri, size = 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (missed) CairnColors.danger else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    callTypeIcon(type), contentDescription = callTypeLabel(type),
                    tint = callTypeColor(type), modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                val duration = PhoneGrouping.formatDuration(durationSeconds)
                Text(
                    buildString {
                        append(callTypeLabel(type))
                        append(" · "); append(PhoneGrouping.formatCallTime(timestampEpoch))
                        if (duration.isNotEmpty()) { append(" · "); append(duration) }
                        if (groupCount > 1) { append(" · ×"); append(groupCount) }
                        if (number.isNotBlank() && number != name) { append(" · "); append(number) }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun cappedCount(size: Int): String =
    if (size >= HomeViewModel.SMART_GROUP_CAP) "${HomeViewModel.SMART_GROUP_CAP}+"
    else size.toString()

private fun formatCount(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)
