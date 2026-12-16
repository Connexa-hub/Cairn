package com.cairn.app.ui.screens.contactdetail

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.cairn.app.data.local.entity.AddressEntity
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CallHistoryRow
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.RoundAction
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.screens.tags.GroupColorChoices
import com.cairn.app.ui.screens.tags.parseTagColor
import com.cairn.app.ui.theme.CairnColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun formatAddress(address: AddressEntity): String =
    listOfNotNull(address.street, address.city, address.region, address.postalCode, address.country)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")

private fun labelText(label: String): String =
    label.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

private fun shortDate(epochMillis: Long): String =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

/**
 * Contact detail with a proper hero: 120dp avatar, huge name, round
 * Call/Message/Favorite/Edit-or-Share actions, a stat strip, and chunky
 * cards for numbers, emails, addresses, groups and notes — plus recent calls.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ContactDetailScreen(
    contactId: Long,
    onOpenCall: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: ContactDetailViewModel = hiltViewModel()
) {
    val contact by viewModel.contact.collectAsStateWithLifecycle(initialValue = null)
    val summary by viewModel.summary.collectAsStateWithLifecycle(initialValue = null)
    val numbers by viewModel.numbers.collectAsStateWithLifecycle(initialValue = emptyList())
    val emails by viewModel.emails.collectAsStateWithLifecycle(initialValue = emptyList())
    val addresses by viewModel.addresses.collectAsStateWithLifecycle(initialValue = emptyList())
    val notes by viewModel.notes.collectAsStateWithLifecycle(initialValue = emptyList())
    val tags by viewModel.tags.collectAsStateWithLifecycle(initialValue = emptyList())
    val allTags by viewModel.allTags.collectAsStateWithLifecycle(initialValue = emptyList())
    val status by viewModel.status.collectAsStateWithLifecycle()
    val calls = viewModel.calls.collectAsLazyPagingItems()
    val context = LocalContext.current

    var noteDraft by remember(contactId) { mutableStateOf("") }
    var showAssignTags by remember { mutableStateOf(false) }

    val primaryNumber = numbers.firstOrNull()?.number?.takeIf { it.isNotBlank() }

    fun shareContact() {
        val c = contact ?: return
        val text = buildString {
            append(c.displayName)
            numbers.forEach { append("\n${labelText(it.label)}: ${it.number}") }
            emails.forEach { append("\n${labelText(it.label)}: ${it.address}") }
            addresses.forEach { append("\n${formatAddress(it)}") }
        }
        CallActions.shareText(context, c.displayName, text)
    }

    fun editInSystemContacts() {
        val lookupKey = contact?.androidLookupKey
        if (lookupKey.isNullOrBlank()) {
            shareContact()
            return
        }
        val uri = Uri.withAppendedPath(
            ContactsContract.Contacts.CONTENT_LOOKUP_URI, Uri.encode(lookupKey)
        )
        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure { shareContact() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars
    ) { padding ->
        val c = contact
        if (c == null) {
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                BackPill(onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar: back + share.
            item(key = "topbar") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BackPill(onBack)
                    Spacer(Modifier.weight(1f))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                        modifier = Modifier.size(44.dp).clickable { shareContact() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Share, contentDescription = "Share contact")
                        }
                    }
                }
            }

            // Hero.
            item(key = "hero") {
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CairnAvatar(name = c.displayName, photoUri = c.photoUri, size = 120.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        c.displayName,
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    if (primaryNumber != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            primaryNumber,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (c.isFavorite) {
                        Spacer(Modifier.height(12.dp))
                        Surface(color = CairnColors.amber, shape = CircleShape) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Star, contentDescription = null,
                                    tint = Color.Black, modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Favorite",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.Black
                                )
                            }
                        }
                    }
                }
            }

            // Round actions.
            item(key = "actions") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundAction(
                        icon = Icons.Filled.Call,
                        label = "Call",
                        onClick = { primaryNumber?.let { CallActions.placeCall(context, it) } },
                        containerColor = if (primaryNumber != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (primaryNumber != null) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    RoundAction(
                        icon = Icons.Filled.ChatBubble,
                        label = "Message",
                        onClick = { primaryNumber?.let { CallActions.sendMessage(context, it) } },
                        containerColor = CairnColors.blue,
                        contentColor = Color.White
                    )
                    RoundAction(
                        icon = if (c.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        label = if (c.isFavorite) "Favorited" else "Favorite",
                        onClick = { viewModel.toggleFavorite(c.isFavorite) },
                        containerColor = if (c.isFavorite) CairnColors.amber
                        else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (c.isFavorite) Color.Black
                        else MaterialTheme.colorScheme.onSurface
                    )
                    val canEdit = !c.androidLookupKey.isNullOrBlank()
                    RoundAction(
                        icon = if (canEdit) Icons.Filled.Edit else Icons.Filled.Share,
                        label = if (canEdit) "Edit" else "Share",
                        onClick = { if (canEdit) editInSystemContacts() else shareContact() }
                    )
                }
            }

            // Stat strip.
            item(key = "stats") {
                val loadedCalls = calls.itemSnapshotList.items
                val loadedDuration = loadedCalls.sumOf { it.durationSeconds }
                val callCount = summary?.callCount
                val durationText = when {
                    loadedDuration <= 0 -> "—"
                    callCount != null && loadedCalls.size < callCount ->
                        PhoneGrouping.formatDuration(loadedDuration) + "+"
                    else -> PhoneGrouping.formatDuration(loadedDuration)
                }
                CairnCard {
                    Row(Modifier.fillMaxWidth()) {
                        StatCell(
                            value = callCount?.toString() ?: "—",
                            label = "Calls",
                            modifier = Modifier.weight(1f)
                        )
                        StatCell(
                            value = summary?.lastCallEpoch?.let { shortDate(it) } ?: "—",
                            label = "Last call",
                            modifier = Modifier.weight(1.4f)
                        )
                        StatCell(
                            value = durationText,
                            label = "Talk time",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Phone numbers.
            item(key = "numbers-header") { SectionHeader("Phone numbers") }
            item(key = "numbers") {
                CairnCard {
                    if (numbers.isEmpty()) {
                        MutedText("No phone numbers for this contact.")
                    } else {
                        numbers.forEachIndexed { index, number ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { CallActions.placeCall(context, number.number) },
                                        onLongClick = { CallActions.sendMessage(context, number.number) }
                                    )
                                    .padding(vertical = 2.dp)
                            ) {
                                IconCircle(Icons.Filled.Phone, CairnColors.green, Color.Black)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(number.number, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        labelText(number.label),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    CallActions.sendMessage(context, number.number)
                                }) {
                                    Icon(
                                        Icons.Filled.ChatBubble,
                                        contentDescription = "Message ${number.number}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                                    modifier = Modifier.size(46.dp).clickable {
                                        CallActions.placeCall(context, number.number)
                                    }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.Call,
                                            contentDescription = "Call ${number.number}",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Emails.
            if (emails.isNotEmpty()) {
                item(key = "emails-header") { SectionHeader("Emails") }
                item(key = "emails") {
                    CairnCard {
                        emails.forEachIndexed { index, email ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                            InfoRow(
                                icon = Icons.Filled.Email,
                                iconColor = CairnColors.blue,
                                title = email.address,
                                subtitle = labelText(email.label),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_SENDTO,
                                                Uri.fromParts("mailto", email.address, null)
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Addresses.
            if (addresses.isNotEmpty()) {
                item(key = "addresses-header") { SectionHeader("Addresses") }
                item(key = "addresses") {
                    CairnCard {
                        addresses.forEachIndexed { index, address ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                            val formatted = formatAddress(address)
                            InfoRow(
                                icon = Icons.Filled.Place,
                                iconColor = CairnColors.pink,
                                title = formatted,
                                subtitle = labelText(address.label),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("geo:0,0?q=${Uri.encode(formatted)}")
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Groups.
            item(key = "groups-header") {
                SectionHeader("Groups", trailing = if (tags.isNotEmpty()) "${tags.size}" else null)
            }
            item(key = "groups") {
                CairnCard {
                    if (tags.isEmpty()) {
                        MutedText("Not in any group yet.")
                        Spacer(Modifier.height(12.dp))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tags.forEach { tag ->
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                shape = CircleShape,
                                modifier = Modifier.clickable { showAssignTags = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(
                                        start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp
                                    )
                                ) {
                                    Box(
                                        Modifier.size(11.dp).clip(CircleShape)
                                            .background(
                                                parseTagColor(
                                                    tag.colorHex,
                                                    MaterialTheme.colorScheme.primary
                                                )
                                            )
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(tag.name, style = MaterialTheme.typography.labelLarge)
                                    IconButton(
                                        onClick = { viewModel.removeTag(tag.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Remove from ${tag.name}",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.clickable { showAssignTags = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Add, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Add to group",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Notes.
            item(key = "notes-header") {
                SectionHeader("Notes", trailing = if (notes.isNotEmpty()) "${notes.size}" else null)
            }
            item(key = "notes") {
                CairnCard {
                    if (notes.isEmpty()) {
                        MutedText("No notes yet — jot down anything worth remembering.")
                    } else {
                        notes.forEachIndexed { index, note ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                            Column {
                                Text(note.body, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    PhoneGrouping.formatCallDateTime(note.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text("Add a note…") },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        text = "Add note",
                        onClick = {
                            viewModel.addNote(noteDraft)
                            noteDraft = ""
                        },
                        enabled = noteDraft.isNotBlank(),
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }

            // Recent calls.
            item(key = "calls-header") {
                SectionHeader(
                    "Recent calls",
                    trailing = summary?.callCount?.takeIf { it > 0 }?.toString()
                )
            }
            if (calls.itemCount == 0 && calls.loadState.refresh !is LoadState.Loading) {
                item(key = "calls-empty") {
                    CairnCard {
                        MutedText("No archived calls with this contact yet.")
                    }
                }
            }
            items(
                count = calls.itemCount,
                key = calls.itemKey { "call-${it.id}" },
                contentType = { "call" }
            ) { index ->
                calls[index]?.let { call ->
                    CallHistoryRow(
                        name = c.displayName,
                        number = call.rawNumber,
                        type = call.callType,
                        timestampEpoch = call.timestampEpoch,
                        durationSeconds = call.durationSeconds,
                        photoUri = c.photoUri,
                        onClick = { onOpenCall(call.id) },
                        onCallBack = call.rawNumber.takeIf { it.isNotBlank() }?.let { number ->
                            { CallActions.placeCall(context, number) }
                        },
                        modifier = Modifier.animateItem()
                    )
                }
            }
            if (calls.loadState.append is LoadState.Loading) {
                item(key = "calls-loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showAssignTags) {
        AssignGroupsDialog(
            allTags = allTags,
            assignedIds = tags.map { it.id }.toSet(),
            status = status,
            onToggle = { tagId, checked ->
                if (checked) viewModel.applyTag(tagId) else viewModel.removeTag(tagId)
            },
            onCreate = { name, colorHex -> viewModel.createTag(name, colorHex) },
            onDismiss = {
                showAssignTags = false
                viewModel.clearStatus()
            }
        )
    }
}

@Composable
private fun BackPill(onBack: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
        modifier = Modifier.size(44.dp).clickable(onClick = onBack)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun IconCircle(icon: ImageVector, color: Color, contentColor: Color = Color.White) {
    Surface(color = color, shape = CircleShape, modifier = Modifier.size(46.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        IconCircle(icon, iconColor)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MutedText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun AssignGroupsDialog(
    allTags: List<com.cairn.app.data.local.entity.TagEntity>,
    assignedIds: Set<Long>,
    status: String?,
    onToggle: (Long, Boolean) -> Unit,
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTagName by remember { mutableStateOf("") }
    var newTagColor by remember { mutableStateOf(GroupColorChoices.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Groups, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text("Groups", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column {
                if (allTags.isEmpty()) {
                    MutedText("No groups yet — create your first one below.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(allTags, key = { it.id }) { tag ->
                            val checked = tag.id in assignedIds
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { onToggle(tag.id, !checked) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggle(tag.id, it) }
                                )
                                Box(
                                    Modifier.size(13.dp).clip(CircleShape)
                                        .background(
                                            parseTagColor(
                                                tag.colorHex,
                                                MaterialTheme.colorScheme.primary
                                            )
                                        )
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(tag.name, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    label = { Text("New group") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    GroupColorChoices.forEach { hex ->
                        val selected = hex == newTagColor
                        Box(
                            Modifier.size(34.dp)
                                .clip(CircleShape)
                                .background(parseTagColor(hex, MaterialTheme.colorScheme.primary))
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            3.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { newTagColor = hex }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                PillButton(
                    text = "Create & add",
                    onClick = {
                        onCreate(newTagName, newTagColor)
                        newTagName = ""
                    },
                    icon = Icons.Filled.Add,
                    enabled = newTagName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
                status?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
