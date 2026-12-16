package com.cairn.app.telephony

import android.annotation.SuppressLint

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.components.pressScale
import kotlinx.coroutines.launch

/**
 * One usable SIM / phone account for placing a call.
 *
 * [slot] is the physical SIM slot index (0 = SIM 1, 1 = SIM 2) when the
 * platform tells us; [label] is the human "SIM 1" style name, [carrier] the
 * network/display name, and [handle] the Telecom account to pin the call to
 * (null when we could see the subscription but not match a phone account —
 * the call then goes out on the system default account).
 */
data class SimOption(
    val slot: Int,
    val label: String,
    val carrier: String,
    val handle: PhoneAccountHandle?
)

/**
 * Dual-SIM discovery + the "which SIM?" decision.
 *
 * Decision order (see [resolveSlot]): a remembered per-contact SIM wins,
 * then the global sim1/sim2 mode, otherwise null meaning "ask the user".
 * With a single SIM there is nothing to ask, so that slot is returned.
 */
object SimSelection {

    /**
     * SIMs the device can call from right now. Combines Telecom's
     * call-capable phone accounts (the handles needed to pin a call) with
     * SubscriptionManager's carrier names / slot indices. Every platform
     * call is guarded: without READ_PHONE_STATE (and not the default
     * dialer) these APIs throw or return empty, in which case we degrade
     * to whatever subset is visible, possibly an empty list.
     */
    @SuppressLint("MissingPermission") // guarded by runCatching; degrades without permission
    fun options(context: Context): List<SimOption> {
        val appContext = context.applicationContext
        val telecom = runCatching {
            appContext.getSystemService(TelecomManager::class.java)
        }.getOrNull()
        val handles: List<PhoneAccountHandle> = runCatching {
            telecom?.callCapablePhoneAccounts ?: emptyList()
        }.getOrDefault(emptyList())

        val subscriptions = runCatching {
            val sm = appContext.getSystemService(SubscriptionManager::class.java)
            @Suppress("MissingPermission")
            sm?.activeSubscriptionInfoList ?: emptyList()
        }.getOrDefault(emptyList())
            .filter { it.simSlotIndex >= 0 }
            .sortedBy { it.simSlotIndex }

        if (subscriptions.isNotEmpty()) {
            return subscriptions.mapIndexed { index, sub ->
                // SIM phone accounts use the subscription id as account id
                // on AOSP/OEM telephony stacks; fall back to positional
                // matching only when counts line up exactly (extra SIP /
                // VoIP accounts would otherwise shift the pairing).
                val handle = handles.firstOrNull { it.id == sub.subscriptionId.toString() }
                    ?: if (handles.size == subscriptions.size) handles.getOrNull(index) else null
                val carrier = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                    ?: sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: phoneAccountLabel(telecom, handle)
                    ?: "SIM ${sub.simSlotIndex + 1}"
                SimOption(
                    slot = sub.simSlotIndex,
                    label = "SIM ${sub.simSlotIndex + 1}",
                    carrier = carrier,
                    handle = handle
                )
            }
        }

        // No subscription visibility (permission): phone accounts in the
        // order Telecom reports them, which is slot order on dual-SIM
        // devices in practice.
        return handles.mapIndexed { index, handle ->
            SimOption(
                slot = index,
                label = "SIM ${index + 1}",
                carrier = phoneAccountLabel(telecom, handle) ?: "SIM ${index + 1}",
                handle = handle
            )
        }
    }

