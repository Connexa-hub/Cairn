package com.cairn.app.ui.screens.calldetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.domain.CallInsights
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.domain.RecentsGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.telephony.CallRecorder
import com.cairn.app.telephony.rememberCallLauncher
import com.cairn.app.ui.components.ContactPickerSheet
import com.cairn.app.ui.components.WhatsAppRoundAction
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.RoundAction
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.components.callTypeColor
import com.cairn.app.ui.components.callTypeIcon
import com.cairn.app.ui.components.callTypeLabel
import com.cairn.app.ui.theme.CairnColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One archived call, presented like a person rather than a database row:
 * hero avatar/name/number, colored type pill, round actions, detail cards,
 * and the editable note (preserved from v1).
 */
@Composable
fun CallDetailScreen(
    callId: Long,
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCreateContact: (String) -> Unit = {},
    onAddToExistingContact: (Long, String) -> Unit = { _, _ -> },
    viewModel: CallDetailViewModel = hiltViewModel()
) {
    val call by viewModel.call.collectAsStateWithLifecycle(initialValue = null)
    val groupCalls by viewModel.groupCalls
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    val contact by viewModel.contact.collectAsStateWithLifecycle(initialValue = null)
    val allContacts by viewModel.contacts.collectAsStateWithLifecycle(initialValue = emptyList())
    var showContactPicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val launchCall = rememberCallLauncher()

    // Initialize the note field once the call loads, without clobbering
    // anything the user has typed (or later emissions after saving).
    var noteText by remember(callId) { mutableStateOf("") }
    var noteLoadedFor by remember(callId) { mutableStateOf<Long?>(null) }
    var savedNote by remember(callId) { mutableStateOf<String?>(null) }
    LaunchedEffect(call?.id) {
        val loaded = call
        if (loaded != null && noteLoadedFor != loaded.id) {
            noteText = loaded.note ?: ""
            savedNote = loaded.note ?: ""
            noteLoadedFor = loaded.id
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = com.cairn.app.ui.components.imeAwareInsets(WindowInsets.systemBars)
    ) { padding ->
        val c = call
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }

            if (c == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                return@Column
            }

            val displayName = contact?.displayName?.takeIf { it.isNotBlank() }
                ?: c.contactNameSnapshot?.takeIf { it.isNotBlank() }
                ?: c.rawNumber
            val dateTime = DateTimeFormatter
                .ofPattern("EEEE, MMM d, yyyy · h:mm a", androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
                .format(Instant.ofEpochMilli(c.timestampEpoch).atZone(ZoneId.systemDefault()))
            val simLabel = c.simLabel ?: c.simSlot?.let { "SIM ${it + 1}" } ?: "—"
            val duration = PhoneGrouping.formatDuration(c.durationSeconds)
                .ifEmpty { "0s" }
            val typeColor = callTypeColor(c.callType)

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // Hero.
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CairnAvatar(name = displayName, photoUri = contact?.photoUri, size = 120.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        displayName,
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    if (c.rawNumber.isNotBlank() && c.rawNumber != displayName) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            c.rawNumber,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Surface(color = typeColor, shape = CircleShape) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                callTypeIcon(c.callType), contentDescription = null,
                                tint = Color.White, modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "${callTypeLabel(c.callType)} call",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                    }
                }

                if (groupCalls.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${groupCalls.size} calls with this number",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(22.dp))

                // Round actions.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundAction(
                        icon = Icons.Filled.Call,
                        label = "Call back",
                        onClick = { launchCall(c.rawNumber, c.contactId) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                    WhatsAppRoundAction(number = c.rawNumber, size = 54.dp)
                    RoundAction(
                        icon = Icons.Filled.ChatBubble,
                        label = "Message",
                        onClick = { CallActions.sendMessage(context, c.rawNumber) },
                        containerColor = CairnColors.blue,
                        contentColor = Color.White
                    )
                    val linkedContactId = c.contactId
                    if (linkedContactId != null) {
                        RoundAction(
                            icon = Icons.Filled.Person,
                            label = "Contact",
                            onClick = { onOpenContact(linkedContactId) }
                        )
                    }
                    RoundAction(
                        icon = Icons.Filled.Share,
                        label = "Share",
                        onClick = {
                            CallActions.shareText(
                                context,
                                displayName,
                                buildString {
                                    append(displayName)
                                    if (c.rawNumber.isNotBlank()) append("\n${c.rawNumber}")
                                    append("\n${callTypeLabel(c.callType)} call · $dateTime")
                                    append("\nDuration: $duration")
                                    noteText.takeIf { it.isNotBlank() }
                                        ?.let { append("\nNote: $it") }
                                }
                            )
                        }
                    )
                }

                // Unknown number: saving it is the most important action
                // on this screen, so it gets a prominent card, not a menu.
                if (contact == null && c.contactId == null &&
                    c.rawNumber.isNotBlank()
                ) {
                    Spacer(Modifier.height(24.dp))
                    CairnCard {
                        Text(
                            "Not in your contacts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Save ${c.rawNumber} so Cairn shows a name " +
                                "next time they call.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        PillButton(
                            text = "Create new contact",
                            icon = Icons.Filled.PersonAdd,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onCreateContact(c.rawNumber) }
                        )
                        Spacer(Modifier.height(10.dp))
                        PillButton(
                            text = "Add to existing contact",
                            icon = Icons.Filled.Groups,
                            containerColor =
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showContactPicker = true }
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
                SectionHeader("Details")
                Spacer(Modifier.height(10.dp))
                CairnCard {
                    DetailRow(
                        icon = Icons.Filled.Schedule,
                        iconColor = CairnColors.purple,
                        label = "Date & time",
                        value = dateTime
                    )
                    DetailDivider()
                    DetailRow(
                        icon = callTypeIcon(c.callType),
                        iconColor = typeColor,
                        label = "Type",
                        value = callTypeLabel(c.callType)
                    )
                    DetailDivider()
                    DetailRow(
                        icon = Icons.Filled.Timer,
                        iconColor = CairnColors.green,
                        label = "Duration",
                        value = duration
                    )
                    DetailDivider()
                    DetailRow(
                        icon = Icons.Filled.SimCard,
                        iconColor = CairnColors.amber,
                        label = "SIM",
                        value = simLabel
                    )
                }

                if (groupCalls.isNotEmpty()) {
                    InsightsSection(calls = groupCalls, focusCall = c)
                }

                if (groupCalls.size > 1) {
                    Spacer(Modifier.height(24.dp))
                    SectionHeader("Call history · ${groupCalls.size}")
                    Spacer(Modifier.height(10.dp))
                    CairnCard {
                        groupCalls.forEachIndexed { index, entry ->
                            if (index > 0) DetailDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = callTypeColor(entry.callType),
                                    shape = CircleShape,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            callTypeIcon(entry.callType),
                                            contentDescription =
                                                callTypeLabel(entry.callType),
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(13.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        DateTimeFormatter.ofPattern(
                                            "MMM d, yyyy · h:mm a",
                                            androidx.compose.ui.platform
                                                .LocalConfiguration.current.locales[0]
                                        ).format(
                                            Instant.ofEpochMilli(entry.timestampEpoch)
                                                .atZone(ZoneId.systemDefault())
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style
                                            .TextOverflow.Ellipsis
                                    )
                                    Text(
                                        buildString {
                                            append(callTypeLabel(entry.callType))
                                            val d = PhoneGrouping
                                                .formatDuration(entry.durationSeconds)
                                            if (d.isNotEmpty()) append(" · $d")
                                            val sim = entry.simLabel
                                                ?: entry.simSlot?.let { "SIM ${it + 1}" }
                                            if (sim != null) append(" · $sim")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style
                                            .TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = CircleShape,
                                    modifier = Modifier.size(38.dp).clickable {
                                        if (entry.id == c.id &&
                                            groupCalls.size == 1
                                        ) {
                                            viewModel.deleteGroup(onBack)
                                        } else {
                                            viewModel.deleteCall(entry.id)
                                            if (entry.id == c.id) onBack()
                                        }
                                    }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "Delete this call",
                                            tint = CairnColors.danger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        PillButton(
                            text = "Delete all ${groupCalls.size} calls",
                            icon = Icons.Filled.Delete,
                            containerColor = CairnColors.danger,
                            contentColor = Color.White,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { confirmDeleteGroup = true }
                        )
                    }
                }

                RecordingsSection(number = c.rawNumber)

                Spacer(Modifier.height(24.dp))
                SectionHeader("Note")
                Spacer(Modifier.height(10.dp))
                CairnCard {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        placeholder = { Text("What was this call about?") },
                        shape = RoundedCornerShape(24.dp),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (savedNote != null && noteText == savedNote && noteText.isNotBlank()) {
                            Icon(
                                Icons.Filled.Check, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Saved",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        PillButton(
                            text = "Save note",
                            onClick = {
                                viewModel.saveNote(noteText)
                                savedNote = noteText
                            },
                            enabled = noteText != (savedNote ?: "")
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (confirmDeleteGroup) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDeleteGroup = false },
            title = { Text("Delete ${groupCalls.size} calls?") },
            text = {
                Text(
                    "Every archived call with this number will be " +
                        "removed from Recents and the archive."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmDeleteGroup = false
                    viewModel.deleteGroup(onBack)
                }) { Text("Delete all", color = CairnColors.danger) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { confirmDeleteGroup = false }
                ) { Text("Cancel") }
            }
        )
    }

    if (showContactPicker && call != null) {
        ContactPickerSheet(
            number = call!!.rawNumber,
            contacts = allContacts,
            onDismiss = { showContactPicker = false },
            onPick = { picked ->
                showContactPicker = false
                onAddToExistingContact(picked.id, call!!.rawNumber)
            }
        )
    }
}

@Composable
private fun DetailDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.padding(vertical = 13.dp)
    )
}

@Composable
private fun DetailRow(icon: ImageVector, iconColor: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = iconColor, shape = CircleShape, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * Recordings for this call's number: play/pause (MediaPlayer), share via
 * FileProvider, delete. Empty state explains how to record instead of
 * hiding the feature.
 */
@Composable
private fun RecordingsSection(number: String) {
    val context = LocalContext.current
    var recordings by remember(number) {
        mutableStateOf(CallRecorder.listForNumber(context, number))
    }
    var playingPath by remember { mutableStateOf<String?>(null) }
    val player = remember { android.media.MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }
    fun togglePlay(recording: CallRecorder.Recording) {
        if (playingPath == recording.file.absolutePath) {
            runCatching { player.pause() }
            playingPath = null
            return
        }
        runCatching {
            player.reset()
            player.setDataSource(recording.file.absolutePath)
            player.setOnCompletionListener { playingPath = null }
            player.prepare()
            player.start()
            playingPath = recording.file.absolutePath
        }.onFailure { playingPath = null }
    }

    Spacer(Modifier.height(24.dp))
    SectionHeader("Recordings")
    Spacer(Modifier.height(10.dp))
    CairnCard {
        if (recordings.isEmpty()) {
            Text(
                "No recordings for this number yet. Turn on Auto-record in " +
                    "Call Settings, or tap Record during a call — recordings " +
                    "will appear here to play, share, or delete.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            recordings.forEachIndexed { index, recording ->
                if (index > 0) DetailDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = CairnColors.danger, shape = CircleShape,
                        modifier = Modifier.size(44.dp).clickable { togglePlay(recording) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (playingPath == recording.file.absolutePath) {
                                    Icons.Filled.Pause
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = if (
                                    playingPath == recording.file.absolutePath
                                ) "Pause recording" else "Play recording",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            DateTimeFormatter.ofPattern(
                                "MMM d, yyyy · h:mm a",
                                androidx.compose.ui.platform.LocalConfiguration
                                    .current.locales[0]
                            ).format(
                                Instant.ofEpochMilli(recording.startedAtMillis)
                                    .atZone(ZoneId.systemDefault())
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            buildString {
                                if (recording.durationSeconds > 0) {
                                    append(
                                        PhoneGrouping.formatDuration(
                                            recording.durationSeconds.toInt()
                                        )
                                    )
                                }
                                recording.sourceLabel?.let {
                                    if (isNotEmpty()) append(" · ")
                                    append(it)
                                }
                                if (isEmpty()) append("Call recording")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp).clickable {
                            shareRecording(context, recording)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = "Share recording",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp).clickable {
                            if (playingPath == recording.file.absolutePath) {
                                runCatching { player.stop() }
                                playingPath = null
                            }
                            CallRecorder.delete(recording)
                            recordings = CallRecorder.listForNumber(context, number)
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete recording",
                                tint = CairnColors.danger,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun shareRecording(
    context: android.content.Context,
    recording: CallRecorder.Recording
) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            recording.file
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            android.content.Intent.createChooser(intent, "Share recording")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}


/**
 * Per-number archive insights (v1.6.0): exact direction split with
 * Day | Week | Month | Year breakdowns. Weeks start on Monday; days
 * are device-local, matching Recents grouping.
 */
@Composable
private fun InsightsSection(
    calls: List<com.cairn.app.data.local.entity.CallLogEntity>,
    focusCall: com.cairn.app.data.local.entity.CallLogEntity
) {
    val zone = ZoneId.systemDefault()
    val stats = androidx.compose.runtime.remember(calls) {
        CallInsights.statsOf(calls)
    }
    var periodIndex by rememberSaveable { mutableStateOf(0) }
    val period = CallInsights.Period.entries[periodIndex]
    val breakdown = androidx.compose.runtime.remember(calls, period) {
        CallInsights.breakdown(calls, period, zone)
    }
    val focusDay = androidx.compose.runtime.remember(focusCall.id) {
        Instant.ofEpochMilli(focusCall.timestampEpoch).atZone(zone).toLocalDate()
    }
    var expandedDay by rememberSaveable(focusCall.id) {
        mutableStateOf(focusDay.toString())
    }
    val maxTotal = breakdown.maxOfOrNull { it.stats.total }?.coerceAtLeast(1) ?: 1

    Spacer(Modifier.height(24.dp))
    SectionHeader("Insights")
    Spacer(Modifier.height(6.dp))
    Text(
        "Opened from: ${RecentsGrouping.directionLabel(focusCall.callType)} · " +
            RecentsGrouping.dayLabel(focusDay.toString()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    )
    Spacer(Modifier.height(10.dp))
    CairnCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            InsightStat("Total", stats.total, Modifier.weight(1f))
            InsightStat("Incoming", stats.incoming, Modifier.weight(1f))
            InsightStat("Outgoing", stats.outgoing, Modifier.weight(1f))
            InsightStat("Missed", stats.missed, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            buildString {
                val talk = PhoneGrouping.formatDuration(stats.durationSeconds)
                append("Talk time ")
                append(talk.ifEmpty { "0s" })
                stats.answerRatePercent?.let {
                    append(" · Answered $it% of calls that rang")
                }
                if (stats.rejected > 0) append(" · Rejected ${stats.rejected}")
                if (stats.blocked > 0) append(" · Blocked ${stats.blocked}")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(16.dp))
        PillTabs(
            tabs = listOf("Day", "Week", "Month", "Year"),
            selectedIndex = periodIndex,
            onSelect = { periodIndex = it }
        )
        if (period == CallInsights.Period.WEEK) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Weeks start on Monday",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        if (breakdown.isEmpty()) {
            Text(
                "No calls in the archive for this number yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        breakdown.forEachIndexed { index, bucket ->
            if (index > 0) DetailDivider()
            val isDay = period == CallInsights.Period.DAY
            val expanded = isDay && expandedDay == bucket.start.toString()
            Column(
                Modifier.fillMaxWidth()
                    .clickable(enabled = isDay) {
                        expandedDay = if (expanded) "" else bucket.start.toString()
                    }
                    .padding(vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        bucket.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (bucket.stats.total == 1) "1 call"
                        else "${bucket.stats.total} calls",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(8.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            CircleShape
                        )
                ) {
                    Box(
                        Modifier.fillMaxWidth(
                            bucket.stats.total.toFloat() / maxTotal.toFloat()
                        ).height(8.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    buildString {
                        append("In ${bucket.stats.incoming}")
                        append(" · Out ${bucket.stats.outgoing}")
                        append(" · Missed ${bucket.stats.missed}")
                        if (bucket.stats.rejected > 0) {
                            append(" · Rejected ${bucket.stats.rejected}")
                        }
                        if (bucket.stats.blocked > 0) {
                            append(" · Blocked ${bucket.stats.blocked}")
                        }
                        val talk = PhoneGrouping
                            .formatDuration(bucket.stats.durationSeconds)
                        if (talk.isNotEmpty()) append(" · $talk")
                        if (isDay) append(if (expanded) " · Hide calls" else " · Tap for calls")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                if (expanded) {
                    Spacer(Modifier.height(8.dp))
                    CallInsights.callsOnDay(calls, bucket.start, zone)
                        .forEach { entry ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                                    .padding(vertical = 5.dp)
                            ) {
                                Icon(
                                    callTypeIcon(entry.callType),
                                    contentDescription =
                                        RecentsGrouping.directionLabel(entry.callType),
                                    tint = callTypeColor(entry.callType),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    buildString {
                                        append(
                                            RecentsGrouping
                                                .directionLabel(entry.callType)
                                        )
                                        append(" · ")
                                        append(
                                            DateTimeFormatter.ofPattern(
                                                "h:mm a",
                                                androidx.compose.ui.platform
                                                    .LocalConfiguration
                                                    .current.locales[0]
                                            ).format(
                                                Instant.ofEpochMilli(
                                                    entry.timestampEpoch
                                                ).atZone(zone)
                                            )
                                        )
                                        val d = PhoneGrouping
                                            .formatDuration(entry.durationSeconds)
                                        if (d.isNotEmpty()) append(" · $d")
                                        val sim = entry.simLabel
                                            ?: entry.simSlot?.let { "SIM ${it + 1}" }
                                        if (sim != null) append(" · $sim")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style
                                        .TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun InsightStat(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (label == "Missed" && value > 0) CairnColors.danger
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}
