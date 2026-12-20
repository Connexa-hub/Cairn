package com.cairn.app.ui.screens.archive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.data.local.dao.CatalogEntry
import com.cairn.app.domain.RecentsGrouping
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.CallHistoryRow
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.theme.CairnColors
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private val TypeFilters: List<Pair<CallType?, String>> = listOf(
    null to "All",
    CallType.INCOMING to "Incoming",
    CallType.OUTGOING to "Outgoing",
    CallType.MISSED to "Missed",
    CallType.REJECTED to "Rejected",
    CallType.BLOCKED to "Blocked"
)

/**
 * The call archive. "Catalog" (default, v1.6.0) lists every number with
 * its exact missed/incoming/outgoing split — tap one for its day/week/
 * month/year insights. "All calls" keeps the browsable archive with
 * pill filters for type and year.
 */
@Composable
fun ArchiveExplorerScreen(
    onBack: () -> Unit,
    onOpenCall: (Long) -> Unit,
    viewModel: ArchiveExplorerViewModel = hiltViewModel()
) {
    val calls = viewModel.calls.collectAsLazyPagingItems()
    val selectedType by viewModel.selectedType.collectAsStateWithLifecycle()
    val selectedYear by viewModel.selectedYear.collectAsStateWithLifecycle()
    val availableYears by viewModel.availableYears.collectAsStateWithLifecycle()
    val totalCalls by viewModel.totalCalls.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val catalogQuery by viewModel.catalogQuery.collectAsStateWithLifecycle()
    val catalogSort by viewModel.catalogSort.collectAsStateWithLifecycle()
    var showCatalog by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current

    val filtersActive = selectedType != null || selectedYear != null
    val typeIndex = TypeFilters.indexOfFirst { it.first == selectedType }.coerceAtLeast(0)
    val yearTabs = listOf("All years") + availableYears
    val yearIndex = if (selectedYear == null) 0
    else (availableYears.indexOf(selectedYear.toString()) + 1).coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        CairnHeader(
            title = "Archive",
            subtitle = "Every number, every call — kept forever.",
            onBack = onBack
        )
        Spacer(Modifier.height(20.dp))
        ArchiveStatsHeader(
            totalCalls = totalCalls,
            availableYears = availableYears,
            activeFilterLabel = buildString {
                append(TypeFilters[typeIndex].second)
                if (selectedYear != null) append(" · $selectedYear")
            }
        )
        Spacer(Modifier.height(16.dp))
        PillTabs(
            tabs = listOf("Catalog", "All calls"),
            selectedIndex = if (showCatalog) 0 else 1,
            onSelect = { showCatalog = it == 0 }
        )
        Spacer(Modifier.height(14.dp))
        if (showCatalog) {
            CatalogContent(
                entries = catalog,
                query = catalogQuery,
                sort = catalogSort,
                onQueryChange = viewModel::setCatalogQuery,
                onSortChange = viewModel::setCatalogSort,
                onOpenEntry = { onOpenCall(it.latestCallId) }
            )
            return@Column
        }
        PillTabs(
            tabs = TypeFilters.map { it.second },
            selectedIndex = typeIndex,
            onSelect = { viewModel.setType(TypeFilters[it].first) }
        )
        if (availableYears.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            PillTabs(
                tabs = yearTabs,
                selectedIndex = yearIndex,
                onSelect = { index ->
                    viewModel.setYear(
                        if (index == 0) null else availableYears[index - 1].toIntOrNull()
                    )
                }
            )
        }
        Spacer(Modifier.height(10.dp))

        when {
            calls.loadState.refresh is LoadState.Loading && calls.itemCount == 0 -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CairnColors.green)
                }
            }
            calls.itemCount == 0 -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    EmptyState(
                        icon = Icons.Filled.Archive,
                        title = if (filtersActive) "Nothing in this slice"
                        else "The archive is empty",
                        message = if (filtersActive) {
                            "No ${TypeFilters[typeIndex].second.lowercase()} calls" +
                                (selectedYear?.let { " in $it" } ?: "") +
                                ". Widen the filters and they'll come back."
                        } else {
                            "Once Cairn archives your call log, every call " +
                                "you've ever made will live here."
                        },
                        actionLabel = if (filtersActive) "Clear filters" else null,
                        onAction = if (filtersActive) viewModel::clearFilters else null
                    )
                }
            }
            else -> {
                val today = LocalDate.now()
                val zone = ZoneId.systemDefault()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
                ) {
                    items(calls.itemCount, key = { index ->
                        calls.peek(index)?.id?.let { "call-$it" } ?: "call-index-$index"
                    }) { index ->
                        val call = calls[index]
                        if (call != null) {
                            val header = PhoneGrouping.historyHeader(
                                call.timestampEpoch, today, zone
                            )
                            val previous = if (index > 0) calls.peek(index - 1) else null
                            val showHeader = previous == null ||
                                PhoneGrouping.historyHeader(
                                    previous.timestampEpoch, today, zone
                                ) != header
                            Column {
                                if (showHeader) {
                                    Text(
                                        header.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                                    )
                                }
                                CallHistoryRow(
                                    name = call.contactNameSnapshot
                                        ?.takeIf { it.isNotBlank() } ?: call.rawNumber,
                                    number = call.rawNumber,
                                    type = call.callType,
                                    timestampEpoch = call.timestampEpoch,
                                    durationSeconds = call.durationSeconds,
                                    onClick = { onOpenCall(call.id) },
                                    onCallBack = {
                                        CallActions.placeCall(context, call.rawNumber)
                                    }
                                )
                            }
                        }
                    }
                    if (calls.loadState.append is LoadState.Loading) {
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
            }
        }
    }
}

