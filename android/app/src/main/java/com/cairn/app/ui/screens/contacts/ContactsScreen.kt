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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.ContactDisplay
import com.cairn.app.ui.components.SearchSettingsPill
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.ContactRow
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.SearchPill
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.screens.tags.parseTagColor
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ContactsTab(val label: String) {
    ALL("All"), FAVORITES("Favorites"), FREQUENT("Frequent"),
    RECENT("Recent"), GROUPS("Groups")
}

private enum class SmartGroup(val label: String) {
    FAVORITES("Favorites"), FREQUENT("Frequent"), RECENT("Recent"), MISSED("Missed calls")
}

private sealed interface GroupSelection {
    data class Smart(val group: SmartGroup) : GroupSelection
    data class User(val group: TagCount) : GroupSelection
}

/**
 * Contacts, rebuilt as a real phone-app address book: huge header, instant
 * search, pill tabs (All / Favorites / Frequent / Recent / Groups), A–Z
 * sticky sections with a fast-scroll rail, and chunky avatar rows with
 * one-tap call/message.
 */
@Composable
fun ContactsScreen(
    onOpenContact: (Long) -> Unit,
    onOpenDialer: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onAddContact: () -> Unit = {},
    onOpenProfile: () -> Unit = onAddContact,
    viewModel: ContactsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val allNumbers by viewModel.allNumbers.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = rememberCairnPreferences()
    val launchCall = rememberCallLauncher()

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
    val displayedFavorites = remember(displayedAll) { displayedAll.filter { it.isFavorite } }
    fun formatted(contacts: List<ContactSummary>): List<ContactSummary> =
        contacts.map { contact ->
            contact.copy(
                displayName = ContactDisplay.formatName(
                    contact.displayName, contact.firstName, contact.lastName,
                    prefs.nameFormatLastFirst
                )
            )
        }

    var tab by rememberSaveable { mutableStateOf(ContactsTab.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selection by remember { mutableStateOf<GroupSelection?>(null) }

    BackHandler(enabled = selection != null && query.isBlank()) { selection = null }

    val numbersByContact = remember(allNumbers) {
        allNumbers.groupBy({ it.contactId }, { it.number })
    }
    val searchResults = remember(query, displayedAll, numbersByContact) {
        if (query.isBlank()) emptyList()
        else displayedAll.filter { contact ->
            matchesQuery(query, contact, numbersByContact[contact.id].orEmpty())
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        floatingActionButton = {
            Surface(
                color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                shadowElevation = 12.dp,
                modifier = Modifier.size(64.dp).clickable(onClick = onAddContact)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Add, contentDescription = "Create contact",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(top = 16.dp)
        ) {
            // Header: huge title + live counts + dialpad shortcut.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Contacts", style = MaterialTheme.typography.displayMedium)
                    Text(
                        when {
                            !state.loaded -> "Loading your people…"
                            displayedAll.isEmpty() -> "Nobody here yet"
                            else -> buildString {
                                append("%,d people".format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], displayedAll.size))
                                if (state.favorites.isNotEmpty()) {
                                    append(" · ${state.favorites.size} favorites")
                                }
                            }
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

            Spacer(Modifier.height(16.dp))
            SearchPill(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search name or number",
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(14.dp))
            PillTabs(
                tabs = ContactsTab.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { index ->
                    tab = ContactsTab.entries[index]
                    if (tab != ContactsTab.GROUPS) selection = null
                },
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(8.dp))

            if (tab == ContactsTab.ALL && query.isBlank()) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ProfileGroupsRow(
                        icon = Icons.Filled.Person,
                        title = "My Profile",
                        subtitle = prefs.authEmail ?: "Your Cairn profile card",
                        onClick = onOpenProfile
                    )
                    ProfileGroupsRow(
                        icon = Icons.Filled.Groups,
                        title = "My Groups",
                        subtitle = if (state.groups.isEmpty()) "No groups yet"
                        else "${state.groups.size} ${if (state.groups.size == 1) "group" else "groups"}",
                        onClick = { tab = ContactsTab.GROUPS }
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            val modeKey = when {
                query.isNotBlank() -> "search"
                tab == ContactsTab.GROUPS && selection != null -> "group-detail"
                else -> "tab-${tab.name}"
            }
            AnimatedContent(
                targetState = modeKey,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 12 })
                },
                label = "contactsMode",
                modifier = Modifier.weight(1f)
            ) { mode ->
                when {
                    !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    mode == "search" -> SearchResults(
                        query = query,
                        results = searchResults,
                        onClearSearch = { query = "" },
                        onOpenContact = onOpenContact,
                        onCall = { number, contactId -> launchCall(number, contactId) },
                        onMessage = { CallActions.sendMessage(context, it) }
                    )
                    mode == "group-detail" -> {
                        val sel = selection
                        if (sel == null) {
                            GroupsOverview(state, { selection = it }, onOpenGroups)
                        } else {
                            GroupDetailList(
                                selection = sel,
                                state = state,
                                viewModel = viewModel,
                                onBack = { selection = null },
                                onOpenContact = onOpenContact,
                                onCall = { number, contactId -> launchCall(number, contactId) },
                                onMessage = { CallActions.sendMessage(context, it) }
                            )
                        }
                    }
                    tab == ContactsTab.GROUPS -> GroupsOverview(
                        state = state,
                        onSelect = { selection = it },
                        onOpenGroups = onOpenGroups
                    )
                    tab == ContactsTab.FREQUENT || tab == ContactsTab.RECENT -> RankedList(
                        tab = tab,
                        contacts = formatted(if (tab == ContactsTab.FREQUENT) state.frequent else state.recent),
                        onOpenContact = onOpenContact,
                        onCall = { number, contactId -> launchCall(number, contactId) },
                        onMessage = { CallActions.sendMessage(context, it) }
                    )
                    else -> {
                        val contacts = if (tab == ContactsTab.FAVORITES) displayedFavorites else displayedAll
                        if (contacts.isEmpty()) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                item {
                                    if (tab == ContactsTab.FAVORITES) {
                                        EmptyState(
                                            icon = Icons.Filled.Star,
                                            title = "No favorites yet",
                                            message = "Star the people you call most and they'll live here, one tap away.",
                                            actionLabel = "View all contacts",
                                            onAction = { tab = ContactsTab.ALL }
                                        )
                                    } else {
                                        EmptyState(
                                            icon = Icons.Filled.People,
                                            title = "No contacts yet",
                                            message = "Import your address book and your people will show up here with photos, numbers and call history.",
                                            actionLabel = "Open dialpad",
                                            onAction = onOpenDialer
                                        )
                                    }
                                }
                            }
                        } else {
                            AlphaContactList(
                                contacts = contacts,
                                letterFor = { contact ->
                                    ContactDisplay.sectionLetterFor(
                                        ContactDisplay.sortKey(
                                            contact.displayName, contact.firstName,
                                            contact.lastName, prefs.sortByLastName
                                        )
                                    )
                                },
                                onOpenContact = onOpenContact,
                                onCall = { number, contactId -> launchCall(number, contactId) },
                                onMessage = { CallActions.sendMessage(context, it) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun matchesQuery(query: String, contact: ContactSummary, numbers: List<String>): Boolean {
    val q = query.trim()
    if (contact.displayName.contains(q, ignoreCase = true)) return true
    val digits = q.filter { it.isDigit() }
    if (digits.isEmpty()) return false
    val all = numbers + listOfNotNull(contact.primaryNumber)
    if (all.any { it.filter { ch -> ch.isDigit() }.contains(digits) }) return true
    // T9: typing 328 finds David.
    return PhoneGrouping.dialerMatches(digits, contact.displayName, contact.primaryNumber)
}

internal fun contactSubtitle(contact: ContactSummary): String {
    val number = contact.primaryNumber?.takeIf { it.isNotBlank() } ?: return "No number"
    val label = contact.primaryLabel?.takeIf { it.isNotBlank() }
        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    return if (label != null) "$label · $number" else number
}

@Composable
private fun SummaryRow(
    contact: ContactSummary,
    subtitle: String,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    ContactRow(
        name = contact.displayName,
        subtitle = subtitle,
        photoUri = contact.photoUri,
        isFavorite = contact.isFavorite,
        onClick = { onOpenContact(contact.id) },
        onCall = contact.primaryNumber?.takeIf { it.isNotBlank() }?.let { number -> { onCall(number, contact.id) } },
        onMessage = contact.primaryNumber?.takeIf { it.isNotBlank() }?.let { number -> { onMessage(number) } },
        modifier = modifier
    )
}

/** A–Z list with sticky letter headers and a tap/drag fast-scroll rail. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlphaContactList(
    contacts: List<ContactSummary>,
    letterFor: (ContactSummary) -> String = { PhoneGrouping.sectionLetter(it.displayName) },
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onMessage: (String) -> Unit
) {
    val sections = remember(contacts, letterFor) {
        contacts.groupBy { letterFor(it) }
            .entries
            .sortedWith(compareBy({ it.key == "#" }, { it.key }))
            .map { it.key to it.value }
    }
    val letters = remember(sections) { sections.map { it.first } }
    // Flat LazyColumn index of each section header (header + its rows).
    val letterIndex = remember(sections) {
        val map = LinkedHashMap<String, Int>()
        var index = 0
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

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 44.dp, top = 4.dp, bottom = 28.dp)
        ) {
            sections.forEach { (letter, rows) ->
                stickyHeader(key = "section-$letter", contentType = "section") {
                    Box(
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(top = 14.dp, bottom = 4.dp)
                    ) {
                        Text(
                            letter,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                items(rows, key = { it.id }, contentType = { "contact" }) { contact ->
                    SummaryRow(
                        contact = contact,
                        subtitle = contactSubtitle(contact),
                        onOpenContact = onOpenContact,
                        onCall = onCall,
                        onMessage = onMessage,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }

        if (letters.size > 3) {
            // Fast-scroll rail: tap or drag a letter to jump to that section.
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(0.88f)
                    .width(30.dp)
                    .padding(end = 4.dp)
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
                            style = MaterialTheme.typography.labelSmall,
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
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 48.dp).size(76.dp)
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

@Composable
private fun SearchResults(
    query: String,
    results: List<ContactSummary>,
    onClearSearch: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onMessage: (String) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
    ) {
        if (results.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = "No matches for \"$query\"",
                    message = "Try a different name, or type part of a phone number.",
                    actionLabel = "Clear search",
                    onAction = onClearSearch
                )
            }
        } else {
            item {
                SectionHeader(
                    text = "${results.size} ${if (results.size == 1) "result" else "results"}",
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            items(results, key = { it.id }, contentType = { "contact" }) { contact ->
                SummaryRow(
                    contact = contact,
                    subtitle = contactSubtitle(contact),
                    onOpenContact = onOpenContact,
                    onCall = onCall,
                    onMessage = onMessage,
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun RankedList(
    tab: ContactsTab,
    contacts: List<ContactSummary>,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onMessage: (String) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
    ) {
        if (contacts.isEmpty()) {
            item {
                EmptyState(
                    icon = if (tab == ContactsTab.FREQUENT) Icons.Filled.TrendingUp else Icons.Filled.History,
                    title = if (tab == ContactsTab.FREQUENT) "No frequent contacts yet" else "No recent contacts yet",
                    message = "Once calls are archived, the people you talk to most will rank here automatically."
                )
            }
        } else {
            item {
                SectionHeader(
                    text = if (tab == ContactsTab.FREQUENT) "Most called" else "Recently called",
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            itemsIndexed(contacts, key = { _, it -> it.id }, contentType = { _, _ -> "contact" }) { index, contact ->
                val rank = index + 1
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.animateItem()
                ) {
                    if (tab == ContactsTab.FREQUENT) {
                        Text(
                            "#$rank",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (rank <= 3) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(40.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        SummaryRow(
                            contact = contact,
                            subtitle = when (tab) {
                                ContactsTab.FREQUENT -> buildString {
                                    append("${contact.callCount} ${if (contact.callCount == 1) "call" else "calls"}")
                                    contact.primaryNumber?.takeIf { it.isNotBlank() }
                                        ?.let { append(" · $it") }
                                }
                                else -> contact.lastCallEpoch?.let {
                                    "Last call ${PhoneGrouping.formatCallDateTime(it)}"
                                } ?: contactSubtitle(contact)
                            },
                            onOpenContact = onOpenContact,
                            onCall = onCall,
                            onMessage = onMessage
                        )
                    }
                }
            }
        }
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
    onOpenGroups: () -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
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
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GroupDetailList(
    selection: GroupSelection,
    state: ContactsUiState,
    viewModel: ContactsViewModel,
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCall: (String, Long) -> Unit,
    onMessage: (String) -> Unit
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
    val members = smartContacts ?: userMembers.orEmpty()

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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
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
                    SummaryRow(
                        contact = contact,
                        subtitle = if (selection is GroupSelection.Smart &&
                            selection.group == SmartGroup.MISSED
                        ) {
                            buildString {
                                append("${contact.callCount} missed")
                                contact.primaryNumber?.takeIf { it.isNotBlank() }
                                    ?.let { append(" · $it") }
                            }
                        } else {
                            contactSubtitle(contact)
                        },
                        onOpenContact = onOpenContact,
                        onCall = onCall,
                        onMessage = onMessage,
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
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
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
