package com.cairn.app.ui.screens.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.PeriodCount
import com.cairn.app.data.repository.DashboardStats
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Stats with swagger: one huge green hero number, chunky stat cards, an
 * animated monthly bar chart, yearly rhythm, your most-contacted person
 * and plain-English insights — all drawn in Compose, no chart library.
 */
@Composable
fun DashboardScreen(
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "header") {
            CairnHeader(
                title = "Your stats",
                subtitle = "Every call you've ever made, counted.",
                onBack = onBack,
                trailing = {
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp).pressScale(interaction)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = onOpenSettings
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = "Settings",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            )
        }

        val stats = uiState.stats
        when {
            uiState.loading && stats == null -> item(key = "loading") {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = CairnColors.green)
                }
            }
            stats == null -> item(key = "error") {
                EmptyState(
                    icon = Icons.Filled.CloudOff,
                    title = "Couldn't load your stats",
                    message = uiState.error ?: "Something went wrong reading the archive.",
                    actionLabel = "Try again",
                    onAction = viewModel::refresh
                )
            }
            stats == null || stats.totalCalls == 0L -> item(key = "empty") {
                EmptyState(
                    icon = Icons.Filled.BarChart,
                    title = "No stats yet",
                    message = "Archive some calls and this page turns into the " +
                        "story of your phone life — busiest months, longest " +
                        "chats, the people you call most.",
                    actionLabel = "Check permissions",
                    onAction = onOpenSettings
                )
            }
            else -> {
                if (uiState.error != null) {
                    item(key = "stale-error") {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    uiState.error ?: "",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "Retry",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.clip(CircleShape)
                                        .clickable(onClick = viewModel::refresh)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
                item(key = "hero") { HeroCard(stats) }
                item(key = "stat-grid") { StatGrid(uiState, stats) }
                item(key = "monthly") { MonthlyChart(stats.monthlyActivity) }
                if (stats.yearlyActivity.isNotEmpty()) {
                    item(key = "yearly") { YearlyBars(stats.yearlyActivity) }
                }
                uiState.mostContacted?.let { person ->
                    item(key = "most-contacted") {
                        MostContactedCard(
                            name = person.displayName,
                            photoUri = person.photoUri,
                            callCount = person.callCount,
                            onOpen = { onOpenContact(person.id) },
                            onCall = person.primaryNumber?.let { number ->
                                { CallActions.placeCall(context, number) }
                            }
                        )
                    }
                }
                stats.longestCall?.let { longest ->
                    item(key = "longest") {
                        LongestCallCard(
                            name = longest.contactNameSnapshot?.takeIf { it.isNotBlank() }
                                ?: longest.rawNumber,
                            durationSeconds = longest.durationSeconds,
                            timestampEpoch = longest.timestampEpoch,
                            onCallBack = { CallActions.placeCall(context, longest.rawNumber) }
                        )
                    }
                }
                item(key = "insights") { Insights(uiState, stats) }
            }
        }
    }
}

@Composable
private fun HeroCard(stats: DashboardStats) {
    val since = stats.oldestRecordEpoch?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMMM yyyy", androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))
    }
    Surface(
        color = CairnColors.green,
        shape = RoundedCornerShape(36.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(26.dp)) {
            Text(
                "CALLS ARCHIVED",
                style = MaterialTheme.typography.labelSmall,
                color = Color.Black.copy(alpha = 0.65f)
            )
            Text(
                formatCount(stats.totalCalls),
                style = MaterialTheme.typography.displayLarge,
                color = Color.Black,
                maxLines = 1
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (since != null) HeroChip("Since $since")
                HeroChip("${formatTalkTime(stats.totalDurationSeconds)} of talk time")
            }
        }
    }
}

