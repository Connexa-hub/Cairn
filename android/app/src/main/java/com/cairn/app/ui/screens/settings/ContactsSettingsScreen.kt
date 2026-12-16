package com.cairn.app.ui.screens.settings

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.entity.AddressEntity
import com.cairn.app.data.local.entity.ContactEntity
import com.cairn.app.data.local.entity.EmailEntity
import com.cairn.app.data.local.entity.NoteEntity
import com.cairn.app.data.local.entity.PhoneNumberEntity
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.domain.DuplicateMerge
import com.cairn.app.domain.DuplicateMerger
import com.cairn.app.domain.VCard
import com.cairn.app.domain.VCardAddress
import com.cairn.app.domain.VCardContact
import com.cairn.app.domain.VCardEmail
import com.cairn.app.domain.VCardPhone
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Contacts Settings (from Contacts).
 *
 * Preferences written here, consumed by the contacts list:
 *  - contactsToDisplay: "all" | "phone" | "favorites"
 *  - defaultStorage: "device" or an account name
 *  - hideDuplicates, sortByLastName, nameFormatLastFirst: booleans
 *  - blockedNumbers: shared with Call Settings
 */
@HiltViewModel
class ContactsSettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val contactDao: ContactDao,
    private val duplicateMerger: DuplicateMerger
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    val duplicateGroups: StateFlow<List<DuplicateMerge.Group>> =
        contactDao.observeAllList()
            .map { contacts ->
                DuplicateMerge.groupDuplicates(
                    contacts.map { DuplicateMerge.Candidate(it.id, it.displayName, it.createdAt) }
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun showMessage(text: String) { _message.value = text }
    fun clearMessage() { _message.value = null }

    private fun set(block: suspend () -> Unit) = viewModelScope.launch { block() }

    fun setContactsToDisplay(value: String) = set { preferencesRepository.setContactsToDisplay(value) }
    fun setDefaultStorage(value: String) = set { preferencesRepository.setDefaultStorage(value) }
    fun setHideDuplicates(on: Boolean) = set { preferencesRepository.setHideDuplicates(on) }
    fun setSortByLastName(on: Boolean) = set { preferencesRepository.setSortByLastName(on) }
    fun setNameFormatLastFirst(on: Boolean) = set { preferencesRepository.setNameFormatLastFirst(on) }
    fun setBlockedNumbers(numbers: Set<String>) = set { preferencesRepository.setBlockedNumbers(numbers) }

    fun mergeGroup(group: DuplicateMerge.Group) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { duplicateMerger.merge(group) }
                .onSuccess { outcome ->
                    _message.value = "Merged ${outcome.mergedCount + 1} contacts into " +
                        "\"${group.displayName}\" — numbers, emails, tags, notes and " +
                        "call history combined."
                }
                .onFailure { _message.value = "Merge failed: ${it.message ?: "unknown error"}" }
            _busy.value = false
        }
    }

    fun mergeAllGroups() {
        viewModelScope.launch {
            _busy.value = true
            val groups = duplicateGroups.value
            var merged = 0
            for (group in groups) {
                runCatching { duplicateMerger.merge(group) }
                    .onSuccess { merged += it.mergedCount }
            }
            _message.value = if (merged > 0) {
                "Merged $merged duplicate contacts across ${groups.size} names."
            } else {
                "Nothing was merged."
            }
            _busy.value = false
        }
    }

    /** Export every Cairn contact as one .vcf document. */
    fun exportVCard(context: Context, uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val contacts = contactDao.observeAllList().first()
                val vcardContacts = contacts.map { contact ->
                    VCardContact(
                        displayName = contact.displayName,
                        firstName = contact.firstName,
                        lastName = contact.lastName,
                        phones = contactDao.observeNumbersForContact(contact.id).first()
                            .map { VCardPhone(it.number, it.label) },
                        emails = contactDao.observeEmailsForContact(contact.id).first()
                            .map { VCardEmail(it.address, it.label) },
                        addresses = contactDao.observeAddressesForContact(contact.id).first()
                            .map {
                                VCardAddress(
                                    it.street, it.city, it.region,
                                    it.postalCode, it.country, it.label
                                )
                            },
                        note = contactDao.observeNotes("contact", contact.id).first()
                            .joinToString("\n\n") { it.body }
                            .takeIf { it.isNotBlank() },
                        isFavorite = contact.isFavorite
                    )
                }
                val text = VCard.encode(vcardContacts)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("Couldn't open the chosen file")
                }
                contacts.size
            }.onSuccess { count ->
                _message.value = "Exported $count contacts to vCard. " +
                    "Photos aren't included in the file."
            }.onFailure {
                _message.value = "Export failed: ${it.message ?: "unknown error"}"
            }
            _busy.value = false
        }
    }

    /**
     * Import a .vcf file into the Cairn database. A card whose number
     * already belongs to a Cairn contact updates that contact with any
     * missing numbers/emails instead of creating a duplicate.
     */
    fun importVCard(context: Context, uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Couldn't open the chosen file")
                }
                val cards = VCard.parse(text)
                var created = 0
                var updated = 0
                for (card in cards) {
                    val existing = card.phones.firstNotNullOfOrNull { phone ->
                        contactDao.findByNormalizedNumber(normalizeNumber(phone.number))
                    }
                    if (existing != null) {
                        addMissingChildren(existing.id, card)
                        updated++
                    } else {
                        val id = contactDao.upsert(
                            ContactEntity(
                                displayName = card.displayName,
                                firstName = card.firstName,
                                lastName = card.lastName,
                                isFavorite = card.isFavorite
                            )
                        )
                        addMissingChildren(id, card)
                        card.note?.let {
                            contactDao.addNote(NoteEntity(ownerType = "contact", ownerId = id, body = it))
                        }
                        created++
                    }
                }
                Triple(cards.size, created, updated)
            }.onSuccess { (total, created, updated) ->
                _message.value = when {
                    total == 0 -> "No contacts found in that file. Is it a .vcf?"
                    else -> "Imported $total contacts: $created new, $updated merged " +
                        "into existing contacts. Photos in the file were skipped."
                }
            }.onFailure {
                _message.value = "Import failed: ${it.message ?: "unknown error"}"
            }
            _busy.value = false
        }
    }

    private suspend fun addMissingChildren(contactId: Long, card: VCardContact) {
        val existingNumbers = contactDao.observeNumbersForContact(contactId).first()
        val newNumbers = card.phones
            .map { phone ->
                PhoneNumberEntity(
                    contactId = contactId,
                    number = phone.number,
                    normalizedNumber = normalizeNumber(phone.number),
                    label = phone.label
                )
            }
            .filter { candidate ->
                candidate.normalizedNumber.isNotEmpty() &&
                    existingNumbers.none { it.normalizedNumber == candidate.normalizedNumber }
            }
            .distinctBy { it.normalizedNumber }
        if (newNumbers.isNotEmpty()) contactDao.upsertPhoneNumbers(newNumbers)

        val existingEmails = contactDao.observeEmailsForContact(contactId).first()
        val newEmails = card.emails
            .filter { candidate ->
                existingEmails.none { it.address.equals(candidate.address, ignoreCase = true) }
            }
            .distinctBy { it.address.lowercase() }
            .map { EmailEntity(contactId = contactId, address = it.address, label = it.label) }
        if (newEmails.isNotEmpty()) contactDao.upsertEmails(newEmails)

        if (card.addresses.isNotEmpty()) {
            val existingAddresses = contactDao.observeAddressesForContact(contactId).first()
            val newAddresses = card.addresses
                .filter { candidate ->
                    existingAddresses.none {
                        it.street == candidate.street && it.city == candidate.city &&
                            it.postalCode == candidate.postalCode
                    }
                }
                .map {
                    AddressEntity(
                        contactId = contactId,
                        street = it.street, city = it.city, region = it.region,
                        postalCode = it.postalCode, country = it.country, label = it.label
                    )
                }
            if (newAddresses.isNotEmpty()) contactDao.upsertAddresses(newAddresses)
        }
    }

    private fun normalizeNumber(number: String): String {
        val trimmed = number.trim()
        val digits = trimmed.filter { it.isDigit() }
        // International prefix written as 00… is the same number as +…
        return if (trimmed.startsWith("00")) digits.drop(2) else digits
    }
}

