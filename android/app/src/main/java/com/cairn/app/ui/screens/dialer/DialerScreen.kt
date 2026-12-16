package com.cairn.app.ui.screens.dialer

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.CombinedSimCallPill
import com.cairn.app.ui.components.PlainKeypad
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors

/**
 * The Cairn dialer: typed number, live T9 contact matching (tap a match to
 * call, long-press to fill), plain reference keypad, one combined green
 * SIM1|SIM2 pill. Works whether or not Cairn is the
 * default phone app (banner offers the role; calls fall back gracefully).
 */
@Composable
fun DialerScreen(
    initialNumber: String,
    onOpenContact: (Long) -> Unit,
    onBack: () -> Unit,
    onAddContact: (String) -> Unit = {},
    viewModel: DialerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val launchCall = rememberCallLauncher()

    var number by rememberSaveable { mutableStateOf(initialNumber) }
    LaunchedEffect(initialNumber) {
        if (initialNumber.isNotEmpty() && initialNumber != number) number = initialNumber
    }

    var isDefaultDialer by remember { mutableStateOf(CallActions.isDefaultDialer(context)) }
    var clipboardNumber by remember { mutableStateOf<String?>(null) }

    fun refreshExternalState() {
        isDefaultDialer = CallActions.isDefaultDialer(context)
        clipboardNumber = clipboard.getText()?.text
            ?.let { sanitizeNumber(it) }
            ?.takeIf { it.count { ch -> ch.isDigit() } >= 3 }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshExternalState()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { refreshExternalState() }

    // Calling: request CALL_PHONE once at the moment of need; if refused,
    // CallActions still opens the system dialer pre-filled.
    var pendingCall by remember { mutableStateOf<Pair<String, Long?>?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        pendingCall?.let { (number, contactId) -> launchCall(number, contactId) }
        pendingCall = null
    }
    fun placeCall(target: String, contactId: Long? = null) {
        val clean = target.trim()
        if (clean.isEmpty()) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (CallActions.hasCallPermission(context)) {
            launchCall(clean, contactId)
        } else {
            pendingCall = clean to contactId
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    // Default-dialer role request (RoleManager on API 29+, legacy dialog below).
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshExternalState()
        if (CallActions.isDefaultDialer(context)) {
            com.cairn.app.worker.ArchiveSync.enqueueSyncNow(context)
        }
    }

    // Incoming-call notifications need POST_NOTIFICATIONS on API 33+;
    // ask once when Cairn is (or becomes) the default phone app.
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(isDefaultDialer) {
        // Guarded ask: only as the default phone app, only once, and only
        // if the permission isn't already granted.
        if (isDefaultDialer && !askedNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val typedDigits = number.count { it.isDigit() }
    val matches = remember(entries, number) {
        if (typedDigits >= 2) rankDialerMatches(entries, number) else emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Header: back pill, small title.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                "Dialer",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(
            visible = !isDefaultDialer,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Make Cairn your phone app",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Answer calls and dial right here",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PillButton(
                        text = "Set default",
                        onClick = {
                            CallActions.requestDefaultDialerIntent(context)
                                ?.let { roleLauncher.launch(it) }
                        }
                    )
                }
            }
        }

        // Matches / favorites take whatever space the keypad leaves.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                typedDigits >= 2 && matches.isNotEmpty() -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(matches, key = { "${it.contactId}-${it.number}" }) { entry ->
                            DialerMatchRow(
                                entry = entry,
                                onFill = { number = entry.number },
                                onCall = { placeCall(entry.number, entry.contactId) },
                                onOpenContact = { onOpenContact(entry.contactId) }
                            )
                        }
                    }
                }
                typedDigits >= 2 -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "No matches",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "Add as contact",
                            icon = Icons.Filled.PersonAdd,
                            onClick = { onAddContact(number) }
                        )
                    }
                }
                favorites.isNotEmpty() -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item {
                            Text(
                                "FAVORITES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                            )
                        }
                        items(favorites, key = { "fav-${it.contactId}" }) { entry ->
                            DialerMatchRow(
                                entry = entry,
                                onFill = { number = entry.number },
                                onCall = { placeCall(entry.number, entry.contactId) },
                                onOpenContact = { onOpenContact(entry.contactId) }
                            )
                        }
                    }
                }
                else -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Type a number, or tap digits\nto find a contact by name",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Paste pill, only when the clipboard actually holds a number.
        val clip = clipboardNumber
        AnimatedVisibility(
            visible = clip != null && clip != number,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = CircleShape,
                    modifier = Modifier.clickable { if (clip != null) number = clip }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Filled.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Paste $clip",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Number display: blank when empty (no placeholder clutter),
        // auto-shrinks as it grows. Small add/message icons sit beside it
        // when a number is entered; backspace on the right (long-press
        // clears). Long-press the number to paste, tap to copy.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            contentAlignment = Alignment.Center
        ) {
            if (number.isNotBlank()) {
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
                    number.length <= 10 -> 36.sp
                    number.length <= 13 -> 30.sp
                    number.length <= 16 -> 25.sp
                    number.length <= 20 -> 21.sp
                    else -> 18.sp
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .combinedClickable(
                        onClick = {
                            if (number.isNotBlank()) {
                                clipboard.setText(AnnotatedString(number))
                            }
                        },
                        onLongClick = {
                            clipboard.getText()?.text?.let { sanitizeNumber(it) }
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { number = it }
                        }
                    )
            )
            if (number.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.CenterEnd).size(44.dp).clip(CircleShape)
                        .combinedClickable(
                            onClick = {
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.TextHandleMove
                                )
                                number = number.dropLast(1)
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                number = ""
                            }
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

        Spacer(Modifier.height(8.dp))

        PlainKeypad(
            keyHeight = 62.dp,
            onKey = { key ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (number.length < 32) number += key
            },
            onZeroLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (number.isEmpty()) number = "+" else if (number.length < 32) number += "+"
            }
        )

        Spacer(Modifier.height(16.dp))

        // One combined green SIM1|SIM2 pill + WhatsApp circle, like the
        // reference. Message/backspace live beside the number above.
        Box(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
            CombinedSimCallPill(
                number = number,
                onCall = { simSlot ->
                    if (simSlot == null) placeCall(number)
                    else CallActions.placeCall(context, number, simSlot)
                }
            )
        }
    }
}

@Composable
private fun DialerMatchRow(
    entry: DialerEntry,
    onFill: () -> Unit,
    onCall: () -> Unit,
    onOpenContact: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onCall,
                onLongClick = onFill
            )
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        CairnAvatar(name = entry.name, photoUri = entry.photoUri, size = 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (entry.isFavorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Favorite",
                        tint = CairnColors.amber,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                if (entry.label.isNotBlank()) "${entry.number} · ${entry.label}" else entry.number,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onOpenContact) {
            Icon(
                Icons.Filled.Info,
                contentDescription = "Open ${entry.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Filled.Call,
            contentDescription = "Call ${entry.name}",
            tint = CairnColors.green,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Keep only dialable characters from pasted/clipboard text. */
private fun sanitizeNumber(raw: String): String {
    val trimmed = raw.trim()
    val cleaned = trimmed.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    // A '+' is only meaningful at the front.
    return if (cleaned.startsWith("+")) "+" + cleaned.drop(1).filter { it != '+' }
    else cleaned.filter { it != '+' }
}
