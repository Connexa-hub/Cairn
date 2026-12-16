package com.cairn.app.ui.screens.editor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class EditorUiState(
    val loaded: Boolean = false,
    val draft: ContactDraft = ContactDraft(),
    val allGroups: List<String> = emptyList(),
    val saving: Boolean = false,
    val savedContactId: Long? = null,
    val message: String? = null
)

@HiltViewModel
class ContactEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val contactRepository: ContactRepository
) : ViewModel() {

    private val contactId: Long = savedStateHandle.get<Long>("contactId") ?: 0L
    private val initialNumber: String = savedStateHandle.get<String>("number").orEmpty()
    private var androidLookupKey: String? = null
    /** Set once the Cairn-side save succeeds, so a retry updates, not duplicates. */
    private var savedId: Long? = null

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val groups = contactRepository.tags().first().map { it.name }
            if (contactId > 0) {
                val contact = contactRepository.contact(contactId).first()
                if (contact != null) {
                    androidLookupKey = contact.androidLookupKey
                    val numbers = contactRepository.numbersFor(contactId).first()
                    val emails = contactRepository.emailsFor(contactId).first()
                    val addresses = contactRepository.addressesFor(contactId).first()
                    val notes = contactRepository.notesFor(contactId).first()
                    val tags = contactRepository.tagsFor(contactId).first()
                    val (splitFirst, splitLast) =
                        com.cairn.app.ui.components.ContactDisplay.splitName(contact.displayName)
                    _state.value = EditorUiState(
                        loaded = true,
                        allGroups = groups,
                        draft = ContactDraft(
                            firstName = contact.firstName ?: splitFirst,
                            lastName = contact.lastName ?: splitLast,
                            numbers = numbers.map { EditorField(it.number, it.label) }
                                .let { existing ->
                                    // "Add to existing contact": append the
                                    // new number if it isn't already there.
                                    val digits = initialNumber.filter { it.isDigit() }
                                    if (initialNumber.isNotBlank() &&
                                        existing.none {
                                            it.value.filter { ch -> ch.isDigit() }
                                                .endsWith(digits.takeLast(9))
                                        }
                                    ) {
                                        existing + EditorField(initialNumber, "mobile")
                                    } else {
                                        existing
                                    }
                                }
                                .ifEmpty { listOf(EditorField(label = "mobile")) },
                            emails = emails.map { EditorField(it.address, it.label) },
                            addresses = addresses.map {
                                EditorField(
                                    listOfNotNull(it.street, it.city, it.region, it.postalCode, it.country)
                                        .filter { part -> part.isNotBlank() }
                                        .joinToString(", "),
                                    it.label
                                )
                            },
                            photoUri = contact.photoUri,
                            groups = tags.map { it.name },
                            notes = notes.firstOrNull()?.body.orEmpty(),
                            isFavorite = contact.isFavorite
                        )
                    )
                    return@launch
                }
            }
            _state.value = EditorUiState(
                loaded = true,
                allGroups = groups,
                draft = ContactDraft(
                    numbers = listOf(
                        EditorField(value = initialNumber, label = "mobile")
                    )
                )
            )
        }
    }

    fun update(transform: (ContactDraft) -> ContactDraft) {
        _state.value = _state.value.copy(draft = transform(_state.value.draft), message = null)
    }

    /** Copy a picked photo into app storage so it survives permission loss. */
    fun setPhoto(source: Uri) {
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "contact_photos").apply { mkdirs() }
                    val file = File(dir, "${UUID.randomUUID()}.img")
                    context.contentResolver.openInputStream(source)?.use { input ->
                        file.outputStream().use { input.copyTo(it) }
                    } ?: error("Couldn't read that photo")
                    Uri.fromFile(file).toString()
                }.getOrNull()
            }
            if (copied != null) {
                update { it.copy(photoUri = copied) }
            } else {
                _state.value = _state.value.copy(message = "Couldn't load that photo.")
            }
        }
    }

    fun save(writeContactsGranted: Boolean) {
        val draft = _state.value.draft
        val errors = EditorValidation.validate(draft)
        if (errors.isNotEmpty()) {
            _state.value = _state.value.copy(message = errors.first())
            return
        }
        if (_state.value.saving) return
        _state.value = _state.value.copy(saving = true, message = null)
        viewModelScope.launch {
            try {
                val id = contactRepository.saveContact(
                    existingId = savedId ?: contactId.takeIf { it > 0 },
                    displayName = draft.displayName,
                    firstName = draft.firstName,
                    lastName = draft.lastName,
                    photoUri = draft.photoUri,
                    isFavorite = draft.isFavorite,
                    androidLookupKey = androidLookupKey,
                    numbers = draft.cleanNumbers.map { it.value to it.label },
                    emails = draft.cleanEmails.map { it.value to it.label },
                    addresses = draft.cleanAddresses.map { it.value to it.label },
                    tagNames = draft.cleanGroups,
                    note = draft.notes
                )
                savedId = id
                var message: String? = null
                if (writeContactsGranted) {
                    when (val result = withContext(Dispatchers.IO) {
                        SystemContactsWriter.write(context, draft, androidLookupKey)
                    }) {
                        is SystemContactsWriter.Result.Success -> {
                            result.lookupKey?.let { key ->
                                androidLookupKey = key
                                contactRepository.setLookupKey(id, key)
                            }
                        }
                        is SystemContactsWriter.Result.Failure -> message = result.message
                    }
                } else {
                    message = "Saved in Cairn. Allow contacts access to also sync " +
                        "with your phone's address book."
                }
                // Only leave the editor on a clean save. If system sync
                // failed, stay here with the message so Save can be
                // retried (the Cairn copy is already safe).
                _state.value = _state.value.copy(
                    saving = false,
                    savedContactId = if (message == null) id else null,
                    message = message
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    saving = false,
                    message = "Couldn't save that contact. Check the " +
                        "details and try again."
                )
            }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}

/**
 * Cairn's own contact editor (create + edit). Saves to the Cairn archive and
 * writes through to the system contacts provider — the stock editor is
 * never opened.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactEditorScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit = { onBack() },
    viewModel: ContactEditorViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft = state.draft
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) viewModel.setPhoto(uri) }

    fun hasWritePermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.WRITE_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED

    // READ+WRITE together: saving needs WRITE, and finding the right
    // account to save under (device vs Google) needs READ.
    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.save(result[Manifest.permission.WRITE_CONTACTS] == true)
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.savedContactId) {
        // Give a sync-failure message a moment to be seen before leaving.
        val id = state.savedContactId ?: return@LaunchedEffect
        if (state.message == null) onSaved(id)
        else scope.launch {
            kotlinx.coroutines.delay(1600)
            onSaved(id)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = com.cairn.app.ui.components.imeAwareInsets(WindowInsets.systemBars),
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        if (!state.loaded) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 20.dp, vertical = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                CairnHeader(
                    title = if (draft.displayName.isBlank()) "New contact" else "Edit contact",
                    subtitle = "Saved in Cairn and synced to your phone's contacts.",
                    onBack = onBack
                )
            }

            item(key = "photo") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        CairnAvatar(
                            name = draft.displayName.ifBlank { "?" },
                            photoUri = draft.photoUri,
                            size = 84.dp
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                            modifier = Modifier.size(34.dp)
                                .align(Alignment.BottomEnd)
                                .clickable { photoPicker.launch("image/*") }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.CameraAlt,
                                    contentDescription = "Choose photo",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        PillButton(
                            text = if (draft.photoUri == null) "Add photo" else "Change photo",
                            onClick = { photoPicker.launch("image/*") },
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                        if (draft.photoUri != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Remove photo",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable {
                                    viewModel.update { it.copy(photoUri = null) }
                                }
                            )
                        }
                    }
                }
            }

            item(key = "name") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Name")
                    OutlinedTextField(
                        value = draft.firstName,
                        onValueChange = { v -> viewModel.update { it.copy(firstName = v) } },
                        label = { Text("First name") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.lastName,
                        onValueChange = { v -> viewModel.update { it.copy(lastName = v) } },
                        label = { Text("Last name") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "numbers") {
                FieldListEditor(
                    title = "Phone numbers",
                    fields = draft.numbers,
                    labels = PHONE_LABELS,
                    placeholder = "Phone number",
                    keyboardType = KeyboardType.Phone,
                    addLabel = "Add number",
                    onChange = { fields -> viewModel.update { it.copy(numbers = fields) } }
                )
            }

            item(key = "emails") {
                FieldListEditor(
                    title = "Emails",
                    fields = draft.emails,
                    labels = EMAIL_LABELS,
                    placeholder = "Email address",
                    keyboardType = KeyboardType.Email,
                    addLabel = "Add email",
                    onChange = { fields -> viewModel.update { it.copy(emails = fields) } }
                )
            }

            item(key = "addresses") {
                FieldListEditor(
                    title = "Addresses",
                    fields = draft.addresses,
                    labels = ADDRESS_LABELS,
                    placeholder = "Street, city…",
                    keyboardType = KeyboardType.Text,
                    addLabel = "Add address",
                    onChange = { fields -> viewModel.update { it.copy(addresses = fields) } }
                )
            }

            item(key = "groups") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Groups")
                    var newGroup by remember { mutableStateOf("") }
                    val known = (state.allGroups + draft.groups)
                        .distinctBy { it.lowercase() }.sorted()
                    if (known.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            known.forEach { group ->
                                val selected = draft.groups.any {
                                    it.equals(group, ignoreCase = true)
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        viewModel.update { d ->
                                            d.copy(
                                                groups = if (selected) {
                                                    d.groups.filterNot {
                                                        it.equals(group, ignoreCase = true)
                                                    }
                                                } else d.groups + group
                                            )
                                        }
                                    },
                                    label = { Text(group) }
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newGroup,
                            onValueChange = { newGroup = it },
                            label = { Text("New group") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        PillButton(
                            text = "Add",
                            onClick = {
                                val name = newGroup.trim()
                                if (name.isNotEmpty()) {
                                    viewModel.update { it.copy(groups = it.groups + name) }
                                    newGroup = ""
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item(key = "notes-favorite") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Notes")
                    OutlinedTextField(
                        value = draft.notes,
                        onValueChange = { v -> viewModel.update { it.copy(notes = v) } },
                        label = { Text("Notes") },
                        minLines = 2,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                viewModel.update { it.copy(isFavorite = !it.isFavorite) }
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Icon(
                            if (draft.isFavorite) Icons.Filled.Star
                            else Icons.Filled.StarBorder,
                            contentDescription = null,
                            tint = if (draft.isFavorite) CairnColors.amber
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Favorite",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = draft.isFavorite,
                            onCheckedChange = { v ->
                                viewModel.update { it.copy(isFavorite = v) }
                            }
                        )
                    }
                }
            }

            item(key = "save") {
                Spacer(Modifier.height(6.dp))
                PillButton(
                    text = if (state.saving) "Saving…" else "Save contact",
                    enabled = !state.saving,
                    onClick = {
                        if (hasWritePermission()) viewModel.save(true)
                        else writePermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.WRITE_CONTACTS
                                )
                            )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun FieldListEditor(
    title: String,
    fields: List<EditorField>,
    labels: List<String>,
    placeholder: String,
    keyboardType: KeyboardType,
    addLabel: String,
    onChange: (List<EditorField>) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title)
        fields.forEachIndexed { index, field ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabelPicker(
                    label = field.label,
                    labels = labels,
                    onPick = { picked ->
                        onChange(fields.mapIndexed { i, f ->
                            if (i == index) f.copy(label = picked) else f
                        })
                    }
                )
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = field.value,
                    onValueChange = { v ->
                        onChange(fields.mapIndexed { i, f ->
                            if (i == index) f.copy(value = v) else f
                        })
                    },
                    label = { Text(placeholder) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    onChange(fields.filterIndexed { i, _ -> i != index })
                }) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Remove $placeholder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable {
                onChange(fields + EditorField(label = labels.first()))
            }.padding(vertical = 4.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Add, contentDescription = addLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                addLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun LabelPicker(label: String, labels: List<String>, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            modifier = Modifier.clickable { expanded = true }
        ) {
            Text(
                label.replaceFirstChar { it.titlecase(Locale.ROOT) },
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            labels.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(option.replaceFirstChar { it.titlecase(Locale.ROOT) })
                    },
                    onClick = {
                        onPick(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
