package com.cairn.app.ui.screens.tags

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.local.dao.TagCount
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.ContactRow
import com.cairn.app.ui.components.EmptyState
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SearchPill
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.screens.contacts.contactSubtitle
import com.cairn.app.ui.theme.CairnColors

/** Vivid group colors, matching the 1.1 palette. */
internal val GroupColorChoices = listOf(
    "#00D632", "#2E7CF6", "#FF5C8A", "#FFB800",
    "#8B5CF6", "#00B8A9", "#FF6B35", "#FF3B30"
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

private enum class SmartKind(val label: String, val description: String) {
    FAVORITES("Favorites", "People you've starred"),
    FREQUENT("Frequent", "The people you call most"),
    RECENT("Recent", "Recently called"),
    MISSED("Missed calls", "People whose calls you missed")
}

private sealed interface GroupDetailSelection {
    data class Smart(val kind: SmartKind) : GroupDetailSelection
    data class User(val group: TagCount) : GroupDetailSelection
}

/**
 * Groups: smart groups (Favorites / Frequent / Recent / Missed) that fill
 * themselves, plus your own color-coded groups with member previews.
 * Tapping any group opens its member list in-screen; user groups can add /
 * remove people and be deleted. (Tags in the data layer, groups in the UI.)
 */
@Composable
fun TagsScreen(
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    viewModel: TagsViewModel = hiltViewModel()
) {
    val tagCounts by viewModel.tagCounts
        .collectAsStateWithLifecycle<List<TagCount>?>(initialValue = null)
    val allSummaries by viewModel.allSummaries.collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites by viewModel.favoriteSummaries.collectAsStateWithLifecycle(initialValue = emptyList())
    val frequent by viewModel.frequent.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by viewModel.recent.collectAsStateWithLifecycle(initialValue = emptyList())
    val missed by viewModel.missed.collectAsStateWithLifecycle(initialValue = emptyList())
    val status by viewModel.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selection by remember { mutableStateOf<GroupDetailSelection?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var groupToDelete by remember { mutableStateOf<TagCount?>(null) }
    var pickerGroup by remember { mutableStateOf<TagCount?>(null) }

    BackHandler(enabled = selection != null) { selection = null }

    LaunchedEffect(status) {
        status?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    fun smartContacts(kind: SmartKind): List<ContactSummary> = when (kind) {
        SmartKind.FAVORITES -> favorites
        SmartKind.FREQUENT -> frequent
        SmartKind.RECENT -> recent
        SmartKind.MISSED -> missed
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        AnimatedContent(
            targetState = selection,
            transitionSpec = {
                val forward = targetState != null
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) {
                    if (forward) it / 8 else -it / 8
                }).togetherWith(
                    fadeOut(tween(160)) + slideOutHorizontally(tween(160)) {
                        if (forward) -it / 8 else it / 8
                    }
                )
            },
            label = "groupsMode",
            modifier = Modifier.fillMaxSize().padding(padding)
        ) { current ->
            when (current) {
                null -> GroupsOverview(
                    tagCounts = tagCounts,
                    smartContacts = ::smartContacts,
                    viewModel = viewModel,
                    onBack = onBack,
                    onSelect = { selection = it },
                    onCreate = { showCreateDialog = true }
                )
                is GroupDetailSelection.Smart -> GroupDetail(
                    title = current.kind.label,
                    subtitle = current.kind.description,
                    color = smartColor(current.kind),
                    icon = smartIcon(current.kind),
                    members = smartContacts(current.kind),
                    kind = current.kind,
                    removable = false,
                    onBack = { selection = null },
                    onOpenContact = onOpenContact,
                    onCall = { CallActions.placeCall(context, it) },
                    onMessage = { CallActions.sendMessage(context, it) },
                    onRemoveMember = {},
                    onAddPeople = null,
                    onDelete = null
                )
                is GroupDetailSelection.User -> {
                    val membersFlow = remember(current.group.id) {
                        viewModel.summariesForTag(current.group.id)
                    }
                    val members by membersFlow
                        .collectAsStateWithLifecycle(initialValue = emptyList())
                    GroupDetail(
                        title = current.group.name,
                        subtitle = "${members.size} ${if (members.size == 1) "person" else "people"}",
                        color = parseTagColor(current.group.colorHex, CairnColors.green),
                        icon = Icons.Filled.Groups,
                        members = members,
                        kind = null,
                        removable = true,
                        onBack = { selection = null },
                        onOpenContact = onOpenContact,
                        onCall = { CallActions.placeCall(context, it) },
                        onMessage = { CallActions.sendMessage(context, it) },
                        onRemoveMember = { contactId ->
                            viewModel.removeTag(contactId, current.group.id)
                        },
                        onAddPeople = { pickerGroup = current.group },
                        onDelete = { groupToDelete = current.group }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateGroupDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, colorHex ->
                viewModel.createTag(name, colorHex)
                showCreateDialog = false
            }
        )
    }

    groupToDelete?.let { group ->
        AlertDialog(
            onDismissRequest = { groupToDelete = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete group?") },
            text = {
                Text(
                    "\"${group.name}\" will be removed from all contacts. " +
                        "The contacts themselves won't be deleted."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTag(group.id)
                    if ((selection as? GroupDetailSelection.User)?.group?.id == group.id) {
                        selection = null
                    }
                    groupToDelete = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { groupToDelete = null }) { Text("Cancel") }
            }
        )
    }

    pickerGroup?.let { group ->
        AddPeopleDialog(
            group = group,
            allContacts = allSummaries,
            viewModel = viewModel,
            onDismiss = { pickerGroup = null }
        )
    }
}

private fun smartIcon(kind: SmartKind): ImageVector = when (kind) {
    SmartKind.FAVORITES -> Icons.Filled.Star
    SmartKind.FREQUENT -> Icons.Filled.TrendingUp
    SmartKind.RECENT -> Icons.Filled.History
    SmartKind.MISSED -> Icons.AutoMirrored.Filled.CallMissed
}

private fun smartColor(kind: SmartKind): Color = when (kind) {
    SmartKind.FAVORITES -> CairnColors.pink
    SmartKind.FREQUENT -> CairnColors.green
    SmartKind.RECENT -> CairnColors.blue
    SmartKind.MISSED -> CairnColors.danger
}

@Composable
private fun AvatarStack(contacts: List<ContactSummary>, modifier: Modifier = Modifier) {
    val shown = contacts.take(4)
    if (shown.isEmpty()) return
    Box(modifier.height(36.dp).width((36 + (shown.size - 1) * 24).dp)) {
        shown.forEachIndexed { index, contact ->
            CairnAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 36.dp,
                modifier = Modifier
                    .offset(x = (index * 24).dp)
                    .border(2.dp, MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            )
        }
    }
}

@Composable
private fun GroupsOverview(
    tagCounts: List<TagCount>?,
    smartContacts: (SmartKind) -> List<ContactSummary>,
    viewModel: TagsViewModel,
    onBack: () -> Unit,
    onSelect: (GroupDetailSelection) -> Unit,
    onCreate: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        val addInteraction = remember { MutableInteractionSource() }
        CairnHeader(
            title = "Groups",
            subtitle = "Smart groups fill themselves. Yours are up to you.",
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 20.dp),
            trailing = {
                Surface(
                    color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                    modifier = Modifier.size(52.dp)
                        .pressScale(addInteraction)
                        .clickable(interactionSource = addInteraction, indication = null, onClick = onCreate)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Add, contentDescription = "Create group",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                }
            }
        )
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SectionHeader("Smart groups") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmartGroupCard(
                        kind = SmartKind.FAVORITES,
                        contacts = smartContacts(SmartKind.FAVORITES),
                        onClick = { onSelect(GroupDetailSelection.Smart(SmartKind.FAVORITES)) },
                        modifier = Modifier.weight(1f)
                    )
                    SmartGroupCard(
                        kind = SmartKind.FREQUENT,
                        contacts = smartContacts(SmartKind.FREQUENT),
                        onClick = { onSelect(GroupDetailSelection.Smart(SmartKind.FREQUENT)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmartGroupCard(
                        kind = SmartKind.RECENT,
                        contacts = smartContacts(SmartKind.RECENT),
                        onClick = { onSelect(GroupDetailSelection.Smart(SmartKind.RECENT)) },
                        modifier = Modifier.weight(1f)
                    )
                    SmartGroupCard(
                        kind = SmartKind.MISSED,
                        contacts = smartContacts(SmartKind.MISSED),
                        onClick = { onSelect(GroupDetailSelection.Smart(SmartKind.MISSED)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                SectionHeader(
                    "Your groups",
                    trailing = tagCounts?.size?.takeIf { it > 0 }?.toString(),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            when {
                tagCounts == null -> item {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                tagCounts.isEmpty() -> item {
                    CairnCard(onClick = onCreate) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape, modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Groups, contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(27.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Create your first group", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Family, work, the football crew — organize people your way.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Filled.Add, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                else -> items(tagCounts, key = { it.id }, contentType = { "group" }) { group ->
                    UserGroupCard(
                        group = group,
                        viewModel = viewModel,
                        onClick = { onSelect(GroupDetailSelection.User(group)) },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            item {
                PillButton(
                    text = "Create group",
                    onClick = onCreate,
                    icon = Icons.Filled.Add,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun SmartGroupCard(
    kind: SmartKind,
    contacts: List<ContactSummary>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CairnCard(onClick = onClick, modifier = modifier) {
        Surface(color = smartColor(kind), shape = CircleShape, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    smartIcon(kind), contentDescription = null,
                    tint = Color.White, modifier = Modifier.size(25.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            kind.label, style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            // Frequent/Recent/Missed are capped at 30 by the query.
            if (contacts.size >= 30) "30+ people"
            else "${contacts.size} ${if (contacts.size == 1) "person" else "people"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        AvatarStack(contacts)
    }
}

@Composable
private fun UserGroupCard(
    group: TagCount,
    viewModel: TagsViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val membersFlow = remember(group.id) { viewModel.summariesForTag(group.id) }
    val members by membersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val color = parseTagColor(group.colorHex, CairnColors.green)

    CairnCard(onClick = onClick, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = color, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Groups, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(29.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    group.name, style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${group.contactCount} ${if (group.contactCount == 1) "person" else "people"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AvatarStack(members)
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupDetail(
    title: String,
    subtitle: String,
    color: Color,
    icon: ImageVector,
    members: List<ContactSummary>,
    kind: SmartKind?,
    removable: Boolean,
    onBack: () -> Unit,
    onOpenContact: (Long) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onRemoveMember: (Long) -> Unit,
    onAddPeople: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(onClick = onBack)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to groups")
                }
            }
            Spacer(Modifier.width(14.dp))
            Surface(color = color, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(29.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onAddPeople != null || onDelete != null) {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onAddPeople != null) {
                    PillButton(
                        text = "Add people",
                        onClick = onAddPeople,
                        icon = Icons.Filled.PersonAdd,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (onDelete != null) {
                    PillButton(
                        text = "Delete",
                        onClick = onDelete,
                        icon = Icons.Filled.Delete,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
        ) {
            if (members.isEmpty()) {
                item {
                    EmptyState(
                        icon = icon,
                        title = "Nobody here yet",
                        message = when (kind) {
                            SmartKind.FAVORITES ->
                                "Star a contact and they'll appear in Favorites."
                            SmartKind.FREQUENT, SmartKind.RECENT, SmartKind.MISSED ->
                                "This smart group fills itself from your call history."
                            null ->
                                "Add people to this group and they'll show up here."
                        },
                        actionLabel = if (onAddPeople != null) "Add people" else null,
                        onAction = onAddPeople
                    )
                }
            } else {
                items(members, key = { it.id }, contentType = { "contact" }) { contact ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.animateItem()
                    ) {
                        Box(Modifier.weight(1f)) {
                            ContactRow(
                                name = contact.displayName,
                                subtitle = when (kind) {
                                    SmartKind.MISSED -> buildString {
                                        append("${contact.callCount} missed")
                                        contact.primaryNumber?.takeIf { it.isNotBlank() }
                                            ?.let { append(" · $it") }
                                    }
                                    SmartKind.FREQUENT ->
                                        "${contact.callCount} ${if (contact.callCount == 1) "call" else "calls"}" +
                                            (contact.primaryNumber?.takeIf { it.isNotBlank() }
                                                ?.let { " · $it" } ?: "")
                                    else -> contactSubtitle(contact)
                                },
                                photoUri = contact.photoUri,
                                isFavorite = contact.isFavorite,
                                onClick = { onOpenContact(contact.id) },
                                onCall = contact.primaryNumber?.takeIf { it.isNotBlank() }
                                    ?.let { number -> { onCall(number) } },
                                onMessage = contact.primaryNumber?.takeIf { it.isNotBlank() }
                                    ?.let { number -> { onMessage(number) } }
                            )
                        }
                        if (removable) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier.size(38.dp)
                                    .clickable { onRemoveMember(contact.id) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove ${contact.displayName} from $title",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(GroupColorChoices.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = parseTagColor(selectedColor, CairnColors.green),
                    shape = CircleShape, modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Groups, contentDescription = null,
                            tint = Color.White, modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text("Create group", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group name") },
                    placeholder = { Text("Family, Work, Football crew…") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Text("Color", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    GroupColorChoices.forEach { hex ->
                        val selected = hex == selectedColor
                        Box(
                            Modifier.size(36.dp)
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
                                .clickable { selectedColor = hex }
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                PillButton(
                    text = "Create group",
                    onClick = { onCreate(name.trim(), selectedColor) },
                    icon = Icons.Filled.Add,
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddPeopleDialog(
    group: TagCount,
    allContacts: List<ContactSummary>,
    viewModel: TagsViewModel,
    onDismiss: () -> Unit
) {
    val membersFlow = remember(group.id) { viewModel.summariesForTag(group.id) }
    val members by membersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val memberIds = remember(members) { members.map { it.id }.toSet() }
    var query by remember { mutableStateOf("") }
    val visible = remember(allContacts, query) {
        if (query.isBlank()) allContacts
        else allContacts.filter { contact ->
            contact.displayName.contains(query.trim(), ignoreCase = true) ||
                (contact.primaryNumber?.contains(query.trim()) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("People in \"${group.name}\"", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                if (allContacts.isEmpty()) {
                    Text("No contacts yet — import your address book first.")
                } else {
                    SearchPill(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search people"
                    )
                    Spacer(Modifier.height(12.dp))
                    if (visible.isEmpty()) {
                        Text(
                            "No matches for \"$query\".",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(visible, key = { it.id }) { contact ->
                                val checked = contact.id in memberIds
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable {
                                            if (checked) viewModel.removeTag(contact.id, group.id)
                                            else viewModel.applyTag(contact.id, group.id)
                                        }
                                        .padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            if (isChecked) viewModel.applyTag(contact.id, group.id)
                                            else viewModel.removeTag(contact.id, group.id)
                                        }
                                    )
                                    CairnAvatar(
                                        name = contact.displayName,
                                        photoUri = contact.photoUri,
                                        size = 44.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            contact.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            contactSubtitle(contact),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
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