@Composable
private fun HeroChip(text: String) {
    Surface(color = Color.Black, shape = CircleShape) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun StatGrid(uiState: DashboardUiState, stats: DashboardStats) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BigStatCard(
                icon = Icons.Filled.Schedule,
                iconColor = CairnColors.green,
                value = formatTalkTime(stats.totalDurationSeconds),
                label = "Total talk time",
                modifier = Modifier.weight(1f)
            )
            BigStatCard(
                icon = Icons.Filled.People,
                iconColor = CairnColors.blue,
                value = formatCount(uiState.contactCount.toLong()),
                label = "Contacts",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BigStatCard(
                icon = Icons.AutoMirrored.Filled.CallMissed,
                iconColor = CairnColors.danger,
                value = formatCount(uiState.missedTotal.toLong()),
                label = "Missed calls",
                modifier = Modifier.weight(1f)
            )
            BigStatCard(
                icon = Icons.Filled.Timer,
                iconColor = CairnColors.amber,
                value = PhoneGrouping.formatDuration(stats.averageDurationSeconds.roundToInt())
                    .ifEmpty { "0s" },
                label = "Average call",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BigStatCard(
    icon: ImageVector,
    iconColor: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(20.dp)) {
            Surface(color = iconColor.copy(alpha = 0.18f), shape = CircleShape, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(23.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Last 12 months as animated green bars; gaps are filled with zeroes. */
@Composable
private fun MonthlyChart(monthlyActivity: List<PeriodCount>) {
    val byPeriod = remember(monthlyActivity) { monthlyActivity.associate { it.period to it.cnt } }
    val months = remember {
        val current = YearMonth.now()
        (11 downTo 0).map { current.minusMonths(it.toLong()) }
    }
    val counts = months.map { byPeriod[it.toString()] ?: 0 }
    val maxCount = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
    val total = counts.sum()

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Monthly activity", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Last 12 months",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(color = CairnColors.green, shape = CircleShape) {
                    Text(
                        "${formatCount(total.toLong())} calls",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            if (total == 0) {
                Text(
                    "Quiet year — no calls archived in the last 12 months.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().height(172.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    months.forEachIndexed { index, month ->
                        MonthBar(
                            label = month.month.getDisplayName(
                                JavaTextStyle.NARROW, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                            ),
                            count = counts[index],
                            fraction = counts[index].toFloat() / maxCount,
                            isPeak = counts[index] == maxCount && counts[index] > 0,
                            delayMs = index * 45,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthBar(
    label: String,
    count: Int,
    fraction: Float,
    isPeak: Boolean,
    delayMs: Int,
    modifier: Modifier = Modifier
) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val animated by animateFloatAsState(
        targetValue = if (started) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 700, delayMillis = delayMs),
        label = "monthBar"
    )
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (count > 0) {
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isPeak) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (isPeak) CairnColors.green
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Box(
                    Modifier.fillMaxWidth()
                        .height((118f * animated).dp.coerceAtLeast(5.dp))
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                        .background(
                            if (count == 0) MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            else CairnColors.green.copy(alpha = 0.35f + 0.65f * fraction)
                        )
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** One animated horizontal bar per year in the archive. */
@Composable
private fun YearlyBars(yearlyActivity: List<PeriodCount>) {
    val years = yearlyActivity.sortedBy { it.period }
    val maxCount = years.maxOfOrNull { it.cnt }?.coerceAtLeast(1) ?: 1
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(22.dp)) {
            Text("Year by year", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            years.forEachIndexed { index, periodCount ->
                YearBar(
                    year = periodCount.period,
                    count = periodCount.cnt,
                    fraction = periodCount.cnt.toFloat() / maxCount,
                    delayMs = index * 70
                )
            }
        }
    }
}

@Composable
private fun YearBar(year: String, count: Int, fraction: Float, delayMs: Int) {
    var started by remember(year) { mutableStateOf(false) }
    LaunchedEffect(year) { started = true }
    val animated by animateFloatAsState(
        targetValue = if (started) fraction else 0f,
        animationSpec = tween(durationMillis = 700, delayMillis = delayMs),
        label = "yearBar"
    )
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(year, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(52.dp))
        Box(
            Modifier.weight(1f).height(16.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        ) {
            Box(
                Modifier.fillMaxWidth(animated.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(CairnColors.green)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            formatCount(count.toLong()),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(64.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun MostContactedCard(
    name: String,
    photoUri: String?,
    callCount: Int,
    onOpen: () -> Unit,
    onCall: (() -> Unit)?
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth().pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = CairnColors.amber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "MOST CONTACTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CairnAvatar(name, photoUri, size = 76.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Surface(color = CairnColors.green, shape = CircleShape) {
                        Text(
                            "${formatCount(callCount.toLong())} calls together",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                if (onCall != null) {
                    Surface(
                        color = CairnColors.green,
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp).clickable(onClick = onCall)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Call,
                                contentDescription = "Call $name",
                                tint = Color.Black,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LongestCallCard(
    name: String,
    durationSeconds: Int,
    timestampEpoch: Long,
    onCallBack: () -> Unit
) {
    Surface(
        color = Color.Black,
        shape = RoundedCornerShape(32.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Whatshot,
                        contentDescription = null,
                        tint = CairnColors.pink,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "LONGEST CALL",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    PhoneGrouping.formatDuration(durationSeconds).ifEmpty { "0s" },
                    style = MaterialTheme.typography.displayMedium,
                    color = Color.White,
                    maxLines = 1
                )
                Text(
                    "$name · ${PhoneGrouping.formatCallDateTime(timestampEpoch)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(14.dp))
            Surface(
                color = CairnColors.green,
                shape = CircleShape,
                modifier = Modifier.size(56.dp).clickable(onClick = onCallBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Call,
                        contentDescription = "Call $name back",
                        tint = Color.Black,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Insights(uiState: DashboardUiState, stats: DashboardStats) {
    val insights = remember(uiState, stats) { buildInsights(uiState, stats) }
    if (insights.isEmpty()) return
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Insights,
                contentDescription = null,
                tint = CairnColors.green,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "INSIGHTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            insights.forEach { insight ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = insight.color.copy(alpha = 0.18f),
                            shape = CircleShape,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    insight.icon,
                                    contentDescription = null,
                                    tint = insight.color,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(insight.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                insight.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class Insight(
    val icon: ImageVector,
    val color: Color,
    val title: String,
    val body: String
)

private fun buildInsights(uiState: DashboardUiState, stats: DashboardStats): List<Insight> {
    val insights = mutableListOf<Insight>()

    stats.monthlyActivity.maxByOrNull { it.cnt }?.takeIf { it.cnt > 0 }?.let { peak ->
        val label = runCatching {
            YearMonth.parse(peak.period)
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
        }.getOrDefault(peak.period)
        insights += Insight(
            Icons.Filled.Whatshot, CairnColors.pink,
            "Busiest month: $label",
            "${formatCount(peak.cnt.toLong())} calls — your phone barely rested."
        )
    }

    if (stats.totalDurationSeconds >= 3600) {
        val days = stats.totalDurationSeconds / 86_400.0
        insights += Insight(
            Icons.Filled.Schedule, CairnColors.green,
            "${formatTalkTime(stats.totalDurationSeconds)} on the phone",
            if (days >= 1) "That's ${"%.1f".format(Locale.getDefault(), days)} full days of conversation."
            else "Every second of it, archived."
        )
    }

    if (stats.totalCalls > 0 && uiState.missedTotal > 0) {
        val percent = (uiState.missedTotal * 100.0 / stats.totalCalls).roundToInt()
        insights += Insight(
            Icons.AutoMirrored.Filled.CallMissed, CairnColors.danger,
            "$percent% of calls went unanswered",
            "${formatCount(uiState.missedTotal.toLong())} missed out of " +
                "${formatCount(stats.totalCalls)} archived."
        )
    }

    stats.oldestRecordEpoch?.let { oldest ->
        val startYear = Instant.ofEpochMilli(oldest).atZone(ZoneId.systemDefault()).year
        val span = LocalDate.now().year - startYear + 1
        if (span > 1) {
            insights += Insight(
                Icons.Filled.History, CairnColors.blue,
                "Your archive spans $span years",
                "From $startYear to today — nothing auto-deleted, ever."
            )
        }
    }

    if (uiState.favoritesCount > 0) {
        insights += Insight(
            Icons.Filled.Star, CairnColors.amber,
            "${uiState.favoritesCount} favorite${if (uiState.favoritesCount == 1) "" else "s"}",
            "The inner circle, one tap from Home."
        )
    }

    return insights
}

private fun formatTalkTime(totalSeconds: Long): String {
    if (totalSeconds <= 0) return "0s"
    val days = totalSeconds / 86_400
    val hours = (totalSeconds % 86_400) / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

private fun formatCount(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)
