package com.cairn.app.ui.components

import android.content.Context
import android.telephony.SubscriptionManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.local.dao.ContactSummary
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.theme.CairnColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

// ---------------------------------------------------------------------------
// Preferences access for screens that only need a toggle or two.
// ---------------------------------------------------------------------------

@HiltViewModel
class CairnPrefsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: StateFlow<CairnPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CairnPreferences())

    fun setProfileName(name: String) {
        viewModelScope.launch { preferencesRepository.setProfileName(name) }
    }

    fun setBlocked(number: String, blocked: Boolean) {
        viewModelScope.launch {
            val current = preferencesRepository.current().blockedNumbers
            val normalized = normalizeForBlock(number)
            preferencesRepository.setBlockedNumbers(
                if (blocked) current + normalized else current - normalized
            )
        }
    }
}

@Composable
fun rememberCairnPreferences(): CairnPreferences {
    val viewModel: CairnPrefsViewModel = hiltViewModel()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    return prefs
}

@Composable
fun rememberPrefsViewModel(): CairnPrefsViewModel = hiltViewModel()

fun normalizeForBlock(number: String): String =
    number.filter { it.isDigit() }.takeLast(15)

fun isBlocked(number: String, blockedNumbers: Set<String>): Boolean {
    val normalized = normalizeForBlock(number)
    if (normalized.isEmpty()) return false
    return blockedNumbers.any { normalizeForBlock(it).let { b -> b == normalized || (b.length >= 9 && normalized.endsWith(b.takeLast(9))) } }
}

// ---------------------------------------------------------------------------
// Name formatting / sorting / dedupe (pure logic, unit-tested).
// ---------------------------------------------------------------------------

object ContactDisplay {

    /** Split a display name into (first, rest) when structured parts are absent. */
    fun splitName(displayName: String): Pair<String, String> {
        val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "" to ""
            parts.size == 1 -> parts[0] to ""
            else -> parts.first() to parts.drop(1).joinToString(" ")
        }
    }

    fun formatName(
        displayName: String,
        firstName: String?,
        lastName: String?,
        lastFirst: Boolean
    ): String {
        val (splitFirst, splitLast) = splitName(displayName)
        val first = firstName?.trim()?.takeIf { it.isNotEmpty() } ?: splitFirst
        val last = lastName?.trim()?.takeIf { it.isNotEmpty() } ?: splitLast
        return when {
            first.isEmpty() && last.isEmpty() -> displayName.trim()
            last.isEmpty() -> first
            first.isEmpty() -> last
            lastFirst -> "$last $first"
            else -> "$first $last"
        }
    }

    fun sortKey(
        displayName: String,
        firstName: String?,
        lastName: String?,
        sortByLastName: Boolean
    ): String {
        val (splitFirst, splitLast) = splitName(displayName)
        val first = firstName?.trim()?.takeIf { it.isNotEmpty() } ?: splitFirst
        val last = lastName?.trim()?.takeIf { it.isNotEmpty() } ?: splitLast
        val primary = if (sortByLastName) last.ifEmpty { first } else first.ifEmpty { last }
        val secondary = if (sortByLastName) first else last
        return "$primary $secondary".trim().lowercase(Locale.ROOT)
    }

    fun sectionLetterFor(sortKey: String): String {
        val c = sortKey.trim().firstOrNull() ?: return "#"
        return if (c.isLetter()) c.uppercaseChar().toString() else "#"
    }

    /**
     * Apply Contacts Settings preferences to a summary list: which contacts
     * to display, duplicate hiding, and sort order. Pure and unit-tested.
     */
    fun applyPreferences(
        contacts: List<ContactSummary>,
        sortByLastName: Boolean,
        hideDuplicates: Boolean,
        contactsToDisplay: String
    ): List<ContactSummary> {
        var result = when (contactsToDisplay.lowercase(Locale.ROOT)) {
            "phone" -> contacts.filter { !it.primaryNumber.isNullOrBlank() }
            "favorites" -> contacts.filter { it.isFavorite }
            else -> contacts
        }
        if (hideDuplicates) {
            val seen = HashSet<String>()
            result = result.filter { contact ->
                val digits = contact.primaryNumber?.filter { it.isDigit() }.orEmpty()
                val key = contact.displayName.trim().lowercase(Locale.ROOT) + "|" +
                    if (digits.length >= 7) digits.takeLast(9) else digits
                seen.add(key)
            }
        }
        return result.sortedWith(
            compareBy<ContactSummary> {
                sortKey(it.displayName, it.firstName, it.lastName, sortByLastName)
            }.thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }
}

// ---------------------------------------------------------------------------
// Recents swipe mapping (pure logic, unit-tested).
// ---------------------------------------------------------------------------

enum class SwipeAction { CALL, DELETE }

