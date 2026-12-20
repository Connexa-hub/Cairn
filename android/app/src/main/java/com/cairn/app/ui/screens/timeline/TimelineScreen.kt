package com.cairn.app.ui.screens.timeline

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.cairn.app.data.local.dao.CallSummary
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CombinedSimCallPill
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PlainKeypad
import com.cairn.app.ui.components.RecentsSwipe
import com.cairn.app.ui.components.SearchSettingsPill
import com.cairn.app.ui.components.SwipeAction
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Recents, pixel-faithful to the stock reference: small left title with a
 * tasteful greeting above it (tap for Home), Search+Settings pill top-right,
 * centered All | Missed Calls text tabs with a sliding accent underline,
 * spacious avatar-less rows (call-type arrow, name, SIM badge + label, date,
 * circled-i), and a dialpad sheet that slides up over the lower part of the
 * list with no scrim — toggled from the NavHost bottom-right button.
 *
 * Repeated calls catalog into one row per number + direction + day
 * with a ×N count (v1.6.0 — incoming and outgoing never sum; toggle
 * in Call Settings). Gestures: tap a row (or its circled-i) to open
 * that number's insights, swipe right calls back, swipe left deletes
 * that row's calls only (undo), long press opens every other action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
    onOpenCall: (Long) -> Unit,
    onOpenContact: (Long) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHome: () -> Unit = {},
    onOpenArchive: () -> Unit = {},
    onAddContact: (String) -> Unit = {},
    onAddToExistingContact: (Long, String) -> Unit = { _, _ -> },
    dialpadVisible: Boolean = false,
    onDialpadVisibleChange: (Boolean) -> Unit = {},
    initialDialpad: Boolean = false,
    initialMissed: Boolean = false,
    viewModel: TimelineViewModel = hiltViewModel()
) {
    val typeFilter by viewModel.typeFilter.collectAsStateWithLifecycle()
    val history = viewModel.history.collectAsLazyPagingItems()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val allContacts by viewModel.contacts.collectAsStateWithLifecycle()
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
    var confirmDeleteGroup by remember { mutableStateOf<CallSummary?>(null) }
    var groupPickCall by remember { mutableStateOf<CallSummary?>(null) }
    var addToExistingCall by remember { mutableStateOf<CallSummary?>(null) }
    // NavHost owns the toggle button; sync both ways so tapping it again
    // slides the sheet back down.
    var showDialpad by rememberSaveable { mutableStateOf(false) }
    var dialpadNumber by rememberSaveable { mutableStateOf("") }

    fun setDialpad(visible: Boolean) {
        showDialpad = visible
        onDialpadVisibleChange(visible)
    }

    LaunchedEffect(dialpadVisible) { showDialpad = dialpadVisible }

    // Dialpad behaviour (2026-12-20): scrolling the number list slides
    // the pad down out of the way; back closes the pad before leaving
    // Recents. Typed digits live in dialpadNumber, so hiding the pad
    // never loses them.
    val recentsListState = rememberLazyListState()
    val showDialpadNow by rememberUpdatedState(showDialpad)
    LaunchedEffect(recentsListState) {
        var accumulated = 0f
        var lastIndex = -1
        var lastOffset = 0
        snapshotFlow {
            Triple(
                recentsListState.isScrollInProgress,
                recentsListState.firstVisibleItemIndex,
                recentsListState.firstVisibleItemScrollOffset
            )
        }.collect { (scrolling, index, offset) ->
            if (!scrolling) {
                accumulated = 0f
                lastIndex = index
                lastOffset = offset
            } else {
                if (lastIndex == index) {
                    accumulated += (offset - lastOffset).toFloat()
                } else if (lastIndex != -1) {
                    // Crossed an item boundary: definitely scrolling.
                    accumulated += com.cairn.app.domain.DialpadLogic
                        .LIST_SCROLL_HIDE_PX
                }
                lastIndex = index
                lastOffset = offset
                if (com.cairn.app.domain.DialpadLogic.shouldHideOnListScroll(
                        showDialpadNow, scrolling, accumulated
                    )
                ) {
                    setDialpad(false)
                    accumulated = 0f
                }
            }
        }
    }
    BackHandler(
        enabled = com.cairn.app.domain.DialpadLogic.backClosesPad(showDialpad)
    ) {
        setDialpad(false)
    }

    // Deep links: Phone entry lands here with the dialpad up; the
    // missed-call notification lands on the Missed tab. Either way,
    // seeing Recents clears Cairn's missed-call notification.
    LaunchedEffect(initialDialpad, initialMissed) {
        if (initialDialpad) setDialpad(true)
        if (initialMissed) viewModel.setTypeFilter(CallType.MISSED)
    }
    LaunchedEffect(Unit) {
        com.cairn.app.telephony.MissedCallNotifier.clear(context)
    }
    fun deleteWithUndo(call: CallSummary) {
        if (call.groupDay.isNotEmpty()) {
            // Swipe/long-press delete removes only this row's calls:
            // same number, same direction, same day. The snackbar
            // says exactly that and Undo restores every row.
            val direction = com.cairn.app.domain.RecentsGrouping
                .directionLabel(call.callType).lowercase()
            val day = com.cairn.app.domain.RecentsGrouping.dayLabel(call.groupDay)
            viewModel.deleteGroup(call) { entities ->
                scope.launch {
                    val result = snackbar.showSnackbar(
                        message = if (entities.size == 1) {
                            "Deleted $direction call · $day with ${call.displayName}"
                        } else {
                            "Deleted ${entities.size} $direction calls · $day " +
                                "with ${call.displayName}"
                        },
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed &&
                        entities.isNotEmpty()
                    ) {
                        viewModel.restoreCalls(entities)
                    }
                }
            }
        } else {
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
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.padding(bottom = 100.dp))
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                // Greeting + small title left, Search/Settings pill right.
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenHome)
                            .padding(vertical = 2.dp)
                    ) {
                        val greeting = com.cairn.app.domain.Greeting
                            .greetingForHour(LocalTime.now().hour, prefs.profileName)
                        Text(
                            greeting,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Recents",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    SearchSettingsPill(
                        onSearch = onOpenSearch,
                        onSettings = onOpenSettings,
                        settingsDescription = "Call settings"
                    )
                }

                Spacer(Modifier.height(10.dp))
                RecentsTabs(
                    selectedIndex = if (typeFilter == CallType.MISSED) 1 else 0,
                    onSelect = {
                        when (it) {
                            1 -> viewModel.setTypeFilter(CallType.MISSED)
                            2 -> onOpenArchive()
                            else -> viewModel.setTypeFilter(null)
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))

                val refresh = history.loadState.refresh
                when {
                    refresh is LoadState.Loading && history.itemCount == 0 -> {
                        Box(
                            Modifier.fillMaxSize().padding(bottom = 100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    refresh is LoadState.Error && history.itemCount == 0 -> {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 100.dp)
                        ) {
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
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 100.dp)
                        ) {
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
                                        "Your archived call history will appear here."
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
                            state = recentsListState,
                            modifier = Modifier.fillMaxSize(),
                            // Bottom padding keeps the last row clear of the
                            // NavHost pill + toggle overlay.
                            contentPadding = PaddingValues(top = 2.dp, bottom = 100.dp)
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
                                    // Reference has no day headers; keep the
                                    // paging item but render nothing.
                                    is HistoryItem.Header -> Box(Modifier.height(0.dp))
                                    is HistoryItem.Call -> {
                                        val call = item.summary
                                        RecentRow(
                                            call = call,
                                            blocked = isBlocked(call.rawNumber, prefs.blockedNumbers),
                                            onCall = {
                                                launchCall(call.rawNumber, call.contactId)
                                            },
                                            onOpen = { onOpenCall(call.id) },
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
                                        Modifier.fillMaxWidth().height(68.dp)
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Box(
                                            Modifier.width(160.dp).height(16.dp).background(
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
                        }
                    }
                }
            }

            // ---- Dialpad sheet: slides up over the list, no scrim, list
            // stays visible (and scrollable) above it. Bottom padding
            // leaves the NavHost pill + toggle visible below the sheet.
            var dragOffset by remember { mutableFloatStateOf(0f) }
            var swipeUpTotal by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(showDialpad) {
                if (!showDialpad) {
                    delay(340)
                    dragOffset = 0f
                }
            }
            AnimatedVisibility(
                visible = showDialpad,
                enter = slideInVertically(
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                ) { fullHeight -> fullHeight } +
                    fadeIn(tween(durationMillis = 220)),
                exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ) { fullHeight -> fullHeight } +
                    fadeOut(tween(durationMillis = 200)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 12.dp,
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 92.dp)
                        .offset { IntOffset(0, dragOffset.roundToInt()) }
                ) {
                    DialpadSheetContent(
                        number = dialpadNumber,
                        onNumberChange = { dialpadNumber = it },
                        onDrag = { amount ->
                            if (amount < 0f) {
                                // Swipe up: the pad disappears down.
                                swipeUpTotal += amount
                                if (com.cairn.app.domain.DialpadLogic
                                        .shouldHideOnSwipeUp(swipeUpTotal)
                                ) {
                                    swipeUpTotal = 0f
                                    dragOffset = 0f
                                    setDialpad(false)
                                }
                            } else {
                                swipeUpTotal = 0f
                                dragOffset = (dragOffset + amount)
                                    .coerceAtLeast(0f)
                            }
                        },
                        onDragEnd = {
                            swipeUpTotal = 0f
                            if (com.cairn.app.domain.DialpadLogic
                                    .shouldDismissOnDragDown(dragOffset)
                            ) {
                                setDialpad(false)
                            }
                            dragOffset = 0f
                        },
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
    }

    // ---- Long-press options sheet (reference order first, Cairn extras after) ----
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
                            if (call.groupDay.isNotEmpty()) {
                                val direction = com.cairn.app.domain
                                    .RecentsGrouping.directionLabel(call.callType)
                                val day = com.cairn.app.domain.RecentsGrouping
                                    .dayLabel(call.groupDay)
                                if (call.groupCount > 1) {
                                    "${call.rawNumber} · $direction ×${call.groupCount} · $day"
                                } else {
                                    "${call.rawNumber} · $direction · $day"
                                }
                            } else {
                                call.rawNumber
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                fun dismiss() { sheetCall = null }
                SheetOption(Icons.Filled.ChatBubble, "Send SMS") {
                    dismiss()
                    CallActions.sendMessage(context, call.rawNumber)
                }
                SheetOption(Icons.Filled.ContentCopy, "Copy Number") {
                    dismiss()
                    clipboard.setText(AnnotatedString(call.rawNumber))
                    scope.launch { snackbar.showSnackbar("Number copied") }
                }
                val blocked = isBlocked(call.rawNumber, prefs.blockedNumbers)
                SheetOption(
                    Icons.Filled.Block,
                    if (blocked) "Unblock Number" else "Block Number",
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
                val whatsappInstalled = remember(context) {
                    CallActions.isWhatsAppInstalled(context)
                }
                if (prefs.whatsappEnhancement && whatsappInstalled) {
                    SheetOption(Icons.AutoMirrored.Filled.Chat, "WhatsApp") {
                        dismiss()
                        CallActions.openWhatsApp(context, call.rawNumber)
                    }
                }
                SheetOption(
                    Icons.Filled.Delete,
                    if (call.groupCount > 1) {
                        val direction = com.cairn.app.domain.RecentsGrouping
                            .directionLabel(call.callType).lowercase()
                        "Delete ${call.groupCount} $direction calls"
                    } else {
                        "Delete"
                    },
                    danger = true
                ) {
                    dismiss()
                    if (call.groupCount > 1) {
                        confirmDeleteGroup = call
                    } else {
                        deleteWithUndo(call)
                    }
                }
                // Cairn extras.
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
                    SheetOption(Icons.Filled.PersonAdd, "Create new contact") {
                        dismiss()
                        onAddContact(call.rawNumber)
                    }
                    SheetOption(Icons.Filled.Groups, "Add to existing contact") {
                        sheetCall = null
                        addToExistingCall = call
                    }
                }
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
            }
        }
    }

    // ---- Delete-group confirmation (count stated, never a surprise) ----
    confirmDeleteGroup?.let { call ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDeleteGroup = null },
            title = { Text("Delete ${call.groupCount} calls?") },
            text = {
                val direction = com.cairn.app.domain.RecentsGrouping
                    .directionLabel(call.callType).lowercase()
                val day = com.cairn.app.domain.RecentsGrouping
                    .dayLabel(call.groupDay)
                Text(
                    "The ${call.groupCount} $direction calls with " +
                        "${call.displayName} (${call.rawNumber}) from " +
                        "$day will be removed. Other calls with this " +
                        "number stay. You can undo right after."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmDeleteGroup = null
                    deleteWithUndo(call)
                }) { Text("Delete", color = CairnColors.danger) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { confirmDeleteGroup = null }
                ) { Text("Cancel") }
            }
        )
    }

    // ---- Add-to-existing-contact picker ----
    addToExistingCall?.let { call ->
        com.cairn.app.ui.components.ContactPickerSheet(
            number = call.rawNumber,
            contacts = allContacts,
            onDismiss = { addToExistingCall = null },
            onPick = { picked ->
                addToExistingCall = null
                onAddToExistingContact(picked.id, call.rawNumber)
            }
        )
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
}

