package com.cairn.app.ui.screens.archive

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.ui.components.CallRow

private val TypeFilters: List<Pair<CallType?, String>> = listOf(
    null to "All",
    CallType.INCOMING to "Incoming",
    CallType.OUTGOING to "Outgoing",
    CallType.MISSED to "Missed",
    CallType.REJECTED to "Rejected",
    CallType.BLOCKED to "Blocked"
)

/**
 * Raw, filterable view over the entire archive — browse everything,
 * narrowed by call type and/or year.
 */
@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Archive Explorer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(TypeFilters) { (type, label) ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { viewModel.setType(type) },
                        label = { Text(label) }
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedYear == null,
                        onClick = { viewModel.setYear(null) },
                        label = { Text("All years") }
                    )
                }
                items(availableYears) { year ->
                    FilterChip(
                        selected = selectedYear == year.toIntOrNull(),
                        onClick = { viewModel.setYear(year.toIntOrNull()) },
                        label = { Text(year) }
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            when {
                calls.loadState.refresh is LoadState.Loading && calls.itemCount == 0 -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                calls.itemCount == 0 -> {
                    Box(
                        Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No calls match", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Try a different type or year — or archive more calls first.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(calls.itemCount) { index ->
                            calls[index]?.let { call ->
                                CallRow(call = call, onClick = { onOpenCall(call.id) })
                            }
                        }
                    }
                }
            }
        }
    }
}