@Composable
fun ContactsSettingsScreen(
    onBack: () -> Unit,
    viewModel: ContactsSettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val duplicateGroups by viewModel.duplicateGroups.collectAsStateWithLifecycle()

    // AccountManager without GET_ACCOUNTS only ever returns accounts this
    // app owns (usually none) — show what's visible, explain the rest.
    val accounts = remember {
        runCatching {
            AccountManager.get(context).accounts
                .map { it.name to it.type }
                .distinct()
        }.getOrDefault(emptyList())
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/vcard")
    ) { uri -> if (uri != null) viewModel.exportVCard(context, uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importVCard(context, uri) }

    var displayPickerOpen by remember { mutableStateOf(false) }
    var storagePickerOpen by remember { mutableStateOf(false) }
    var sortPickerOpen by remember { mutableStateOf(false) }
    var nameFormatPickerOpen by remember { mutableStateOf(false) }
    var mergeConfirm by remember { mutableStateOf<DuplicateMerge.Group?>(null) }
    var mergeAllConfirm by remember { mutableStateOf(false) }

    fun openSystem(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { viewModel.showMessage("That system screen isn't available on this device.") }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(
                com.cairn.app.ui.components.imeAwareInsets(WindowInsets.navigationBars)
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Contacts Settings",
            subtitle = "Accounts, display, duplicates and vCard.",
            onBack = onBack
        )

        if (message != null) {
            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Text(
                        message!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = viewModel::clearMessage) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss")
                    }
                }
            }
        }
        if (busy) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 12.dp)
                )
                Text(
                    "Working…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsSection("Accounts") {
            CairnCard {
                if (accounts.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CairnAvatar(name = "Device", size = 50.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Device contacts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Cairn archives contacts on this phone. Android " +
                                    "doesn't let apps list your Google/other " +
                                    "accounts without a special permission Cairn " +
                                    "doesn't ask for.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    accounts.forEachIndexed { index, (name, type) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CairnAvatar(name = name, size = 50.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    type,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (index != accounts.lastIndex) SettingsDivider()
                    }
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.AccountCircle,
                    title = "Manage accounts",
                    subtitle = "Add or sync accounts in system settings"
                ) { openSystem(Intent(Settings.ACTION_SYNC_SETTINGS)) }
            }
        }

        SettingsSection("Display") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Contacts,
                    title = "Contacts to display",
                    subtitle = "Which contacts the list shows",
                    value = when (preferences.contactsToDisplay) {
                        "phone" -> "Phone"
                        "favorites" -> "Favorites"
                        else -> "All"
                    }
                ) { displayPickerOpen = true }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Storage,
                    title = "Default Storage",
                    subtitle = "Where new contacts are saved",
                    value = if (preferences.defaultStorage == "device") {
                        "Device"
                    } else {
                        preferences.defaultStorage
                    }
                ) { storagePickerOpen = true }
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Default.VisibilityOff,
                    title = "Hide Duplicate Contacts",
                    subtitle = "Collapse same-name contacts in the list",
                    checked = preferences.hideDuplicates,
                    onCheckedChange = viewModel::setHideDuplicates,
                    explanation = "Hiding only affects the list — nothing is deleted. " +
                        "Use Merge below to actually combine duplicates."
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.SortByAlpha,
                    title = "Sort by",
                    subtitle = "Alphabetical order of the contacts list",
                    value = if (preferences.sortByLastName) "Last name" else "First name"
                ) { sortPickerOpen = true }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Person,
                    title = "Name Format",
                    subtitle = "How names are written in the list",
                    value = if (preferences.nameFormatLastFirst) "Last, First" else "First Last"
                ) { nameFormatPickerOpen = true }
            }
        }

        SettingsSection("Blocked") {
            BlockedNumbersCard(
                blockedNumbers = preferences.blockedNumbers,
                onChange = viewModel::setBlockedNumbers
            )
        }

        SettingsSection("Merge Contacts with Same Name") {
            if (duplicateGroups.isEmpty()) {
                CairnCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CairnAvatar(name = "✓", size = 50.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "No duplicates found",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Every name in your archive is unique right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Text(
                    "${duplicateGroups.size} names have duplicates. Merging keeps " +
                        "the oldest contact and combines every number, email, " +
                        "address, tag, note and call-history entry into it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(12.dp))
                duplicateGroups.forEach { group ->
                    CairnCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CairnAvatar(name = group.displayName, size = 54.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    group.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${group.members.size} contacts with this name",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape
                            ) {
                                Text(
                                    "×${group.members.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "Merge ${group.members.size} into one",
                            icon = Icons.Default.MergeType,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { mergeConfirm = group }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (duplicateGroups.size > 1) {
                    PillButton(
                        text = "Merge all ${duplicateGroups.size} groups",
                        icon = Icons.Default.MergeType,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { mergeAllConfirm = true }
                    )
                }
            }
        }

        SettingsSection("Import / Export Contacts") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.FileDownload,
                    title = "Export to vCard (.vcf)",
                    subtitle = "Save every contact to a file you choose"
                ) {
                    runCatching { exportLauncher.launch("cairn-contacts.vcf") }
                        .onFailure { viewModel.showMessage("No file picker on this device.") }
                }
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.FileUpload,
                    title = "Import from vCard (.vcf)",
                    subtitle = "Add contacts from a file into Cairn"
                ) {
                    runCatching {
                        importLauncher.launch(arrayOf("text/vcard", "text/x-vcard", "*/*"))
                    }.onFailure { viewModel.showMessage("No file picker on this device.") }
                }
            }
            SettingsNote(
                "vCard carries names, numbers, emails, addresses and notes. " +
                    "Contact photos aren't included in exports and are skipped " +
                    "on import. Importing a number Cairn already knows updates " +
                    "that contact instead of duplicating it."
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (displayPickerOpen) {
        SettingsChoiceDialog(
            title = "Contacts to display",
            options = listOf(
                "all" to "All contacts",
                "phone" to "Phone contacts only",
                "favorites" to "Favorites only"
            ),
            selected = preferences.contactsToDisplay,
            onSelect = viewModel::setContactsToDisplay,
            onDismiss = { displayPickerOpen = false }
        )
    }
    if (storagePickerOpen) {
        SettingsChoiceDialog(
            title = "Default Storage",
            options = listOf("device" to "Device (Cairn archive)") +
                accounts.map { (name, _) -> name to name },
            selected = preferences.defaultStorage,
            onSelect = viewModel::setDefaultStorage,
            onDismiss = { storagePickerOpen = false }
        )
    }
    if (sortPickerOpen) {
        SettingsChoiceDialog(
            title = "Sort by",
            options = listOf("first" to "First name", "last" to "Last name"),
            selected = if (preferences.sortByLastName) "last" else "first",
            onSelect = { viewModel.setSortByLastName(it == "last") },
            onDismiss = { sortPickerOpen = false }
        )
    }
    if (nameFormatPickerOpen) {
        SettingsChoiceDialog(
            title = "Name Format",
            options = listOf(
                "first_last" to "First Last (Ada Lovelace)",
                "last_first" to "Last, First (Lovelace, Ada)"
            ),
            selected = if (preferences.nameFormatLastFirst) "last_first" else "first_last",
            onSelect = { viewModel.setNameFormatLastFirst(it == "last_first") },
            onDismiss = { nameFormatPickerOpen = false }
        )
    }
    mergeConfirm?.let { group ->
        AlertDialog(
            onDismissRequest = { mergeConfirm = null },
            title = { Text("Merge \"${group.displayName}\"?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "${group.members.size} contacts share this name. Cairn keeps " +
                        "the oldest one and combines all numbers, emails, " +
                        "addresses, tags, notes and call history into it, then " +
                        "deletes the other ${group.duplicates.size}. " +
                        "This can't be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    mergeConfirm = null
                    viewModel.mergeGroup(group)
                }) { Text("Merge") }
            },
            dismissButton = {
                TextButton(onClick = { mergeConfirm = null }) { Text("Cancel") }
            }
        )
    }
    if (mergeAllConfirm) {
        AlertDialog(
            onDismissRequest = { mergeAllConfirm = false },
            title = { Text("Merge all duplicates?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "All ${duplicateGroups.size} same-name groups will be merged, " +
                        "keeping the oldest contact in each and combining " +
                        "everything into it. This can't be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    mergeAllConfirm = false
                    viewModel.mergeAllGroups()
                }) { Text("Merge all") }
            },
            dismissButton = {
                TextButton(onClick = { mergeAllConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