object RecentsSwipe {
    /** Swipe right (start-to-end) calls back; swipe left deletes (with undo). */
    fun actionFor(startToEnd: Boolean): SwipeAction =
        if (startToEnd) SwipeAction.CALL else SwipeAction.DELETE
}

// ---------------------------------------------------------------------------
// SIM presence (best effort; telephony owns actual placement).
// ---------------------------------------------------------------------------

data class SimSlotInfo(val slot: Int, val label: String)

fun activeSims(context: Context): List<SimSlotInfo> {
    return try {
        val manager = context.getSystemService(SubscriptionManager::class.java)
        val infos = manager?.activeSubscriptionInfoList.orEmpty()
        if (infos.isEmpty()) {
            listOf(SimSlotInfo(0, "SIM 1"))
        } else {
            infos.sortedBy { it.simSlotIndex }.map { info ->
                val carrier = info.carrierName?.toString()?.trim().orEmpty()
                val display = info.displayName?.toString()?.trim().orEmpty()
                val name = carrier.ifEmpty { display }
                SimSlotInfo(
                    slot = info.simSlotIndex,
                    label = if (name.isEmpty()) "SIM ${info.simSlotIndex + 1}"
                    else "SIM ${info.simSlotIndex + 1} · $name"
                )
            }
        }
    } catch (e: SecurityException) {
        // Without READ_PHONE_STATE some OEMs hide subscriptions; assume one
        // SIM and let the call launcher's picker handle dual-SIM devices.
        listOf(SimSlotInfo(0, "SIM 1"))
    } catch (e: Exception) {
        listOf(SimSlotInfo(0, "SIM 1"))
    }
}

@Composable
fun rememberActiveSims(): List<SimSlotInfo> {
    val context = LocalContext.current
    return remember(context) { activeSims(context) }
}

// ---------------------------------------------------------------------------
// Shared v1.2 UI pieces.
// ---------------------------------------------------------------------------

