package com.cairn.app.ui.screens.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CallHistoryRow
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors

private val HistoryTabs: List<Pair<String, CallType?>> = listOf(
    "All" to null,
    "Missed" to CallType.MISSED,
    "Incoming" to CallType.INCOMING,
    "Outgoing" to CallType.OUTGOING
)

/**
 * Call history as a real phone app shows it: huge header, missed-call stat,
 * pill type filters, and day-grouped rows (Today / Yesterday / weekday /
 * date) over the paged archive, each with one-tap call-back.
 */
@Composable
fun TimelineScreen(
    onOpenCall: (Long) -> Unit,
    onOpenContact: (Long) -> Unit,
    viewModel: TimelineViewModel = hiltViewModel()
) {
    val typeFilter by viewModel.typeFilter.collectAsStateWithLifecycle()
    val missedToday by viewModel.missedToday.collectAsStateWithLifecycle()
    val missedThisWeek by viewModel.missedThisWeek.collectAsStateWithLifecycle()
    val history = viewModel.history.collectAsLazyPagingItems()
    val context = LocalContext.current

    val selectedTab = HistoryTabs.indexOfFirst { it.second == typeFilter }.coerceAtLeast(0)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(top = 16.dp)
        ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("History", style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Every call, kept forever.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (missedToday > 0 || missedThisWeek > 0) {
                    Spacer(Modifier.height(14.dp))
                    MissedStatPill(
                        missedToday = missedToday,
                        missedThisWeek = missedThisWeek,
                        selected = typeFilter == CallType.MISSED,
                        onClick = { viewModel.setTypeFilter(CallType.MISSED) }
                    )
                }

                Spacer(Modifier.height(16.dp))
                PillTabs(
                    tabs = HistoryTabs.map { it.first },
                    selectedIndex = selectedTab,
                    onSelect = { viewModel.setTypeFilter(HistoryTabs[it].second) }
                )
            }
            Spacer(Modifier.height(8.dp))

            val refresh = history.loadState.refresh
            when {
                refresh is LoadState.Loading && history.itemCount == 0 -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                refresh is LoadState.Error && history.itemCount == 0 -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            EmptyState(
                                icon = Icons.Filled.History,
                                title = "Couldn't load your history",
                                message = refresh.error.message
                                    ?: "Something went wrong reading the archive.",
                                actionLabel = "Try again",
                                onAction = { history.retry() }
                            )
                        }
                    }
                }
                history.itemCount == 0 -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            EmptyState(
                                icon = if (typeFilter == CallType.MISSED) {
                                    Icons.AutoMirrored.Filled.CallMissed
                                } else {
                                    Icons.Filled.History
                                },
                                title = when (typeFilter) {
                                    null -> "No calls yet"
                                    CallType.MISSED -> "No missed calls"
                                    CallType.INCOMING -> "No incoming calls"
                                    CallType.OUTGOING -> "No outgoing calls"
                                    else -> "Nothing here"
                                },
                                message = if (typeFilter == null) {
                                    "Your archived call history will appear here, grouped by day."
                                } else {
                                    "Nothing in this filter yet — try All to see everything."
                                },
                                actionLabel = if (typeFilter != null) "Show all calls" else null,
                                onAction = if (typeFilter != null) {
                                    { viewModel.setTypeFilter(null) }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)
                    ) {
                        items(
                            count = history.itemCount,
                            key = history.itemKey { it.key },
                            contentType = { index ->
                                when (history.peek(index)) {
                                    is HistoryItem.Header -> "header"
                                    else -> "call"
                                }
                            }
                        ) { index ->
                            when (val item = history[index]) {
                                is HistoryItem.Header -> DayHeader(item.label)
                                is HistoryItem.Call -> {
                                    val call = item.summary
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.animateItem()
                                    ) {
                                        Box(Modifier.weight(1f)) {
                                            CallHistoryRow(
                                                name = call.displayName,
                                                number = call.rawNumber,
                                                type = call.callType,
                                                timestampEpoch = call.timestampEpoch,
                                                durationSeconds = call.durationSeconds,
                                                photoUri = call.photoUri,
                                                onClick = { onOpenCall(call.id) },
                                                onCallBack = call.rawNumber
                                                    .takeIf { it.isNotBlank() }
                                                    ?.let { number ->
                                                        { CallActions.placeCall(context, number) }
                                                    }
                                            )
                                        }
                                        call.contactId?.let { contactId ->
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = CircleShape,
                                                modifier = Modifier.size(42.dp)
                                                    .clickable { onOpenContact(contactId) }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Filled.Person,
                                                        contentDescription = "View ${call.displayName}",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(21.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                null -> {
                                    // Placeholder while a page loads.
                                    Box(
                                        Modifier.fillMaxWidth().height(76.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Box(
                                            Modifier.size(58.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.surfaceVariant,
                                                    CircleShape
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        if (history.loadState.append is LoadState.Loading) {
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
                        if (history.loadState.append is LoadState.Error) {
                            item(key = "append-error") {
                                EmptyState(
                                    icon = Icons.Filled.History,
                                    title = "Couldn't load more calls",
                                    message = "Check the archive and try again.",
                                    actionLabel = "Retry",
                                    onAction = { history.retry() }
                                )
                            }
                        }
                        item(key = "bottom-spacer") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(label: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = if (label == "Today") MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
        Box(
            Modifier.weight(1f).height(2.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
        )
    }
}

@Composable
private fun MissedStatPill(
    missedToday: Int,
    missedThisWeek: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = if (selected) CairnColors.danger else MaterialTheme.colorScheme.errorContainer,
        shape = CircleShape,
        modifier = Modifier.pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.CallMissed,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(9.dp))
            Text(
                when {
                    missedToday > 0 ->
                        "$missedToday missed today" +
                            if (missedThisWeek > missedToday) " · $missedThisWeek this week" else ""
                    else -> "$missedThisWeek missed this week"
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
