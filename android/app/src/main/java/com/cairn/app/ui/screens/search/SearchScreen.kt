package com.cairn.app.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.callTypeColor
import com.cairn.app.ui.components.callTypeIcon
import com.cairn.app.ui.components.callTypeLabel
import com.cairn.app.ui.components.imeAwareInsets
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

private val SearchTabs = listOf("All", "Contacts", "Calls", "Missed")
private const val TAB_ALL = 0
private const val TAB_CONTACTS = 1
private const val TAB_CALLS = 2
private const val TAB_MISSED = 3

/**
 * Search like the reference dialer: full-screen, "Search History" chips
 * (tap to re-run, trash clears) over the suggested people / example
 * queries, avatar+name contact results and call rows with no phone icons,
 * and a bottom search pill — back circle on the left, text field with a
 * "Search" hint — that rides above the keyboard. Queries are recorded
 * into history on submit and on result tap. Existing ViewModel search
 * logic (natural-language queries, paging, tabs) is unchanged.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onOpenCall: (Long) -> Unit,
    onOpenContact: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val contactResults by viewModel.contactResults.collectAsStateWithLifecycle()
    val suggested by viewModel.suggested.collectAsStateWithLifecycle()
    val results = viewModel.results.collectAsLazyPagingItems()
    val prefs = rememberCairnPreferences()
    val searchHistory = prefs.searchHistory
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_ALL) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    val searching = query.isNotBlank()
    val showContacts = selectedTab == TAB_ALL || selectedTab == TAB_CONTACTS
    val showCalls = selectedTab != TAB_CONTACTS
    // "Missed" filters the already-loaded paging window client-side; the
    // natural-language query itself ("missed calls in March") still goes
    // through the repository, so this is a narrowing lens, not the engine.
    val missedCalls: List<CallLogEntity> = if (selectedTab == TAB_MISSED) {
        results.itemSnapshotList.items.filter {
            it.callType == CallType.MISSED || it.callType == CallType.REJECTED
        }
    } else {
        emptyList()
    }
    val callCount = if (selectedTab == TAB_MISSED) missedCalls.size else results.itemCount
    val isLoading = results.loadState.refresh is LoadState.Loading
    val nothingFound = searching && !isLoading &&
        (!showContacts || contactResults.isEmpty()) &&
        (!showCalls || callCount == 0)

    // Opening a result records the query that found it.
    val openContact: (Long) -> Unit = { id ->
        viewModel.recordSearch()
        onOpenContact(id)
    }
    val openCall: (Long) -> Unit = { id ->
        viewModel.recordSearch()
        onOpenCall(id)
    }

    // Any query/tab/empty-state change jumps back to the top, so results
    // (and the empty state) are never stranded off-screen above the fold.
    val listState = rememberLazyListState()
    LaunchedEffect(query, selectedTab, nothingFound) {
        if (listState.layoutInfo.totalItemsCount > 0) {
            runCatching { listState.scrollToItem(0) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Filter tabs are always visible: appearing/disappearing tabs
        // shifted the whole list and stranded the empty state (v1.3.0).
        Spacer(Modifier.height(14.dp))
        PillTabs(
            tabs = SearchTabs,
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 12.dp)
        ) {
            if (!searching) {
                if (searchHistory.isNotEmpty()) {
                    item(key = "history-header") {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Search History",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::clearSearchHistory) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Clear search history",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item(key = "history-chips") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp, bottom = 20.dp)
                        ) {
                            searchHistory.forEach { entry ->
                                HistoryChip(entry) {
                                    viewModel.onQueryChange(entry)
                                    viewModel.recordSearch(entry)
                                }
                            }
                        }
                    }
                }
                if (suggested.isNotEmpty()) {
                    item(key = "suggested-header") {
                        SectionLabel("People you call most")
                    }
                    items(suggested, key = { "suggested-${it.id}" }) { contact ->
                        ContactResultRow(contact, onOpenContact)
                    }
                    item(key = "suggested-spacer") { Spacer(Modifier.height(18.dp)) }
                }
                item(key = "examples-header") {
                    SectionLabel("Try searching")
                }
                item(key = "examples") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        items(viewModel.exampleQueries, key = { it }) { example ->
                            val interaction = remember { MutableInteractionSource() }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier.pressScale(interaction)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null
                                    ) { viewModel.onQueryChange(example) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        example,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                if (suggested.isEmpty() && searchHistory.isEmpty()) {
                    item(key = "blank-empty") {
                        Box(
                            Modifier.fillParentMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyState(
                                icon = Icons.Filled.Whatshot,
                                title = "Search your whole phone life",
                                message = "Names, numbers, dates, even \"calls longer " +
                                    "than 20 minutes\" — Cairn understands. Your " +
                                    "most-called people will appear here too.",
                                compact = true
                            )
                        }
                    }
                }
            } else {
                if (isLoading && callCount == 0 && contactResults.isEmpty()) {
                    item(key = "loading") {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (showContacts && contactResults.isNotEmpty()) {
                    item(key = "contacts-header") {
                        SectionLabel("Contacts · ${contactResults.size}")
                    }
                    items(contactResults, key = { "contact-${it.id}" }) { contact ->
                        ContactResultRow(contact, openContact)
                    }
                    item(key = "contacts-spacer") { Spacer(Modifier.height(16.dp)) }
                }
                if (showCalls && callCount > 0) {
                    item(key = "calls-header") {
                        SectionLabel(
                            if (selectedTab == TAB_MISSED) "Missed calls" else "Calls"
                        )
                    }
                    val today = LocalDate.now()
                    val zone = ZoneId.systemDefault()
                    if (selectedTab == TAB_MISSED) {
                        var lastHeader: String? = null
                        missedCalls.forEach { call ->
                            val header = PhoneGrouping.historyHeader(
                                call.timestampEpoch, today, zone
                            )
                            val showHeader = header != lastHeader
                            lastHeader = header
                            item(key = "call-${call.id}") {
                                GroupedCallRow(call, header, showHeader, openCall)
                            }
                        }
                    } else {
                        items(results.itemCount, key = { index ->
                            results.peek(index)?.id?.let { "call-$it" } ?: "call-index-$index"
                        }) { index ->
                            val call = results[index]
                            if (call != null) {
                                val header = PhoneGrouping.historyHeader(
                                    call.timestampEpoch, today, zone
                                )
                                val previous = if (index > 0) results.peek(index - 1) else null
                                val showHeader = previous == null ||
                                    PhoneGrouping.historyHeader(
                                        previous.timestampEpoch, today, zone
                                    ) != header
                                GroupedCallRow(call, header, showHeader, openCall)
                            }
                        }
                    }
                    if (results.loadState.append is LoadState.Loading) {
                        item(key = "append-loading") {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
                if (nothingFound) {
                    item(key = "no-results") {
                        Box(
                            Modifier.fillParentMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyState(
                                icon = Icons.Filled.SearchOff,
                                title = "No matches for “${query.trim()}”",
                                message = when (selectedTab) {
                                    TAB_CONTACTS -> "No contact matches that. Try a first " +
                                        "name, or switch to All to search calls too."
                                    TAB_MISSED -> "No missed calls in these results. " +
                                        "Try “missed calls in March” to search deeper."
                                    else -> "Try a name, part of a number, or something " +
                                        "like “outgoing this week”."
                                },
                                compact = true
                            )
                        }
                    }
                }
            }
        }

        // Bottom search pill: back circle + field, above the keyboard.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                // IME padding lives on the bottom bar only (not the whole
                // column), so the list above keeps its full height.
                .windowInsetsPadding(imeAwareInsets(WindowInsets.navigationBars))
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            val interaction = remember { MutableInteractionSource() }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.size(54.dp).pressScale(interaction)
                    .clickable(interactionSource = interaction, indication = null, onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.weight(1f).height(54.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxHeight().padding(start = 20.dp, end = 4.dp)
                ) {
                    Box(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                "Search",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = viewModel::onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { viewModel.recordSearch() }
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                        )
                    }
                    // Fixed 48dp slot whether or not the X is showing, so
                    // the field never jumps as typing starts/stops.
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQueryChange("") }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryChip(entry: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = Modifier.pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Text(
            entry,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
    )
}

/**
 * Avatar+name contact result, no phone/message icons: tap opens the
 * contact, long-press quick-calls via the SIM picker.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactResultRow(contact: ContactSummary, onOpenContact: (Long) -> Unit) {
    val launchCall = rememberCallLauncher()
    val interaction = remember { MutableInteractionSource() }
    val number = contact.primaryNumber?.takeIf { it.isNotBlank() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = { onOpenContact(contact.id) },
                onLongClick = number?.let { { launchCall(it, contact.id) } }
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
 * Call result row with no phone icon: tap opens the call detail,
 * long-press calls back via the SIM picker.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupedCallRow(
    call: CallLogEntity,
    header: String,
    showHeader: Boolean,
    onOpenCall: (Long) -> Unit
) {
    val launchCall = rememberCallLauncher()
    val interaction = remember { MutableInteractionSource() }
    val name = call.contactNameSnapshot?.takeIf { it.isNotBlank() } ?: call.rawNumber
    val missed = call.callType == CallType.MISSED || call.callType == CallType.REJECTED
    Column {
        if (showHeader) {
            Text(
                header.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().pressScale(interaction)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { onOpenCall(call.id) },
                    onLongClick = {
                        if (call.rawNumber.isNotBlank()) {
                            launchCall(call.rawNumber, call.contactId)
                        }
                    }
                )
                .padding(horizontal = 4.dp, vertical = 7.dp)
        ) {
            CairnAvatar(name, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (missed) CairnColors.danger
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        callTypeIcon(call.callType),
                        contentDescription = callTypeLabel(call.callType),
                        tint = callTypeColor(call.callType),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    val duration = PhoneGrouping.formatDuration(call.durationSeconds)
                    Text(
                        buildString {
                            append(callTypeLabel(call.callType))
                            append(" · ")
                            append(PhoneGrouping.formatCallTime(call.timestampEpoch))
                            if (duration.isNotEmpty()) { append(" · "); append(duration) }
                            if (call.rawNumber.isNotBlank() && call.rawNumber != name) {
                                append(" · "); append(call.rawNumber)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
