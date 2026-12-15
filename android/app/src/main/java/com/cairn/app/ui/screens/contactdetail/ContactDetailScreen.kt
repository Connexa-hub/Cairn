package com.cairn.app.ui.screens.contactdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.cairn.app.data.local.entity.AddressEntity
import com.cairn.app.ui.components.CallRow
import com.cairn.app.ui.screens.tags.parseTagColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun formatAddress(address: AddressEntity): String =
    listOfNotNull(address.street, address.city, address.region, address.postalCode, address.country)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")

private fun formatNoteDate(epochMillis: Long): String =
    DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a")
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

private fun labelText(label: String): String =
    label.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ContactDetailScreen(
    contactId: Long,
    onOpenCall: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: ContactDetailViewModel = hiltViewModel()
) {
    val contact by viewModel.contact.collectAsStateWithLifecycle(initialValue = null)
    val numbers by viewModel.numbers.collectAsStateWithLifecycle(initialValue = emptyList())
    val emails by viewModel.emails.collectAsStateWithLifecycle(initialValue = emptyList())
    val addresses by viewModel.addresses.collectAsStateWithLifecycle(initialValue = emptyList())
    val notes by viewModel.notes.collectAsStateWithLifecycle(initialValue = emptyList())
    val tags by viewModel.tags.collectAsStateWithLifecycle(initialValue = emptyList())
    val allTags by viewModel.allTags.collectAsStateWithLifecycle(initialValue = emptyList())
    val status by viewModel.status.collectAsStateWithLifecycle()
    val calls = viewModel.calls.collectAsLazyPagingItems()

    var noteDraft by remember(contactId) { mutableStateOf("") }
    var showAssignTags by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(contact?.displayName ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val isFav = contact?.isFavorite ?: false
                    IconButton(onClick = { viewModel.toggleFavorite(isFav) }) {
                        Icon(
                            if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Favorite"
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            contact?.displayName?.take(1)?.uppercase() ?: "?",
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        contact?.displayName ?: "",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    numbers.firstOrNull()?.let {
                        Text(it.number, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Tags
            item {
                SectionHeader("Tags")
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (tags.isEmpty()) {
                        Text(
                            "No tags yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tags.forEach { tag ->
                                AssistChip(
                                    onClick = { showAssignTags = true },
                                    label = { Text(tag.name) },
                                    leadingIcon = {
                                        Box(
                                            Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    parseTagColor(
                                                        tag.colorHex,
                                                        MaterialTheme.colorScheme.primary
                                                    )
                                                )
                                        )
                                    }
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showAssignTags = true }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Assign tags")
                    }
                }
            }

            // Phone numbers
            item { SectionHeader("Phone numbers") }
            if (numbers.isEmpty()) {
                item { EmptySectionText("No phone numbers for this contact.") }
            } else {
                items(numbers, key = { it.id }) { number ->
                    ListItem(
                        headlineContent = { Text(number.number) },
                        supportingContent = { Text(labelText(number.label)) }
                    )
                }
            }

            // Emails
            if (emails.isNotEmpty()) {
                item { SectionHeader("Emails") }
                items(emails, key = { it.id }) { email ->
                    ListItem(
                        headlineContent = { Text(email.address) },
                        supportingContent = { Text(labelText(email.label)) }
                    )
                }
            }

            // Addresses
            if (addresses.isNotEmpty()) {
                item { SectionHeader("Addresses") }
                items(addresses, key = { it.id }) { address ->
                    ListItem(
                        headlineContent = { Text(formatAddress(address)) },
                        supportingContent = { Text(labelText(address.label)) }
                    )
                }
            }

            // Notes
            item { SectionHeader("Notes") }
            if (notes.isEmpty()) {
                item { EmptySectionText("No notes yet — jot down anything worth remembering.") }
            } else {
                items(notes, key = { it.id }) { note ->
                    ListItem(
                        headlineContent = { Text(note.body) },
                        supportingContent = { Text(formatNoteDate(note.createdAt)) }
                    )
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("Add a note") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            viewModel.addNote(noteDraft)
                            noteDraft = ""
                        },
                        enabled = noteDraft.isNotBlank(),
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Add note") }
                }
            }

            // Call history
            item { SectionHeader("Call history") }
            if (calls.itemCount == 0 && calls.loadState.refresh !is LoadState.Loading) {
                item { EmptySectionText("No archived calls with this contact yet.") }
            }
            items(calls.itemCount) { index ->
                calls[index]?.let { call ->
                    CallRow(call = call, onClick = { onOpenCall(call.id) })
                }
            }
        }
    }

    if (showAssignTags) {
        val assignedIds = remember(tags) { tags.map { it.id }.toSet() }
        var newTagName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showAssignTags = false
                viewModel.clearStatus()
            },
            title = { Text("Assign tags") },
            text = {
                Column {
                    if (allTags.isEmpty()) {
                        Text("No tags yet — create your first one below.")
                    } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(allTags, key = { it.id }) { tag ->
                                val checked = tag.id in assignedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (checked) viewModel.removeTag(tag.id)
                                            else viewModel.applyTag(tag.id)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            if (isChecked) viewModel.applyTag(tag.id)
                                            else viewModel.removeTag(tag.id)
                                        }
                                    )
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(
                                                parseTagColor(
                                                    tag.colorHex,
                                                    MaterialTheme.colorScheme.primary
                                                )
                                            )
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(tag.name)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newTagName,
                            onValueChange = { newTagName = it },
                            label = { Text("New tag") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                viewModel.createTag(newTagName)
                                newTagName = ""
                            },
                            enabled = newTagName.isNotBlank()
                        ) { Text("Create & add") }
                    }
                    status?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showAssignTags = false
                    viewModel.clearStatus()
                }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun EmptySectionText(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}