/** Black hero strip: archive size huge, span and current slice as pills. */
@Composable
private fun ArchiveStatsHeader(
    totalCalls: Long,
    availableYears: List<String>,
    activeFilterLabel: String
) {
    Surface(
        color = Color.Black,
        shape = RoundedCornerShape(32.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(
                "CALLS IN YOUR ARCHIVE",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.6f)
            )
            Text(
                NumberFormat.getIntegerInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(totalCalls),
                style = MaterialTheme.typography.displayMedium,
                color = CairnColors.green,
                maxLines = 1
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (availableYears.isNotEmpty()) {
                    val span = if (availableYears.size == 1) availableYears.first()
                    else "${availableYears.min()} – ${availableYears.max()}"
                    HeaderChip(span)
                }
                HeaderChip("Showing: $activeFilterLabel", green = true)
            }
        }
    }
}

@Composable
private fun HeaderChip(text: String, green: Boolean = false) {
    Surface(
        color = if (green) CairnColors.green else Color.White.copy(alpha = 0.14f),
        shape = CircleShape
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (green) Color.Black else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}


@Composable
private fun CatalogContent(
    entries: List<CatalogEntry>,
    query: String,
    sort: CatalogSort,
    onQueryChange: (String) -> Unit,
    onSortChange: (CatalogSort) -> Unit,
    onOpenEntry: (CatalogEntry) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search name or number") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(10.dp))
    PillTabs(
        tabs = listOf("Most recent", "Most calls", "Most missed"),
        selectedIndex = when (sort) {
            CatalogSort.MOST_RECENT -> 0
            CatalogSort.MOST_CALLS -> 1
            CatalogSort.MOST_MISSED -> 2
        },
        onSelect = {
            onSortChange(
                when (it) {
                    1 -> CatalogSort.MOST_CALLS
                    2 -> CatalogSort.MOST_MISSED
                    else -> CatalogSort.MOST_RECENT
                }
            )
        }
    )
    Spacer(Modifier.height(8.dp))
    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            EmptyState(
                icon = Icons.Filled.Archive,
                title = if (query.isBlank()) "The archive is empty"
                else "No number matches",
                message = if (query.isBlank()) {
                    "Once Cairn archives your call log, every number " +
                        "will be cataloged here."
                } else {
                    "Try another name or number."
                }
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
    ) {
        items(entries, key = { "catalog-${it.groupKey}" }) { entry ->
            CatalogRow(entry = entry, onClick = { onOpenEntry(entry) })
        }
    }
}

@Composable
private fun CatalogRow(entry: CatalogEntry, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp)
    ) {
        CairnAvatar(name = entry.displayName, photoUri = entry.photoUri, size = 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    if (entry.rawNumber.isNotBlank() &&
                        entry.rawNumber != entry.displayName
                    ) {
                        append(entry.rawNumber)
                        append(" · ")
                    }
                    append("In ${entry.incomingCount}")
                    append(" · Out ${entry.outgoingCount}")
                    append(" · Missed ${entry.missedCount}")
                    if (entry.rejectedCount > 0) {
                        append(" · Rejected ${entry.rejectedCount}")
                    }
                    if (entry.blockedCount > 0) {
                        append(" · Blocked ${entry.blockedCount}")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "Last call " + RecentsGrouping.dayLabel(
                    RecentsGrouping.dayKey(entry.lastTimestampEpoch)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                entry.totalCount.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                if (entry.totalCount == 1) "call" else "calls",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
