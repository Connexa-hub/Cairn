package com.cairn.app.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.cairn.app.ui.components.formatDuration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(onBack: () -> Unit, viewModel: DashboardViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistics") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        if (uiState.loading && uiState.stats == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (uiState.stats == null) {
            Box(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load statistics", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        uiState.error ?: "Something went wrong.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = viewModel::refresh) { Text("Retry") }
                }
            }
            return@Scaffold
        }
        val stats = uiState.stats!!
        val oldest = stats.oldestRecordEpoch?.let {
            DateTimeFormatter.ofPattern("MMM yyyy").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
        } ?: "—"

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            if (uiState.error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            uiState.error ?: "",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::refresh) { Text("Retry") }
                    }
                }
            }
            items(
                listOf(
                    "Total archived calls" to stats.totalCalls.toString(),
                    "Oldest record" to oldest,
                    "Most contacted" to (uiState.mostContactedName ?: "—"),
                    "Longest call" to (stats.longestCall?.let { formatDuration(it.durationSeconds) } ?: "—"),
                    "Average duration" to formatDuration(stats.averageDurationSeconds.toInt()),
                    "Total talk time" to formatDuration(stats.totalDurationSeconds.toInt())
                )
            ) { (label, value) ->
                StatCard(label, value)
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                MonthlyActivitySection(stats.monthlyActivity.map { it.period to it.cnt })
            }
        }
    }
}

@Composable
private fun MonthlyActivitySection(monthlyActivity: List<Pair<String, Int>>) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Monthly activity", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        if (monthlyActivity.isEmpty()) {
            Text(
                "No calls archived in the last year yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val maxCount = monthlyActivity.maxOf { it.second }.coerceAtLeast(1)
            monthlyActivity.forEach { (period, count) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        formatPeriod(period),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(80.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .fillMaxWidth(
                                    (count.toFloat() / maxCount.toFloat()).coerceIn(0.02f, 1f)
                                )
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(48.dp)
                    )
                }
            }
        }
    }
}

private fun formatPeriod(period: String): String = try {
    YearMonth.parse(period).format(DateTimeFormatter.ofPattern("MMM yyyy"))
} catch (e: Exception) {
    period
}

@Composable
private fun StatCard(label: String, value: String) {
    Card(shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
