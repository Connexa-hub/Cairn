package com.cairn.app.telephony

import android.telecom.Call
import android.telecom.CallAudioState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.RoundAction
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors
import com.cairn.app.worker.normalizeNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * In-call UI driven entirely by [CallManager]. Robust over fancy: every
 * Telecom value may be null/transitional, and the screen finishes itself
 * when no live call remains.
 */
@Composable
fun InCallScreen(
    contactRepository: ContactRepository,
    onFinished: () -> Unit,
    onAddCall: () -> Unit
) {
    val calls by CallManager.calls.collectAsStateWithLifecycle()
    val audioState by CallManager.audioState.collectAsStateWithLifecycle()
    val primary = calls.firstOrNull { !it.isDisconnected } ?: calls.firstOrNull()
    val others = calls.filter { it !== primary && !it.isDisconnected }

    // No call (ended, or launched from a stale notification): leave.
    LaunchedEffect(calls) {
        if (calls.isEmpty()) {
            delay(400)
            if (CallManager.calls.value.isEmpty()) onFinished()
        } else if (calls.all { it.isDisconnected }) {
            delay(1_400) // let "Call ended" be seen
            if (!CallManager.hasLiveCalls()) onFinished()
        }
    }

    // Resolve the caller against the Cairn archive; fall back gracefully.
    var contactName by remember { mutableStateOf<String?>(null) }
    var contactPhoto by remember { mutableStateOf<String?>(null) }
    val number = primary?.number
    LaunchedEffect(number) {
        contactName = null
        contactPhoto = null
        if (!number.isNullOrBlank()) {
            val contact = runCatching {
                contactRepository.findByNumber(normalizeNumber(number))
            }.getOrNull()
            contactName = contact?.displayName
            contactPhoto = contact?.photoUri
        }
    }

    // Call timer, ticking once a second while connected.
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val connectTime = primary?.connectTimeMillis ?: 0L
    LaunchedEffect(primary?.state, connectTime) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000)
        }
    }

    var showKeypad by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }

    val displayName = contactName ?: primary?.displayName ?: number ?: "Unknown caller"
    val stateLabel = when {
        primary == null -> "No call"
        primary.isRinging -> "Incoming call"
        primary.state == Call.STATE_DIALING || primary.state == Call.STATE_CONNECTING -> "Calling…"
        primary.state == Call.STATE_NEW || primary.state == Call.STATE_SELECT_PHONE_ACCOUNT -> "Connecting…"
        primary.isOnHold -> "On hold"
        primary.isActive && connectTime > 0L -> formatElapsed(nowMillis - connectTime)
        primary.isActive -> "Connected"
        primary.isDisconnected -> primary.disconnectCause ?: "Call ended"
        else -> "Call"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(36.dp))
        CairnAvatar(name = displayName, photoUri = contactPhoto, size = 132.dp)
        Spacer(Modifier.height(24.dp))
        Text(
            displayName,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!number.isNullOrBlank() && number != displayName) {
            Spacer(Modifier.height(6.dp))
            Text(
                number,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape) {
            Text(
                stateLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (primary?.isRinging == true) CairnColors.green
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }

        if (others.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            others.forEach { other ->
                OtherCallRow(other)
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.weight(1f))

        AnimatedVisibility(
            visible = showKeypad && primary != null && !primary.isRinging,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (dtmfDigits.isNotEmpty()) {
                    Text(
                        dtmfDigits,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                }
                DtmfPad(onDigit = { digit ->
                    dtmfDigits += digit
                    primary?.let { CallManager.playDtmf(it.call, digit) }
                }, onDigitReleased = {
                    primary?.let { CallManager.stopDtmf(it.call) }
                })
                Spacer(Modifier.height(16.dp))
            }
        }

        if (primary != null && primary.isRinging) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 36.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallPillButton(
                    icon = Icons.Filled.CallEnd, label = "Decline",
                    containerColor = CairnColors.danger, contentColor = Color.White
                ) { CallManager.declineOrEnd(primary.call) }
                CallPillButton(
                    icon = Icons.Filled.Call, label = "Answer",
                    containerColor = CairnColors.green, contentColor = Color.Black
                ) { CallManager.answer(primary.call) }
            }
        } else if (primary != null && !primary.isDisconnected) {
            val muted = audioState?.isMuted == true
            val route = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
            val routeLabel = CallManager.audioRouteLabel(route)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                RoundAction(
                    icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = if (muted) "Unmute" else "Mute",
                    onClick = { CallManager.toggleMuted() },
                    containerColor = if (muted) CairnColors.green
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (muted) Color.Black
                    else MaterialTheme.colorScheme.onSurface
                )
                RoundAction(
                    icon = when (route) {
                        CallAudioState.ROUTE_BLUETOOTH -> Icons.Filled.Bluetooth
                        CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Filled.Headset
                        else -> Icons.Filled.VolumeUp
                    },
                    label = routeLabel,
                    onClick = { CallManager.cycleAudioRoute() },
                    containerColor = if (route == CallAudioState.ROUTE_SPEAKER ||
                        route == CallAudioState.ROUTE_BLUETOOTH
                    ) CairnColors.green else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (route == CallAudioState.ROUTE_SPEAKER ||
                        route == CallAudioState.ROUTE_BLUETOOTH
                    ) Color.Black else MaterialTheme.colorScheme.onSurface
                )
                RoundAction(
                    icon = Icons.Filled.Dialpad,
                    label = "Keypad",
                    onClick = { showKeypad = !showKeypad },
                    containerColor = if (showKeypad) CairnColors.green
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (showKeypad) Color.Black
                    else MaterialTheme.colorScheme.onSurface
                )
                RoundAction(
                    icon = if (primary.isOnHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    label = if (primary.isOnHold) "Resume" else "Hold",
                    onClick = { CallManager.toggleHold(primary) },
                    containerColor = if (primary.isOnHold) CairnColors.green
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (primary.isOnHold) Color.Black
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                RoundAction(
                    icon = Icons.Filled.PersonAdd,
                    label = "Add call",
                    onClick = onAddCall
                )
                if (primary.canSwap || others.isNotEmpty()) {
                    RoundAction(
                        icon = Icons.Filled.SwapCalls,
                        label = "Swap",
                        onClick = {
                            if (primary.canSwap) CallManager.swap(primary)
                            else others.firstOrNull()?.let { other ->
                                // No conference swap: hold current, resume other.
                                if (other.isOnHold) CallManager.unhold(other.call)
                                else if (primary.isActive) CallManager.hold(primary.call)
                            }
                        }
                    )
                }
                if (primary.canMerge || primary.conferenceableCount > 0) {
                    RoundAction(
                        icon = Icons.Filled.CallMerge,
                        label = "Merge",
                        onClick = { CallManager.merge(primary) }
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            CallPillButton(
                icon = Icons.Filled.CallEnd, label = "End",
                containerColor = CairnColors.danger, contentColor = Color.White,
                modifier = Modifier.padding(bottom = 32.dp)
            ) { CallManager.declineOrEnd(primary.call) }
        } else {
            Spacer(Modifier.height(110.dp))
        }
    }
}

@Composable
private fun OtherCallRow(other: CallManager.CallSnapshot) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            CairnAvatar(name = other.displayName ?: other.number, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    other.displayName ?: other.number ?: "Unknown caller",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        other.isRinging -> "Incoming call waiting"
                        other.isOnHold -> "On hold"
                        other.isActive -> "Connected"
                        other.isDialing -> "Calling…"
                        else -> "Call"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (other.isRinging) {
                Text(
                    "Answer",
                    style = MaterialTheme.typography.labelLarge,
                    color = CairnColors.green,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { CallManager.answer(other.call) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            } else if (other.isOnHold) {
                Text(
                    "Resume",
                    style = MaterialTheme.typography.labelLarge,
                    color = CairnColors.green,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { CallManager.unhold(other.call) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Text(
                "End",
                style = MaterialTheme.typography.labelLarge,
                color = CairnColors.danger,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { CallManager.declineOrEnd(other.call) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun CallPillButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Surface(
        color = containerColor,
        shape = CircleShape,
        modifier = modifier
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 34.dp, vertical = 18.dp)
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = contentColor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DtmfPad(onDigit: (Char) -> Unit, onDigitReleased: () -> Unit) {
    val rows = listOf("123", "456", "789", "*0#")
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { digit ->
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(64.dp)
                            .pressScale(interaction)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = {
                                    onDigit(digit)
                                    scope.launch {
                                        delay(160)
                                        onDigitReleased()
                                    }
                                }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                digit.toString(),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatElapsed(elapsedMillis: Long): String {
    val totalSeconds = (elapsedMillis / 1_000).coerceAtLeast(0)
    val h = totalSeconds / 3_600
    val m = (totalSeconds % 3_600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