    private fun phoneAccountLabel(
        telecom: TelecomManager?,
        handle: PhoneAccountHandle?
    ): String? {
        if (telecom == null || handle == null) return null
        return runCatching {
            val account = telecom.getPhoneAccount(handle)
            account?.label?.toString()?.takeIf { it.isNotBlank() }
                ?: account?.shortDescription?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /** The Telecom handle for [slot], or null if that SIM is not usable now. */
    fun handleForSlot(context: Context, slot: Int): PhoneAccountHandle? =
        options(context).firstOrNull { it.slot == slot }?.handle

    fun optionForSlot(context: Context, slot: Int): SimOption? =
        options(context).firstOrNull { it.slot == slot }

    /** True when the user actually has a SIM choice to make. */
    fun isDualSim(context: Context): Boolean = options(context).size > 1

    /**
     * Which slot to call from, or null to ask. Per-contact memory beats the
     * global mode; stale slots (SIM removed since they were saved) are
     * ignored rather than pinning a call to a dead account.
     */
    fun resolveSlot(
        prefs: CairnPreferences,
        contactId: Long?,
        options: List<SimOption>
    ): Int? = resolveSlot(
        simSelectionMode = prefs.simSelectionMode,
        perContactSim = prefs.perContactSim,
        contactId = contactId,
        availableSlots = options.map { it.slot }
    )

    /** Pure core of [resolveSlot], extracted for unit tests. */
    fun resolveSlot(
        simSelectionMode: String,
        perContactSim: String,
        contactId: Long?,
        availableSlots: List<Int>
    ): Int? {
        if (availableSlots.isEmpty()) return null
        if (availableSlots.size == 1) return availableSlots.first()
        if (contactId != null) {
            parsePerContactSim(perContactSim)[contactId]
                ?.takeIf { it in availableSlots }
                ?.let { return it }
        }
        return when (simSelectionMode.trim().lowercase()) {
            "sim1" -> 0.takeIf { it in availableSlots }
            "sim2" -> 1.takeIf { it in availableSlots }
            else -> null // "ask" (and anything unrecognised): ask.
        }
    }

    /**
     * Parse the stored "contactId=slot;contactId=slot" per-contact map.
     * Tolerant of whitespace and junk entries; later entries win. Mirrors
     * [PreferencesRepository.parsePerContactSim] (kept pure here so the
     * decision logic is unit-testable without DataStore).
     */
    fun parsePerContactSim(raw: String): Map<Long, Int> =
        raw.split(";").mapNotNull { part ->
            val kv = part.split("=")
            if (kv.size != 2) return@mapNotNull null
            val id = kv[0].trim().toLongOrNull() ?: return@mapNotNull null
            val slot = kv[1].trim().toIntOrNull() ?: return@mapNotNull null
            if (slot < 0) null else id to slot
        }.toMap()

    /** Whether we may read subscription/carrier details right now. */
    fun hasPhoneStatePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.READ_PHONE_NUMBERS
                ) == PackageManager.PERMISSION_GRANTED)
}

/**
 * A call launcher for any screen:
 *
 * ```
 * val call = rememberCallLauncher()
 * call(number, contactId)          // contactId may be null
 * val callContact = rememberCallLauncher(contact.id)
 * callContact(number, null)        // falls back to the remembered id
 * ```
 *
 * Single SIM, a remembered per-contact SIM, or a global SIM 1/SIM 2 mode
 * calls immediately. Dual SIM + "ask" shows the SIM picker sheet (with a
 * "remember for this contact" option when a contact id is known, and a
 * WhatsApp row when that enhancement is on and WhatsApp is installed).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberCallLauncher(
    contactId: Long? = null
): (number: String, contactId: Long?) -> Unit {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val repository = remember(appContext) { PreferencesRepository(appContext) }
    val prefs by repository.preferences.collectAsState(initial = CairnPreferences())
    val currentPrefs by rememberUpdatedState(prefs)
    val scope = rememberCoroutineScope()

    var pendingNumber by remember { mutableStateOf<String?>(null) }
    var pendingContactId by remember { mutableStateOf<Long?>(null) }
    var pendingOptions by remember { mutableStateOf<List<SimOption>>(emptyList()) }
    var rememberChoice by remember { mutableStateOf(false) }

    val launcher = remember(appContext, contactId) {
        { number: String, callContactId: Long? ->
            val clean = number.trim()
            if (clean.isNotEmpty()) {
                val effectiveContactId = callContactId ?: contactId
                val options = SimSelection.options(appContext)
                val slot = SimSelection.resolveSlot(currentPrefs, effectiveContactId, options)
                if (slot != null || options.size < 2) {
                    CallActions.placeCall(appContext, clean, slot)
                } else {
                    pendingNumber = clean
                    pendingContactId = effectiveContactId
                    pendingOptions = options
                    rememberChoice = false
                }
            }
            Unit
        }
    }

    val number = pendingNumber
    if (number != null) {
        val accent = Color(currentPrefs.accentColorArgb)
        val onAccent = if (accent.luminance() > 0.45f) Color.Black else Color.White
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pendingNumber = null },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    "Call with",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    number,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(20.dp))

                pendingOptions.forEach { option ->
                    SimPickerRow(option = option, accent = accent, onAccent = onAccent) {
                        val forContact = pendingContactId
                        if (rememberChoice && forContact != null) {
                            scope.launch {
                                runCatching { repository.setPerContactSim(forContact, option.slot) }
                            }
                        }
                        pendingNumber = null
                        CallActions.placeCall(appContext, number, option.slot)
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (currentPrefs.whatsappEnhancement &&
                    CallActions.isWhatsAppInstalled(appContext)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pendingNumber = null
                                CallActions.openWhatsApp(appContext, number)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF25D366)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Chat,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "WhatsApp",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Message on WhatsApp instead",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (pendingContactId != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { rememberChoice = !rememberChoice }
                            .padding(horizontal = 6.dp, vertical = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    if (rememberChoice) accent
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    1.dp,
                                    if (rememberChoice) accent
                                    else MaterialTheme.colorScheme.outline,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (rememberChoice) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Remember for this contact",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    return launcher
}

@Composable
private fun SimPickerRow(
    option: SimOption,
    accent: Color,
    onAccent: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.SimCard,
                    contentDescription = null,
                    tint = onAccent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    option.carrier,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    option.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Call,
                        contentDescription = "Call with ${option.label}",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
