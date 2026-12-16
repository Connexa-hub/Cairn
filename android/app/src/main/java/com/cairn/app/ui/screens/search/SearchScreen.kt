package com.cairn.app.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.entity.CallLogEntity
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CallHistoryRow
import com.cairn.app.ui.components.ContactRow
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.SearchPill
import com.cairn.app.ui.components.pressScale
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
 * Instant, forgiving search: autofocused pill, pill filter tabs, people
 * first with one-tap call/message, then grouped call history. Before you
 * type it suggests the people you call most and teaches the query language
 * ("David 2023", "missed calls in March") with tappable examples.
 */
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
    val context = LocalContext.current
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

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val interaction = remember { MutableInteractionSource() }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.size(52.dp).pressScale(interaction)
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
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f).focusRequester(focusRequester)) {
                SearchPill(
                    query = query,
                    onQueryChange = viewModel::onQueryChange,
                    placeholder = "David 2023, missed in March…",
                    autoFocus = true
                )
            }
        }
        AnimatedVisibility(
            visible = searching,
            enter = expandVertically(tween(280)) + fadeIn(tween(280)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(180))
        ) {
            Column {
                Spacer(Modifier.height(16.dp))
                PillTabs(
                    tabs = SearchTabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp)
        ) {
            if (!searching) {
                if (suggested.isNotEmpty()) {
                    item(key = "suggested-header") {
                        SectionLabel("People you call most")
                    }
                    items(suggested, key = { "suggested-${it.id}" }) { contact ->
                        SuggestedContactRow(contact, onOpenContact)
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
                                        tint = CairnColors.green,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(example, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
                if (suggested.isEmpty()) {
                    item(key = "blank-empty") {
                        EmptyState(
                            icon = Icons.Filled.Whatshot,
                            title = "Search your whole phone life",
                            message = "Names, numbers, dates, even \"calls longer " +
                                "than 20 minutes\" — Cairn understands. Your " +
                                "most-called people will appear here too."
                        )
                    }
                }
            } else {
                if (isLoading && callCount == 0 && contactResults.isEmpty()) {
                    item(key = "loading") {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CairnColors.green)
                        }
                    }
                }
                if (showContacts && contactResults.isNotEmpty()) {
                    item(key = "contacts-header") {
                        SectionLabel("Contacts · ${contactResults.size}")
                    }
                    items(contactResults, key = { "contact-${it.id}" }) { contact ->
                        SuggestedContactRow(contact, onOpenContact)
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
                                GroupedCallRow(call, header, showHeader, onOpenCall)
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
                                GroupedCallRow(call, header, showHeader, onOpenCall)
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
                                    color = CairnColors.green,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
                if (nothingFound) {
                    item(key = "no-results") {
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
                            actionLabel = "Clear search",
                            onAction = { viewModel.onQueryChange("") }
                        )
                    }
                }
            }
        }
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

@Composable
private fun SuggestedContactRow(contact: ContactSummary, onOpenContact: (Long) -> Unit) {
    val context = LocalContext.current
    val launchCall = rememberCallLauncher()
    ContactRow(
        name = contact.displayName,
        subtitle = contact.primaryNumber?.let { number ->
            if (contact.callCount > 0) "$number · ${contact.callCount} calls" else number
        } ?: if (contact.isFavorite) "Favorite" else null,
        photoUri = contact.photoUri,
        isFavorite = contact.isFavorite,
        onClick = { onOpenContact(contact.id) },
        onCall = contact.primaryNumber?.let { number ->
            { launchCall(number, contact.id) }
        },
        onMessage = contact.primaryNumber?.let { number ->
            { CallActions.sendMessage(context, number) }
        }
    )
}

@Composable
private fun GroupedCallRow(
    call: CallLogEntity,
    header: String,
    showHeader: Boolean,
    onOpenCall: (Long) -> Unit
) {
    val context = LocalContext.current
    val launchCall = rememberCallLauncher()
    Column {
        if (showHeader) {
            Text(
                header.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
            )
        }
        CallHistoryRow(
            name = call.contactNameSnapshot?.takeIf { it.isNotBlank() } ?: call.rawNumber,
            number = call.rawNumber,
            type = call.callType,
            timestampEpoch = call.timestampEpoch,
            durationSeconds = call.durationSeconds,
            onClick = { onOpenCall(call.id) },
            onCallBack = { launchCall(call.rawNumber, call.contactId) }
        )
    }
}
