package com.cairn.app.ui.screens.timeline

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnKeypad
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.MiniBadge
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.RecentsSwipe
import com.cairn.app.ui.components.SearchSettingsPill
import com.cairn.app.ui.components.SimCallPillRow
import com.cairn.app.ui.components.SwipeAction
import com.cairn.app.ui.components.callTypeColor
import com.cairn.app.ui.components.callTypeIcon
import com.cairn.app.ui.components.callTypeLabel
import com.cairn.app.ui.components.isBlocked
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.components.rememberActiveSims
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.components.rememberPrefsViewModel
import com.cairn.app.ui.screens.dialer.DialerViewModel
import com.cairn.app.ui.screens.dialer.rankDialerMatches
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.Locale

/**
 * Recents, like the stock dialer screenshots but Cairn: greeting header
 * (tap for Home), Search+Settings pill, All | Missed Calls pill tabs,
 * day-grouped rows with SIM/label badges, swipe actions, a long-press
 * options sheet, and a pull-up dialpad sheet with SIM 1 / SIM 2 + WhatsApp.
 *
 * Gestures: tap a row to call back (SIM picker when dual-SIM), info button
 * opens call detail, swipe right calls, swipe left deletes (undo), long
 * press opens every other action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
    onOpenCall: (Long) -> Unit,
    onOpenContact: (Long) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHome: () -> Unit = {},
    onAddContact: (String) -> Unit = {},
    dialpadVisible: Boolean = false,
    onDialpadVisibleChange: (Boolean) -> Unit = {},
    viewModel: TimelineViewModel = hiltViewModel()
) {
    val typeFilter by viewModel.typeFilter.collectAsStateWithLifecycle()
    val history = viewModel.history.collectAsLazyPagingItems()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val prefs = rememberCairnPreferences()
    val prefsViewModel = rememberPrefsViewModel()
    val launchCall = rememberCallLauncher()
    val sims = rememberActiveSims()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var sheetCall by remember { mutableStateOf<CallSummary?>(null) }
    var groupPickCall by remember { mutableStateOf<CallSummary?>(null) }
    var showDialpad by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(dialpadVisible) {
        if (dialpadVisible) showDialpad = true
    }
    fun setDialpad(visible: Boolean) {
        showDialpad = visible
        onDialpadVisibleChange(visible)
    }

    fun deleteWithUndo(call: CallSummary) {
        viewModel.deleteCall(call.id) { entity ->
            scope.launch {
                val result = snackbar.showSnackbar(
                    message = "Deleted call with ${call.displayName}",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed && entity != null) {
                    viewModel.restoreCall(entity)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
                // Greeting + title + Search/Settings pill.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenHome)
                    ) {
                        val greeting = when (LocalTime.now().hour) {
                            in 5..11 -> "Good morning"
                            in 12..16 -> "Good afternoon"
                            in 17..21 -> "Good evening"
                            else -> "Hello"
                        }
                        Text(
                            "$greeting · Cairn".uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text("Recents", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "Every call, kept forever. Tap the greeting for Home.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SearchSettingsPill(
                        onSearch = onOpenSearch,
                        onSettings = onOpenSettings,
                        settingsDescription = "Call settings"
                    )
                }

                Spacer(Modifier.height(16.dp))
                PillTabs(
                    tabs = listOf("All", "Missed Calls"),
                    selectedIndex = if (typeFilter == CallType.MISSED) 1 else 0,
                    onSelect = {
                        viewModel.setTypeFilter(if (it == 1) CallType.MISSED else null)
                    },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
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
                                    title = if (typeFilter == CallType.MISSED) {
                                        "No missed calls"
                                    } else {
                                        "No calls yet"
                                    },
                                    message = if (typeFilter == CallType.MISSED) {
                                        "You're all caught up."
                                    } else {
                                        "Your archived call history will appear here, grouped by day."
                                    },
                                    actionLabel = if (typeFilter != null) "Show all calls" else "Open dialpad",
                                    onAction = if (typeFilter != null) {
                                        { viewModel.setTypeFilter(null) }
                                    } else {
                                        { setDialpad(true) }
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
                                        RecentRow(
                                            call = call,
                                            blocked = isBlocked(call.rawNumber, prefs.blockedNumbers),
                                            onCall = {
                                                launchCall(call.rawNumber, call.contactId)
                                            },
                                            onInfo = { onOpenCall(call.id) },
                                            onLongPress = {
                                                haptics.performHapticFeedback(
                                                    HapticFeedbackType.LongPress
                                                )
                                                sheetCall = call
                                            },
                                            onDelete = { deleteWithUndo(call) },
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                    null -> Box(
                                        Modifier.fillMaxWidth().height(76.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Box(
                                            Modifier.size(58.dp).background(
                                                MaterialTheme.colorScheme.surfaceVariant,
                                                CircleShape
                                            )
                                        )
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
                            item(key = "bottom-spacer") { Spacer(Modifier.height(72.dp)) }
                        }
                    }
                }
            }

            // Pull-up dialpad affordance: drag handle above the bottom pill.
            var dragTotal by remember { mutableFloatStateOf(0f) }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onDragEnd = { if (dragTotal < -40f) setDialpad(true) },
                            onVerticalDrag = { change, amount ->
                                dragTotal += amount
                                change.consume()
                            }
                        )
                    }
                    .clickable { setDialpad(true) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Pull up dialpad",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Dialpad",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // ---- Long-press options sheet ----
    sheetCall?.let { call ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetCall = null },
            sheetState = sheetState
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CairnAvatar(call.displayName, call.photoUri, size = 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            call.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            call.rawNumber,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                fun dismiss() { sheetCall = null }
                if (sims.size >= 2) {
                    sims.take(2).forEach { sim ->
                        SheetOption(Icons.Filled.Call, "Call with ${sim.label}") {
                            dismiss()
                            CallActions.placeCall(context, call.rawNumber, sim.slot)
                        }
                    }
                } else {
                    SheetOption(Icons.Filled.Call, "Call") {
                        dismiss()
                        launchCall(call.rawNumber, call.contactId)
                    }
                }
                val whatsappInstalled = remember(context) {
                    CallActions.isWhatsAppInstalled(context)
                }
                if (prefs.whatsappEnhancement && whatsappInstalled) {
                    SheetOption(Icons.AutoMirrored.Filled.Chat, "WhatsApp") {
                        dismiss()
                        CallActions.openWhatsApp(context, call.rawNumber)
                    }
                }
                SheetOption(Icons.Filled.ChatBubble, "Message") {
                    dismiss()
                    CallActions.sendMessage(context, call.rawNumber)
                }
                call.contactId?.let { contactId ->
                    SheetOption(Icons.Filled.Person, "View contact") {
                        dismiss()
                        onOpenContact(contactId)
                    }
                    SheetOption(
                        Icons.Filled.Star,
                        if (call.isFavorite) "Remove from favorites" else "Add to favorites"
                    ) {
                        dismiss()
                        viewModel.setFavorite(contactId, !call.isFavorite)
                    }
                    SheetOption(Icons.Filled.Groups, "Add to group") {
                        sheetCall = null
                        groupPickCall = call
                    }
                }
                if (call.contactId == null) {
                    SheetOption(Icons.Filled.PersonAdd, "Add to contacts") {
                        dismiss()
                        onAddContact(call.rawNumber)
                    }
                }
                SheetOption(Icons.Filled.ContentCopy, "Copy number") {
                    dismiss()
                    clipboard.setText(AnnotatedString(call.rawNumber))
                    scope.launch { snackbar.showSnackbar("Number copied") }
                }
                val blocked = isBlocked(call.rawNumber, prefs.blockedNumbers)
                SheetOption(
                    Icons.Filled.Block,
                    if (blocked) "Unblock number" else "Block number",
                    danger = !blocked
                ) {
                    dismiss()
                    prefsViewModel.setBlocked(call.rawNumber, !blocked)
                    scope.launch {
                        snackbar.showSnackbar(
                            if (blocked) "Number unblocked" else "Number blocked"
                        )
                    }
                }
                SheetOption(Icons.Filled.Delete, "Delete from history", danger = true) {
                    dismiss()
                    deleteWithUndo(call)
                }
            }
        }
    }

    // ---- Add-to-group picker ----
    groupPickCall?.let { call ->
        val contactId = call.contactId
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { groupPickCall = null },
            sheetState = sheetState
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Add to group", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                if (groups.isEmpty()) {
                    Text(
                        "No groups yet — create one from the contact editor or Groups.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                groups.forEach { group ->
                    SheetOption(Icons.Filled.Groups, group.name) {
                        groupPickCall = null
                        if (contactId != null) {
                            viewModel.addToGroup(contactId, group.name)
                            scope.launch {
                                snackbar.showSnackbar("Added to ${group.name}")
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Pull-up dialpad sheet ----
    if (showDialpad) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { setDialpad(false) },
            sheetState = sheetState
        ) {
            DialpadSheetContent(
                onCall = { number, simSlot ->
                    setDialpad(false)
                    if (simSlot == null) launchCall(number, null)
                    else CallActions.placeCall(context, number, simSlot)
                },
                onCallContact = { number, contactId ->
                    setDialpad(false)
                    launchCall(number, contactId)
                },
                onAddContact = { number ->
                    setDialpad(false)
                    onAddContact(number)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentRow(
    call: CallSummary,
    blocked: Boolean,
    onCall: () -> Unit,
    onInfo: () -> Unit,
    onLongPress: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    if (RecentsSwipe.actionFor(startToEnd = true) == SwipeAction.CALL) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCall()
                    }
                    false // row stays; the call UI takes over
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    if (RecentsSwipe.actionFor(startToEnd = false) == SwipeAction.DELETE) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    }
                    false // paging refresh removes it; undo restores it
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
        positionalThreshold = { distance -> distance * 0.35f }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isCall = direction == SwipeToDismissBoxValue.StartToEnd
            val scale by animateFloatAsState(
                if (direction == SwipeToDismissBoxValue.Settled) 0.7f else 1.15f,
                label = "swipeIconScale"
            )
            Box(
                Modifier.fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        when (direction) {
                            SwipeToDismissBoxValue.StartToEnd -> CairnColors.green
                            SwipeToDismissBoxValue.EndToStart -> CairnColors.danger
                            SwipeToDismissBoxValue.Settled -> Color.Transparent
                        }
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (isCall) Alignment.CenterStart
                else Alignment.CenterEnd
            ) {
                if (direction != SwipeToDismissBoxValue.Settled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (isCall) Icons.Filled.Call else Icons.Filled.Delete,
                            contentDescription = if (isCall) "Call" else "Delete",
                            tint = if (isCall) Color.Black else Color.White,
                            modifier = Modifier.size(26.dp).scale(scale)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (isCall) "Call" else "Delete",
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isCall) Color.Black else Color.White
                        )
                    }
                }
            }
        }
    ) {
        val interaction = remember { MutableInteractionSource() }
        val missed = call.callType == CallType.MISSED || call.callType == CallType.REJECTED
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .pressScale(interaction)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onCall,
                    onLongClick = onLongPress
                )
                .padding(horizontal = 4.dp, vertical = 9.dp)
        ) {
            CairnAvatar(call.displayName, call.photoUri, size = 58.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    call.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (missed) CairnColors.danger
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        callTypeIcon(call.callType),
                        contentDescription = callTypeLabel(call.callType),
                        tint = callTypeColor(call.callType),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        buildString {
                            append(callTypeLabel(call.callType))
                            val duration = PhoneGrouping.formatDuration(call.durationSeconds)
                            if (duration.isNotEmpty()) append(" · $duration")
                            if (call.rawNumber.isNotBlank() &&
                                call.rawNumber != call.displayName
                            ) {
                                append(" · ${call.rawNumber}")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                val badges = buildList {
                    val sim = call.simLabel?.takeIf { it.isNotBlank() }
                        ?: call.simSlot?.let { "SIM ${it + 1}" }
                    if (sim != null) add(sim to true)
                    call.contactLabel?.takeIf { it.isNotBlank() }?.let {
                        add(it.replaceFirstChar { ch -> ch.uppercase() } to false)
                    }
                    if (blocked) add("Blocked" to false)
                    if (call.isFavorite) add("Favorite" to false)
                }
                if (badges.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        badges.forEach { (text, emphasized) ->
                            MiniBadge(text, emphasized = emphasized)
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    PhoneGrouping.formatCallTime(call.timestampEpoch),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (missed) CairnColors.danger
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    PhoneGrouping.formatCallDateTime(call.timestampEpoch)
                        .substringBefore(" ·"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.size(42.dp).clickable(onClick = onInfo)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = "Call details for ${call.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetOption(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp)
    ) {
        Icon(
            icon, contentDescription = null,
            tint = if (danger) CairnColors.danger else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (danger) CairnColors.danger else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Pull-up dialpad: T9 matches, keypad, SIM 1 / SIM 2 + WhatsApp pill. */
