package com.cairn.app.ui.screens.tags

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.entity.TagEntity

private val TagColorChoices = listOf(
    "#FF7A33", "#3DDC84", "#3A6B8A", "#4A8A6B",
    "#8A5A3A", "#6B5A8A", "#FF5C5C", "#E0B341"
)

/** Parses "#RRGGBB" / "#AARRGGBB" without depending on android.graphics.Color. */
internal fun parseTagColor(colorHex: String, fallback: Color): Color {
    val hex = colorHex.trim().removePrefix("#")
    val value = hex.toLongOrNull(16) ?: return fallback
    return when (hex.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> fallback
    }
}

/** Tag management: create/delete tags, expand a tag to see its contacts,
 *  remove contacts from a tag, and add contacts via a checkbox picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    viewModel: TagsViewModel = hiltViewModel()
) {
    val tags by viewModel.tags.collectAsStateWithLifecycle(initialValue = emptyList())
    val status by viewModel.status.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var expandedTagId by remember { mutableStateOf<Long?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var tagToDelete by remember { mutableStateOf<TagEntity?>(null) }
    var pickerTag by remember { mutableStateOf<TagEntity?>(null) }

    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tags") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Create tag")
            }
        }
    ) { padding ->
        if (tags.isEmpty()) {
            Box(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No tags yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Create a tag to group contacts — family, work, anything you like.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { showCreateDialog = true }) { Text("Create tag") }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(tags, key = { it.id }) { tag ->
                    val expanded = expandedTagId == tag.id
                    ListItem(
                        modifier = Modifier.clickable {
                            expandedTagId = if (expanded) null else tag.id
                        },
                        leadingContent = {
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        parseTagColor(tag.colorHex, MaterialTheme.colorScheme.primary)
                                    )
                            )
                        },
                        headlineContent = { Text(tag.name) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { pickerTag = tag }) {
                                    Icon(
                                        Icons.Default.PersonAdd,
                                        contentDescription = "Add contacts to ${tag.name}"
                                    )
                                }
                                IconButton(onClick = { tagToDelete = tag }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete ${tag.name}"
                                    )
                                }
                                Icon(
                                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (expanded) "Collapse" else "Expand"
                                )
                            }
                        }
                    )
                    if (expanded) {
                        val membersFlow = remember(tag.id) { viewModel.contactsForTag(tag.id) }
                        val members by membersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                        Column(Modifier.padding(start = 32.dp, end = 8.dp, bottom = 8.dp)) {
                            if (members.isEmpty()) {
                                Text(
                                    "No contacts with this tag yet.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            } else {
                                members.forEach { contact ->
                                    ListItem(
                                        modifier = Modifier.clickable { onOpenContact(contact.id) },
                                        headlineContent = { Text(contact.displayName) },
                                        trailingContent = {
                                            IconButton(
                                                onClick = { viewModel.removeTag(contact.id, tag.id) }
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove ${contact.displayName} from ${tag.name}"
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                            TextButton(onClick = { pickerTag = tag }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Add contacts")
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateTagDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, colorHex ->
                viewModel.createTag(name, colorHex)
                showCreateDialog = false
            }
        )
    }

    tagToDelete?.let { tag ->
        AlertDialog(
            onDismissRequest = { tagToDelete = null },
            title = { Text("Delete tag?") },
            text = {
                Text("\"${tag.name}\" will be removed from all contacts. The contacts themselves won't be deleted.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTag(tag.id)
                    if (expandedTagId == tag.id) expandedTagId = null
                    tagToDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { tagToDelete = null }) { Text("Cancel") }
            }
        )
    }

    pickerTag?.let { tag ->
        AddContactsDialog(
            tag = tag,
            viewModel = viewModel,
            onDismiss = { pickerTag = null }
        )
    }
}

@Composable
private fun CreateTagDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(TagColorChoices.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create tag") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tag name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Text("Color", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagColorChoices.forEach { hex ->
                        val selected = hex == selectedColor
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(parseTagColor(hex, MaterialTheme.colorScheme.primary))
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            2.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name.trim(), selectedColor) },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddContactsDialog(
    tag: TagEntity,
    viewModel: TagsViewModel,
    onDismiss: () -> Unit
) {
    val allContacts by viewModel.allContacts.collectAsStateWithLifecycle(initialValue = emptyList())
    val membersFlow = remember(tag.id) { viewModel.contactsForTag(tag.id) }
    val members by membersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val memberIds = remember(members) { members.map { it.id }.toSet() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contacts in \"${tag.name}\"") },
        text = {
            if (allContacts.isEmpty()) {
                Text("No contacts yet — import your address book first.")
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(allContacts, key = { it.id }) { contact ->
                        val checked = contact.id in memberIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) {
                                        viewModel.removeTag(contact.id, tag.id)
                                    } else {
                                        viewModel.applyTag(contact.id, tag.id)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        viewModel.applyTag(contact.id, tag.id)
                                    } else {
                                        viewModel.removeTag(contact.id, tag.id)
                                    }
                                }
                            )
                            Text(contact.displayName)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
