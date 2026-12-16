package com.cairn.app.ui.screens.contacts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.ContactDisplay
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.ProfileNameDialog
import com.cairn.app.ui.components.rememberPrefsViewModel
import com.cairn.app.ui.components.SearchSettingsPill
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.screens.tags.parseTagColor
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.launch
import java.util.Locale

private enum class SmartGroup(val label: String) {
    FAVORITES("Favorites"), FREQUENT("Frequent"), RECENT("Recent"), MISSED("Missed calls")
}

private sealed interface GroupSelection {
    data class Smart(val group: SmartGroup) : GroupSelection
    data class User(val group: TagCount) : GroupSelection
}

/** Bottom clearance so list content never hides under the overlay pill. */
private val OverlayBottomPadding = 100.dp

/**
 * Contacts like the reference dialer: small left title + count, top-right
 * Search+Settings pill, My Profile / My Groups rows, then avatar+name-only
 * rows with a visible A–Z scrub rail. No search bar, no filter pills, no
 * phone/message icons, no in-screen FAB (the NavHost overlay circle adds).
 * Tap a row opens the contact; long-press quick-calls (SIM picker).
 * Favorites / frequent / recent / missed / user groups live behind
 * My Groups so nothing is orphaned.
 */
@Composable
fun ContactsScreen(
    onOpenContact: (Long) -> Unit,
    onOpenDialer: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onAddContact: () -> Unit = {},
    viewModel: ContactsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = rememberCairnPreferences()
    val launchCall = rememberCallLauncher()
    val locale = LocalConfiguration.current.locales[0]

    // Contacts Settings preferences: display filter, duplicates, sort, name format.
    val displayedAll = remember(
        state.all, prefs.sortByLastName, prefs.hideDuplicates,
        prefs.contactsToDisplay, prefs.nameFormatLastFirst
    ) {
        ContactDisplay.applyPreferences(
            state.all, prefs.sortByLastName, prefs.hideDuplicates, prefs.contactsToDisplay
        ).map { contact ->
            contact.copy(
                displayName = ContactDisplay.formatName(
                    contact.displayName, contact.firstName, contact.lastName,
                    prefs.nameFormatLastFirst
                )
            )
        }
    }
    fun formatted(contacts: List<ContactSummary>): List<ContactSummary> =
        contacts.map { contact ->
            contact.copy(
                displayName = ContactDisplay.formatName(
                    contact.displayName, contact.firstName, contact.lastName,
                    prefs.nameFormatLastFirst
                )
            )
        }

    var showProfileDialog by rememberSaveable { mutableStateOf(false) }
    val prefsViewModel = rememberPrefsViewModel()
    var showGroups by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<GroupSelection?>(null) }

    BackHandler(enabled = selection != null) { selection = null }
    BackHandler(enabled = selection == null && showGroups) { showGroups = false }

    val mode = when {
        selection != null -> "group-detail"
        showGroups -> "groups"
        else -> "all"
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 10.dp)
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 })
                    .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 12 })
            },
            label = "contactsMode",
            modifier = Modifier.weight(1f)
        ) { current ->
            when (current) {
                "group-detail" -> {
                    val sel = selection
                    if (sel == null) {
                        GroupsPane(
                            state = state,
                            onBack = { showGroups = false },
                            onSelect = { selection = it },
                            onOpenGroups = onOpenGroups,
                            onOpenSearch = onOpenSearch,
                            onOpenSettings = onOpenSettings
                        )
                    } else {
                        GroupDetailList(
                            selection = sel,
                            state = state,
                            viewModel = viewModel,
                            formatted = ::formatted,
                            onBack = { selection = null },
                            onOpenContact = onOpenContact,
                            onCall = { number, contactId -> launchCall(number, contactId) }
                        )
                    }
                }
                "groups" -> GroupsPane(
                    state = state,
                    onBack = { showGroups = false },
                    onSelect = { selection = it },
                    onOpenGroups = onOpenGroups,
                    onOpenSearch = onOpenSearch,
                    onOpenSettings = onOpenSettings
                )
                else -> Column(Modifier.fillMaxSize()) {
                    // Header: small left title + count, Search+Settings pill right.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Contacts",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                when {
                                    !state.loaded -> "Loading your people…"
                                    displayedAll.size == 1 -> "1 contact"
                                    else -> "%,d contacts".format(locale, displayedAll.size)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SearchSettingsPill(
                            onSearch = onOpenSearch,
                            onSettings = onOpenSettings,
                            settingsDescription = "Contacts settings"
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AlphaContactList(
                        contacts = displayedAll,
                        loaded = state.loaded,
                        profileSubtitle = prefs.profileName.takeIf { it.isNotBlank() }
                            ?: "Tap to tell Cairn your name",
                        groupsSubtitle = if (state.groups.isEmpty()) "Favorites, frequent and more"
                        else "${state.groups.size} ${if (state.groups.size == 1) "group" else "groups"}",
                        letterFor = { contact ->
                            ContactDisplay.sectionLetterFor(
                                ContactDisplay.sortKey(
                                    contact.displayName, contact.firstName,
                                    contact.lastName, prefs.sortByLastName
                                )
                            )
                        },
                        onOpenProfile = { showProfileDialog = true },
                        onOpenGroups = { showGroups = true },
                        onOpenContact = onOpenContact,
                        onCall = { number, contactId -> launchCall(number, contactId) },
                        onOpenDialer = onOpenDialer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showProfileDialog) {
        ProfileNameDialog(
            currentName = prefs.profileName,
            onSave = prefsViewModel::setProfileName,
            onDismiss = { showProfileDialog = false }
        )
    }
}

internal fun contactSubtitle(contact: ContactSummary): String {
    val number = contact.primaryNumber?.takeIf { it.isNotBlank() } ?: return "No number"
    val label = contact.primaryLabel?.takeIf { it.isNotBlank() }
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    return if (label != null) "$label · $number" else number
}

/**
 * Reference contact row: colored/photo avatar + name only. Tap opens the
 * contact detail; long-press quick-calls via the SIM picker when a number
 * exists. No number subtitle, no phone/message icons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NameOnlyRow(
    contact: ContactSummary,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val number = contact.primaryNumber?.takeIf { it.isNotBlank() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = { onOpenContact(contact.id) },
                onLongClick = number?.let { { onCall(it, contact.id) } }
            )
            .padding(horizontal = 4.dp, vertical = 7.dp)
    ) {
        CairnAvatar(contact.displayName, contact.photoUri, size = 44.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            contact.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * A–Z list: My Profile / My Groups rows first, then name-only rows grouped
 * under tiny letter headers, with a visible tap/drag fast-scroll rail on
 * the right edge.
 */
@Composable
private fun AlphaContactList(
    contacts: List<ContactSummary>,
    loaded: Boolean,
    profileSubtitle: String,
    groupsSubtitle: String,
    letterFor: (ContactSummary) -> String,
    onOpenProfile: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onOpenDialer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sections = remember(contacts, letterFor) {
        contacts.groupBy { letterFor(it) }
            .entries
            .sortedWith(compareBy({ it.key == "#" }, { it.key }))
            .map { it.key to it.value }
    }
    val letters = remember(sections) { sections.map { it.first } }
    // Flat LazyColumn index of each section header. The list starts with the
    // My Profile and My Groups items, so section indices are offset by two.
    val letterIndex = remember(sections) {
        val map = LinkedHashMap<String, Int>()
        var index = 2
        sections.forEach { (letter, rows) ->
            map[letter] = index
            index += 1 + rows.size
        }
        map
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var scrubLetter by remember { mutableStateOf<String?>(null) }
    val latestLetterIndex by rememberUpdatedState(letterIndex)

    val activeLetter = remember(listState.firstVisibleItemIndex, letterIndex) {
        letterIndex.entries.lastOrNull { it.value <= listState.firstVisibleItemIndex }?.key
    }

    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 40.dp, top = 2.dp, bottom = OverlayBottomPadding
            )
        ) {
            item(key = "my-profile", contentType = "profile") {
                ProfileGroupsRow(
                    icon = Icons.Filled.Person,
                    title = "My Profile",
                    subtitle = profileSubtitle,
                    onClick = onOpenProfile
                )
            }
            item(key = "my-groups", contentType = "profile") {
                ProfileGroupsRow(
                    icon = Icons.Filled.Groups,
                    title = "My Groups",
                    subtitle = groupsSubtitle,
                    onClick = onOpenGroups
                )
            }
            when {
                !loaded -> item(key = "loading") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                contacts.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Filled.People,
                        title = "No contacts yet",
                        message = "Import your address book and your people will show up here.",
                        actionLabel = "Open dialpad",
                        onAction = onOpenDialer
                    )
                }
                else -> sections.forEach { (letter, rows) ->
                    item(key = "section-$letter", contentType = "section") {
                        Text(
                            letter,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(
                                start = 58.dp, top = 16.dp, bottom = 2.dp
                            )
                        )
                    }
                    items(rows, key = { it.id }, contentType = { "contact" }) { contact ->
                        NameOnlyRow(
                            contact = contact,
                            onOpenContact = onOpenContact,
                            onCall = onCall,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        if (letters.size > 1) {
            // Fast-scroll rail on the right edge: tap or drag a letter to
            // jump to that section. Bottom padding keeps it clear of the
            // overlay pill.
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(26.dp)
                    .padding(top = 4.dp, bottom = OverlayBottomPadding, end = 2.dp)
                    .pointerInput(letters) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: continue
                                if (change.pressed) {
                                    val cell = size.height.toFloat() / letters.size
                                    val index = (change.position.y / cell).toInt()
                                        .coerceIn(0, letters.lastIndex)
                                    val letter = letters[index]
                                    if (letter != scrubLetter) {
                                        scrubLetter = letter
                                        latestLetterIndex[letter]?.let { target ->
                                            scope.launch { listState.scrollToItem(target) }
                                        }
                                    }
                                    change.consume()
                                } else if (scrubLetter != null) {
                                    scrubLetter = null
                                }
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                letters.forEach { letter ->
                    val isActive = letter == (scrubLetter ?: activeLetter)
                    Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            letter,
                            fontSize = 10.sp,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Big letter bubble while scrubbing.
            scrubLetter?.let { letter ->
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    shadowElevation = 10.dp,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 44.dp).size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            letter,
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

/** My Groups pane: smart groups (incl. Favorites) + user groups overview. */
@Composable
private fun GroupsPane(
    state: ContactsUiState,
    onBack: () -> Unit,
    onSelect: (GroupSelection) -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to contacts"
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("My Groups", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (state.groups.isEmpty()) "Smart groups"
                    else "${state.groups.size} ${if (state.groups.size == 1) "group" else "groups"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SearchSettingsPill(
                onSearch = onOpenSearch,
                onSettings = onOpenSettings,
                settingsDescription = "Contacts settings"
            )
        }
        Spacer(Modifier.height(10.dp))
        GroupsOverview(
            state = state,
            onSelect = onSelect,
            onOpenGroups = onOpenGroups,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AvatarStack(contacts: List<ContactSummary>, modifier: Modifier = Modifier) {
    val shown = contacts.take(4)
    if (shown.isEmpty()) return
    Box(modifier.height(36.dp).width((36 + (shown.size - 1) * 24).dp)) {
        shown.forEachIndexed { index, contact ->
            CairnAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 36.dp,
                modifier = Modifier
                    .offset(x = (index * 24).dp)
                    .border(2.dp, MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            )
        }
    }
}

@Composable
private fun SmartGroupCard(
    icon: ImageVector,
    color: Color,
    name: String,
    contacts: List<ContactSummary>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CairnCard(onClick = onClick, modifier = modifier) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(25.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${contacts.size} ${if (contacts.size == 1) "person" else "people"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        AvatarStack(contacts)
    }
}

@Composable
private fun GroupsOverview(
    state: ContactsUiState,
    onSelect: (GroupSelection) -> Unit,
    onOpenGroups: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 8.dp, bottom = OverlayBottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SectionHeader("Smart groups", modifier = Modifier.padding(top = 4.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmartGroupCard(
                    icon = Icons.Filled.Star, color = CairnColors.pink,
                    name = SmartGroup.FAVORITES.label, contacts = state.favorites,
                    onClick = { onSelect(GroupSelection.Smart(SmartGroup.FAVORITES)) },
                    modifier = Modifier.weight(1f)
                )
                SmartGroupCard(
                    icon = Icons.Filled.TrendingUp, color = CairnColors.green,
                    name = SmartGroup.FREQUENT.label, contacts = state.frequent,
                    onClick = { onSelect(GroupSelection.Smart(SmartGroup.FREQUENT)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmartGroupCard(
                    icon = Icons.Filled.History, color = CairnColors.blue,
                    name = SmartGroup.RECENT.label, contacts = state.recent,
                    onClick = { onSelect(GroupSelection.Smart(SmartGroup.RECENT)) },
                    modifier = Modifier.weight(1f)
                )
                SmartGroupCard(
                    icon = Icons.AutoMirrored.Filled.CallMissed, color = CairnColors.danger,
                    name = SmartGroup.MISSED.label, contacts = state.missed,
                    onClick = { onSelect(GroupSelection.Smart(SmartGroup.MISSED)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            SectionHeader(
                "Your groups",
                trailing = if (state.groups.isNotEmpty()) "${state.groups.size}" else null,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (state.groups.isEmpty()) {
            item {
                CairnCard(onClick = onOpenGroups) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape, modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Groups, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Create your first group", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Family, work, the football crew — organize people your way.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.groups, key = { it.id }, contentType = { "group" }) { group ->
                val color = parseTagColor(group.colorHex, CairnColors.green)
                CairnCard(
                    onClick = { onSelect(GroupSelection.User(group)) },
                    modifier = Modifier.animateItem()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = color, shape = CircleShape, modifier = Modifier.size(52.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Groups, contentDescription = null,
                                    tint = Color.White, modifier = Modifier.size(27.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                group.name, style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${group.contactCount} ${if (group.contactCount == 1) "person" else "people"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            PillButton(
                text = "Manage groups",
                onClick = onOpenGroups,
                icon = Icons.Filled.Groups,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun GroupDetailList(
    selection: GroupSelection,
    state: ContactsUiState,
    viewModel: ContactsViewModel,
    formatted: (List<ContactSummary>) -> List<ContactSummary>,
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit
) {
    val (title, color, smartContacts) = when (selection) {
        is GroupSelection.Smart -> Triple(
            selection.group.label,
            when (selection.group) {
                SmartGroup.FAVORITES -> CairnColors.pink
                SmartGroup.FREQUENT -> CairnColors.green
                SmartGroup.RECENT -> CairnColors.blue
                SmartGroup.MISSED -> CairnColors.danger
            },
            when (selection.group) {
                SmartGroup.FAVORITES -> state.favorites
                SmartGroup.FREQUENT -> state.frequent
                SmartGroup.RECENT -> state.recent
                SmartGroup.MISSED -> state.missed
            }
        )
        is GroupSelection.User -> Triple(
            selection.group.name,
            parseTagColor(selection.group.colorHex, CairnColors.green),
            null
        )
    }

    val userMembers: List<ContactSummary>? = if (selection is GroupSelection.User) {
        val flow = remember(selection.group.id) { viewModel.summariesForGroup(selection.group.id) }
        val members by flow.collectAsStateWithLifecycle(initialValue = emptyList())
        members
    } else {
        null
    }
    val members = formatted(smartContacts ?: userMembers.orEmpty())

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to groups")
                }
            }
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(16.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${members.size} ${if (members.size == 1) "person" else "people"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 8.dp, bottom = OverlayBottomPadding
            )
        ) {
            if (members.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Groups,
                        title = "Nobody in $title yet",
                        message = "People who belong to this group will show up here."
                    )
                }
            } else {
                items(members, key = { it.id }, contentType = { "contact" }) { contact ->
                    NameOnlyRow(
                        contact = contact,
                        onOpenContact = onOpenContact,
                        onCall = onCall,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileGroupsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