@Composable
private fun DialpadSheetContent(
    onCall: (number: String, simSlot: Int?) -> Unit,
    onCallContact: (number: String, contactId: Long) -> Unit,
    onAddContact: (String) -> Unit,
    dialerViewModel: DialerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val entries by dialerViewModel.entries.collectAsStateWithLifecycle()
    var number by rememberSaveable { mutableStateOf("") }
    val matches = remember(entries, number) {
        if (number.count { it.isDigit() } >= 2) {
            rankDialerMatches(entries, number, limit = 4)
        } else {
            emptyList()
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                number.ifEmpty { "Enter number" },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (number.isEmpty()) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (number.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                    modifier = Modifier.size(46.dp).combinedClickable(
                        onClick = { number = number.dropLast(1) },
                        onLongClick = { number = "" }
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = "Delete digit. Long-press to clear."
                        )
                    }
                }
            }
        }

        if (matches.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 220.dp)) {
                matches.forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { number = entry.number }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        CairnAvatar(entry.name, entry.photoUri, size = 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                entry.number,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = CairnColors.green, shape = CircleShape,
                            modifier = Modifier.size(44.dp).clickable {
                                onCallContact(entry.number, entry.contactId)
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Call,
                                    contentDescription = "Call ${entry.name}",
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        CairnKeypad(
            keySize = 66.dp,
            onKey = { key ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (number.length < 32) number += key
            },
            onZeroLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (number.isEmpty()) number = "+"
                else if (number.length < 32) number += "+"
            }
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (number.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                    modifier = Modifier.size(58.dp).clickable { onAddContact(number) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.PersonAdd,
                            contentDescription = "Add $number as a contact",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                    modifier = Modifier.size(58.dp).clickable {
                        CallActions.sendMessage(context, number)
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.ChatBubble,
                            contentDescription = "Message $number"
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
            }
            Box(Modifier.weight(1f)) {
                SimCallPillRow(
                    number = number,
                    onCall = { simSlot -> onCall(number, simSlot) }
                )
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