/** Top-right Search + Settings pill, like the stock dialer screenshots. */
@Composable
fun SearchSettingsPill(
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    settingsDescription: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            Box(
                Modifier.size(38.dp).clickable(onClick = onSearch),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Search, contentDescription = "Search", modifier = Modifier.size(20.dp))
            }
            Box(
                Modifier.size(38.dp).clickable(onClick = onSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = settingsDescription,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** Tiny SIM / HD / label badge shown on recents rows. */
@Composable
fun MiniBadge(text: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    Surface(
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = modifier
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/** T9 keypad shared by the dialer screen and the Recents pull-up sheet. */
@Composable
fun CairnKeypad(
    keySize: Dp,
    onKey: (String) -> Unit,
    onZeroLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("*" to "", "0" to "+", "#" to "")
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { (digit, letters) ->
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(keySize).pressScale(interaction)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onKey(digit) },
                                onLongClick = if (digit == "0") onZeroLongPress else null
                            )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                digit,
                                fontSize = (keySize.value * 0.42f).sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (keySize.value * 0.45f).sp
                            )
                            if (letters.isNotEmpty()) {
                                Text(
                                    letters,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Green call pill row: SIM 1 / SIM 2 buttons when dual-SIM, otherwise one
 * Call button, plus a WhatsApp button when the enhancement is on and
 * WhatsApp is installed. [onCall] receives the SIM slot (null = let the
 * call launcher decide / ask).
 */
@Composable
fun SimCallPillRow(
    number: String,
    onCall: (simSlot: Int?) -> Unit,
    modifier: Modifier = Modifier,
    showWhatsApp: Boolean = true
) {
    val context = LocalContext.current
    val prefs = rememberCairnPreferences()
    val sims = rememberActiveSims()
    val enabled = number.isNotBlank()
    val whatsappInstalled = remember(context) { CallActions.isWhatsAppInstalled(context) }
    val whatsappVisible = showWhatsApp && prefs.whatsappEnhancement && whatsappInstalled

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (sims.size >= 2) {
            sims.take(2).forEach { sim ->
                SimCallButton(
                    label = "SIM ${sim.slot + 1}",
                    enabled = enabled,
                    onClick = { onCall(sim.slot) },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            SimCallButton(
                label = "Call",
                enabled = enabled,
                onClick = { onCall(null) },
                modifier = Modifier.weight(1f)
            )
        }
        if (whatsappVisible) {
            val interaction = remember { MutableInteractionSource() }
            Surface(
                color = Color(0xFF25D366).copy(alpha = if (enabled) 1f else 0.35f),
                shape = CircleShape,
                modifier = Modifier.size(58.dp).pressScale(interaction)
                    .clickable(
                        interactionSource = interaction, indication = null,
                        enabled = enabled
                    ) { CallActions.openWhatsApp(context, number) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "WhatsApp $number",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SimCallButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = CairnColors.green.copy(alpha = if (enabled) 1f else 0.35f),
        shape = CircleShape,
        modifier = modifier.height(58.dp).pressScale(interaction)
            .clickable(
                interactionSource = interaction, indication = null,
                enabled = enabled, onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp)
        ) {
            Icon(
                Icons.Filled.Call, contentDescription = null,
                tint = Color.Black, modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label, color = Color.Black,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Round WhatsApp action for detail screens; renders nothing when unavailable. */
@Composable
fun WhatsAppRoundAction(number: String?, modifier: Modifier = Modifier, size: Dp = 60.dp) {
    val context = LocalContext.current
    val prefs = rememberCairnPreferences()
    val whatsappInstalled = remember(context) { CallActions.isWhatsAppInstalled(context) }
    if (number.isNullOrBlank() || !prefs.whatsappEnhancement || !whatsappInstalled) return
    RoundAction(
        icon = Icons.AutoMirrored.Filled.Chat,
        label = "WhatsApp",
        onClick = { CallActions.openWhatsApp(context, number) },
        containerColor = Color(0xFF25D366),
        contentColor = Color.White,
        modifier = modifier,
        size = size
    )
}

// ---------------------------------------------------------------------------
// v1.3 reference dialpad pieces: plain keys (no circles) and one combined
// green SIM1|SIM2 pill. Used by the Recents dialpad sheet and DialerScreen.
// ---------------------------------------------------------------------------

/**
 * Plain T9 keypad like the stock reference: bare digit (~28sp) with small
 * grey letters under it, generous spacing, subtle ripple + press scale.
 * No circular key backgrounds.
 */
@Composable
fun PlainKeypad(
    onKey: (String) -> Unit,
    onZeroLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 60.dp
) {
    val rows = listOf(
        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("*" to "", "0" to "+", "#" to "")
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (digit, letters) ->
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(1f).height(keyHeight)
                            .clip(RoundedCornerShape(20.dp))
                            .pressScale(interaction)
                            .combinedClickable(
                                interactionSource = interaction,
                                // Default indication = subtle bounded ripple.
                                onClick = { onKey(digit) },
                                onLongClick = if (digit == "0") onZeroLongPress else null
                            )
                    ) {
                        Text(
                            digit,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 30.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            letters.ifEmpty { " " },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 2.sp,
                            lineHeight = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * ONE combined green call pill like the reference: dual-SIM splits into
 * SIM 1 | SIM 2 halves with a hairline divider (phone icon in each half),
 * single-SIM is one "Call" pill. Green is fixed ([CairnColors.green]),
 * independent of the accent colour. A green WhatsApp circle sits to the
 * right when the enhancement is on and WhatsApp is installed.
 * [onCall] receives the SIM slot (null = let the call launcher decide).
 */
@Composable
fun CombinedSimCallPill(
    number: String,
    onCall: (simSlot: Int?) -> Unit,
    modifier: Modifier = Modifier,
    showWhatsApp: Boolean = true
) {
    val context = LocalContext.current
    val prefs = rememberCairnPreferences()
    val sims = rememberActiveSims()
    val enabled = number.isNotBlank()
    val whatsappInstalled = remember(context) { CallActions.isWhatsAppInstalled(context) }
    val whatsappVisible = showWhatsApp && prefs.whatsappEnhancement && whatsappInstalled

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = CairnColors.green.copy(alpha = if (enabled) 1f else 0.35f),
            shape = CircleShape,
            modifier = Modifier.weight(1f).height(56.dp)
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (sims.size >= 2) {
                    sims.take(2).forEachIndexed { index, sim ->
                        if (index > 0) {
                            Box(
                                Modifier.width(1.dp).height(28.dp)
                                    .background(Color.Black.copy(alpha = 0.25f), CircleShape)
                            )
                        }
                        CombinedSimHalf(
                            label = "SIM ${sim.slot + 1}",
                            enabled = enabled,
                            onClick = { onCall(sim.slot) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    CombinedSimHalf(
                        label = "Call",
                        enabled = enabled,
                        onClick = { onCall(null) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (whatsappVisible) {
            val interaction = remember { MutableInteractionSource() }
            Surface(
                color = Color(0xFF25D366).copy(alpha = if (enabled) 1f else 0.35f),
                shape = CircleShape,
                modifier = Modifier.size(56.dp).pressScale(interaction)
                    .clickable(
                        interactionSource = interaction, indication = null,
                        enabled = enabled
                    ) { CallActions.openWhatsApp(context, number) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "WhatsApp $number",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CombinedSimHalf(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxSize()
            .pressScale(interaction)
            .clickable(
                interactionSource = interaction, indication = null,
                enabled = enabled, onClick = onClick
            )
            .padding(horizontal = 8.dp)
    ) {
        Icon(
            Icons.Filled.Call, contentDescription = null,
            tint = Color.Black, modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label, color = Color.Black,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