/**
 * Centered All | Missed Calls text tabs like the reference: generous
 * spacing, active label bright, inactive dimmed, and a short accent
 * underline bar that slides between them. No pill backgrounds.
 */
@Composable
private fun RecentsTabs(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf("All", "Missed Calls", "Archive")
    val tabWidth = 112.dp
    val indicatorWidth = 56.dp
    val indicatorOffset by animateDpAsState(
        targetValue = tabWidth * selectedIndex + (tabWidth - indicatorWidth) / 2,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "recentsTabIndicator"
    )
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    Modifier.width(tabWidth)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Box(Modifier.width(tabWidth * tabs.size).height(3.dp)) {
            Box(
                Modifier.offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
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
    onOpen: () -> Unit,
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
                .heightIn(min = 68.dp)
                .background(MaterialTheme.colorScheme.background)
                .pressScale(interaction)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onOpen,
                    onLongClick = onLongPress
                )
                .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Icon(
                callTypeIcon(call.callType),
                contentDescription = callTypeLabel(call.callType),
                tint = when {
                    missed || call.callType == CallType.BLOCKED -> CairnColors.danger
                    call.callType == CallType.UNKNOWN ->
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        call.displayName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (missed) CairnColors.danger
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    com.cairn.app.domain.RecentsGrouping
                        .countLabel(call.groupCount)?.let { label ->
                            Spacer(Modifier.width(7.dp))
                            Box(
                                Modifier.background(
                                    if (missed) {
                                        CairnColors.danger.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                            .copy(alpha = 0.16f)
                                    },
                                    CircleShape
                                ).padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    label,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (missed) CairnColors.danger
                                    else MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    simSlotOf(call)?.let { slot ->
                        Box(
                            Modifier.border(
                                1.dp,
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                RoundedCornerShape(4.dp)
                            ).padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                "${slot + 1}",
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        buildString {
                            append(
                                com.cairn.app.domain.RecentsGrouping
                                    .directionLabel(call.callType)
                            )
                            append(" · ")
                            append(
                                call.contactLabel?.takeIf { it.isNotBlank() }
                                    ?.replaceFirstChar { it.uppercase() }
                                    ?: "Mobile"
                            )
                            if (call.isFavorite) append(" · Favorite")
                            if (blocked) append(" · Blocked")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (blocked) CairnColors.danger
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                referenceDateLabel(call.timestampEpoch),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onOpen),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = "Call details for ${call.displayName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/** SIM slot from the stored slot, else parsed out of the stored label. */
private fun simSlotOf(call: CallSummary): Int? =
    call.simSlot ?: call.simLabel?.let { label ->
        Regex("""(?i)sim\s*([12])""").find(label)?.groupValues?.get(1)?.toIntOrNull()?.minus(1)
            ?: label.trim().takeIf { it == "1" || it == "2" }?.toIntOrNull()?.minus(1)
    }

/** Reference date style: today shows HH:mm, otherwise MM/dd (MM/dd/yy past years). */
private fun referenceDateLabel(epochMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val dateTime = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val today = LocalDate.now(zone)
    return when {
        dateTime.toLocalDate() == today ->
            dateTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
        dateTime.year == today.year ->
            dateTime.format(DateTimeFormatter.ofPattern("MM/dd", Locale.ROOT))
        else ->
            dateTime.format(DateTimeFormatter.ofPattern("MM/dd/yy", Locale.ROOT))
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

/**
 * Dialpad sheet content: drag handle (drag down to dismiss), typed number
 * with small add/message icons beside it, compact T9 matches (tap calls),
 * plain keys, and the combined green SIM pill + WhatsApp circle.
 */
@Composable
private fun DialpadSheetContent(
    number: String,
    onNumberChange: (String) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onCall: (number: String, simSlot: Int?) -> Unit,
    onCallContact: (number: String, contactId: Long) -> Unit,
    onAddContact: (String) -> Unit,
    dialerViewModel: DialerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val entries by dialerViewModel.entries.collectAsStateWithLifecycle()
    val matches = remember(entries, number) {
        if (number.count { it.isDigit() } >= 2) {
            rankDialerMatches(entries, number, limit = 3)
        } else {
            emptyList()
        }
    }
    val dragModifier = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = onDragEnd,
            onDragCancel = onDragEnd,
            onVerticalDrag = { change, amount ->
                change.consume()
                onDrag(amount)
            }
        )
    }

    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 18.dp)
    ) {
        // Drag handle + number row are the gesture area: swipe up hides
        // the pad (it slides down), drag down dismisses it too.
        Box(
            Modifier.fillMaxWidth().then(dragModifier).padding(top = 10.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.width(40.dp).height(4.dp).background(
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    CircleShape
                )
            )
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).then(dragModifier),
            contentAlignment = Alignment.Center
        ) {
            if (number.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .clickable { onAddContact(number) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PersonAdd,
                            contentDescription = "Add $number as a contact",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .clickable { CallActions.sendMessage(context, number) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.ChatBubble,
                            contentDescription = "Message $number",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
            Text(
                number,
                fontSize = when {
                    number.length <= 10 -> 32.sp
                    number.length <= 13 -> 27.sp
                    number.length <= 16 -> 23.sp
                    else -> 19.sp
                },
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 92.dp)
            )
            if (number.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.CenterEnd).size(44.dp).clip(CircleShape)
                        .combinedClickable(
                            onClick = { onNumberChange(number.dropLast(1)) },
                            onLongClick = { onNumberChange("") }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Delete digit. Long-press to clear.",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        if (matches.isNotEmpty()) {
            Column(Modifier.heightIn(max = 150.dp)) {
                matches.forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onCallContact(entry.number, entry.contactId) }
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                entry.number,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.Filled.Call,
                            contentDescription = "Call ${entry.name}",
                            tint = CairnColors.green,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        PlainKeypad(
            keyHeight = 58.dp,
            onKey = { key ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (number.length < 32) onNumberChange(number + key)
            },
            onZeroLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (number.isEmpty()) onNumberChange("+")
                else if (number.length < 32) onNumberChange(number + "+")
            }
        )
        Spacer(Modifier.height(12.dp))
        CombinedSimCallPill(
            number = number,
            onCall = { simSlot -> onCall(number, simSlot) }
        )
    }
}
