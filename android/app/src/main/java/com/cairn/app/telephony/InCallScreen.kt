package com.cairn.app.telephony

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors
import com.cairn.app.worker.normalizeNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Flagship in-call UI driven entirely by [CallManager].
 *
 * Full-bleed backdrop, in priority order: the contact's photo, the user's
 * call wallpaper (image or looping muted video), else an accent gradient
 * with a huge avatar. A vignette keeps the name (top) and the glass
 * button cluster (bottom quarter) readable over any backdrop. Robust
 * over fancy: every Telecom value may be null/transitional, corrupt
 * wallpaper media falls back to the gradient, and the screen finishes
 * itself when no live call remains.
 */
@Composable
fun InCallScreen(
    contactRepository: ContactRepository,
    prefs: CairnPreferences = CairnPreferences(),
    onFinished: () -> Unit,
    onAddCall: () -> Unit
) {
    val context = LocalContext.current
    val calls by CallManager.calls.collectAsStateWithLifecycle()
    val audioState by CallManager.audioState.collectAsStateWithLifecycle()
    val primary = calls.firstOrNull { !it.isDisconnected } ?: calls.firstOrNull()
    val others = calls.filter { it !== primary && !it.isDisconnected }

    val accent = Color(prefs.accentColorArgb)
    val onAccent = if (accent.luminance() > 0.45f) Color.Black else Color.White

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
    var contactResolved by remember { mutableStateOf(false) }
    val number = primary?.number
    LaunchedEffect(number) {
        contactName = null
        contactPhoto = null
        contactResolved = false
        if (!number.isNullOrBlank()) {
            val contact = runCatching {
                contactRepository.findByNumber(normalizeNumber(number))
            }.getOrNull()
            contactName = contact?.displayName
            contactPhoto = contact?.photoUri
        }
        contactResolved = true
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

    val isUnknown = contactResolved && contactName == null && primary?.displayName == null
    val displayName = when {
        prefs.callerIdDisplay == "number_only" && !number.isNullOrBlank() -> number
        else -> contactName ?: primary?.displayName ?: number ?: "Unknown caller"
    }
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

    // SIM badge: match the call's Telecom account back to a SIM option.
    val simBadge = remember(primary?.accountHandleId) {
        val options = runCatching { SimSelection.options(context) }.getOrDefault(emptyList())
        val matched = primary?.accountHandleId?.let { id ->
            options.firstOrNull { it.handle?.id == id }
        }
        when {
            matched != null && options.size > 1 -> "${matched.label} • ${matched.carrier}"
            matched != null && primary?.isDialing == true -> "${matched.label} • ${matched.carrier}"
            else -> null
        }
    }

    // ---- Backdrop ----
    val wallpaperFile = remember(prefs.callWallpaperPath) {
        CallWallpaper.fileFor(prefs.callWallpaperPath)
    }
    var videoFailed by remember(prefs.callWallpaperPath) { mutableStateOf(false) }

    val contactBitmap by produceState<ImageBitmap?>(initialValue = null, contactPhoto) {
        value = null
        val uri = contactPhoto
        if (!uri.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) { decodeSampledUri(context, uri) }
        }
    }
    val wallpaperBitmap by produceState<ImageBitmap?>(
        initialValue = null, wallpaperFile?.absolutePath, prefs.callWallpaperIsVideo
    ) {
        value = null
        val file = wallpaperFile
        if (file != null && !prefs.callWallpaperIsVideo) {
            value = withContext(Dispatchers.IO) { decodeSampledFile(file) }
        }
    }

    val hasPhoto = contactBitmap != null
    val showVideo = !hasPhoto && wallpaperFile != null &&
        prefs.callWallpaperIsVideo && !videoFailed
    val hasWallpaperImage = !hasPhoto && wallpaperBitmap != null
    val hasImagery = hasPhoto || showVideo || hasWallpaperImage
    // Light theme only recolours the no-imagery gradient variant; over a
    // photo/wallpaper the cinematic dark treatment always wins.
    val lightUi = prefs.themeMode == "light" && contactPhoto == null && wallpaperFile == null
    val foreground = if (lightUi) Color.Black else Color.White
    val foregroundMuted = foreground.copy(alpha = 0.78f)
    val glass = if (lightUi) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.38f)
    val glassBorder = if (lightUi) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.20f)
    val textShadow = if (hasImagery) {
        Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 14f)
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (lightUi) Color(0xFFF4F4F2) else Color.Black)
    ) {
        // Backdrop layer.
        when {
            hasPhoto -> Image(
                bitmap = contactBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            showVideo -> VideoWallpaper(
                path = wallpaperFile!!.absolutePath,
                onError = { videoFailed = true },
                modifier = Modifier.fillMaxSize()
            )
            hasWallpaperImage -> Image(
                bitmap = wallpaperBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            if (lightUi) {
                                listOf(
                                    accent.copy(alpha = 0.35f),
                                    Color(0xFFF4F4F2),
                                    Color(0xFFF4F4F2)
                                )
                            } else {
                                listOf(
                                    accent.copy(alpha = 0.55f),
                                    accent.copy(alpha = 0.16f),
                                    Color.Black
                                )
                            }
                        )
                    )
            )
        }

        // Vignette: darken top (name) and bottom (buttons), clear middle.
        if (!lightUi) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.58f),
                            0.30f to Color.Transparent,
                            0.58f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.78f)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(30.dp))

            // State pill.
            Surface(color = glass, shape = CircleShape, border = borderStroke(glassBorder)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    primary?.isRinging == true -> accent
                                    primary?.isDisconnected == true -> CairnColors.danger
                                    else -> accent
                                }
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stateLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = foreground,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                displayName,
                style = MaterialTheme.typography.displayMedium.copy(shadow = textShadow),
                color = foreground,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!number.isNullOrBlank() && number != displayName) {
                Spacer(Modifier.height(6.dp))
                Text(
                    number,
                    style = MaterialTheme.typography.titleMedium.copy(shadow = textShadow),
                    color = foregroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // SIM / unknown-caller chips.
            if (simBadge != null || (prefs.unknownIdentification && isUnknown && !number.isNullOrBlank())) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (simBadge != null) {
                        Surface(color = glass, shape = CircleShape, border = borderStroke(glassBorder)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    Icons.Filled.SimCard,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    simBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = foreground,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (prefs.unknownIdentification && isUnknown && !number.isNullOrBlank()) {
                        Surface(color = glass, shape = CircleShape, border = borderStroke(glassBorder)) {
                            Text(
                                "Not in your contacts",
                                style = MaterialTheme.typography.labelMedium,
                                color = foreground,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            // Centre: pulsing rings while ringing/dialing, huge avatar
            // when there is no photo to fill the screen.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val pulsing = primary?.isRinging == true || primary?.isDialing == true
                if (pulsing) PulsingRings(accent = accent)
                if (!hasPhoto) {
                    CairnAvatar(
                        name = displayName,
                        photoUri = null,
                        size = if (hasImagery) 124.dp else 172.dp,
                        modifier = Modifier.border(
                            width = 3.dp,
                            color = if (hasImagery) Color.White.copy(alpha = 0.65f)
                            else accent.copy(alpha = 0.7f),
                            shape = CircleShape
                        )
                    )
                }
            }

            if (others.isNotEmpty()) {
                others.forEach { other ->
                    OtherCallRow(other, glass, glassBorder, foreground, foregroundMuted, accent)
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(6.dp))
            }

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
                            color = foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    DtmfPad(
                        glass = glass,
                        foreground = foreground,
                        onDigit = { digit ->
                            dtmfDigits += digit
                            primary?.let { CallManager.playDtmf(it.call, digit) }
                        },
                        onDigitReleased = { primary?.let { CallManager.stopDtmf(it.call) } }
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            // ---- Bottom-quarter glass cluster: every action lives here ----
            when {
                primary != null && primary.isRinging -> {
                    Surface(
                        color = glass,
                        shape = RoundedCornerShape(40.dp),
                        border = borderStroke(glassBorder),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CallPillButton(
                                icon = Icons.Filled.CallEnd, label = "Decline",
                                containerColor = CairnColors.danger, contentColor = Color.White,
                                modifier = Modifier.weight(1f)
                            ) { CallManager.declineOrEnd(primary.call) }
                            CallPillButton(
                                icon = Icons.Filled.Call, label = "Answer",
                                containerColor = accent, contentColor = onAccent,
                                modifier = Modifier.weight(1f)
                            ) { CallManager.answer(primary.call) }
                        }
                    }
                }
                primary != null && !primary.isDisconnected -> {
                    val muted = audioState?.isMuted == true
                    val route = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
                    val routeLabel = CallManager.audioRouteLabel(route)
                    Surface(
                        color = glass,
                        shape = RoundedCornerShape(40.dp),
                        border = borderStroke(glassBorder),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                GlassAction(
                                    icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    label = if (muted) "Unmute" else "Mute",
                                    active = muted,
                                    accent = accent, onAccent = onAccent, foreground = foreground
                                ) { CallManager.toggleMuted() }
                                GlassAction(
                                    icon = when (route) {
                                        CallAudioState.ROUTE_BLUETOOTH -> Icons.Filled.Bluetooth
                                        CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Filled.Headset
                                        else -> Icons.Filled.VolumeUp
                                    },
                                    label = routeLabel,
                                    active = route == CallAudioState.ROUTE_SPEAKER ||
                                        route == CallAudioState.ROUTE_BLUETOOTH,
                                    accent = accent, onAccent = onAccent, foreground = foreground
                                ) { CallManager.cycleAudioRoute() }
                                GlassAction(
                                    icon = Icons.Filled.Dialpad,
                                    label = "Keypad",
                                    active = showKeypad,
                                    accent = accent, onAccent = onAccent, foreground = foreground
                                ) { showKeypad = !showKeypad }
                                GlassAction(
                                    icon = if (primary.isOnHold) Icons.Filled.PlayArrow
                                    else Icons.Filled.Pause,
                                    label = if (primary.isOnHold) "Resume" else "Hold",
                                    active = primary.isOnHold,
                                    accent = accent, onAccent = onAccent, foreground = foreground
                                ) { CallManager.toggleHold(primary) }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                GlassAction(
                                    icon = Icons.Filled.PersonAdd,
                                    label = "Add call",
                                    active = false,
                                    accent = accent, onAccent = onAccent, foreground = foreground,
                                    onClick = onAddCall
                                )
                                if (primary.canSwap || others.isNotEmpty()) {
                                    GlassAction(
                                        icon = Icons.Filled.SwapCalls,
                                        label = "Swap",
                                        active = false,
                                        accent = accent, onAccent = onAccent, foreground = foreground
                                    ) {
                                        if (primary.canSwap) CallManager.swap(primary)
                                        else others.firstOrNull()?.let { other ->
                                            // No conference swap: hold current, resume other.
                                            if (other.isOnHold) CallManager.unhold(other.call)
                                            else if (primary.isActive) CallManager.hold(primary.call)
                                        }
                                    }
                                }
                                if (primary.canMerge || primary.conferenceableCount > 0) {
                                    GlassAction(
                                        icon = Icons.Filled.CallMerge,
                                        label = "Merge",
                                        active = false,
                                        accent = accent, onAccent = onAccent, foreground = foreground
                                    ) { CallManager.merge(primary) }
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            CallPillButton(
                                icon = Icons.Filled.CallEnd, label = "End",
                                containerColor = CairnColors.danger, contentColor = Color.White,
                                modifier = Modifier.fillMaxWidth()
                            ) { CallManager.declineOrEnd(primary.call) }
                        }
                    }
                }
                else -> {
                    Surface(
                        color = glass,
                        shape = RoundedCornerShape(40.dp),
                        border = borderStroke(glassBorder),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp)
                    ) {
                        Text(
                            stateLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = foreground,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 22.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun borderStroke(color: Color) =
    androidx.compose.foundation.BorderStroke(1.dp, color)

/** Expanding accent rings behind the avatar while ringing / dialing. */
@Composable
private fun PulsingRings(accent: Color) {
    val transition = rememberInfiniteTransition(label = "callPulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "callPulseProgress"
    )
    Box(contentAlignment = Alignment.Center) {
        repeat(3) { index ->
            val phase = (progress + index / 3f) % 1f
            Box(
                modifier = Modifier
                    .size(210.dp)
                    .graphicsLayer {
                        val scale = 0.62f + phase * 0.85f
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - phase) * 0.55f
                    }
                    .border(2.dp, accent, CircleShape)
            )
        }
    }
}

/**
 * Looping, muted call-wallpaper video. Any failure (missing/corrupt file,
 * unsupported codec) reports via [onError] so the caller can fall back to
 * the gradient — a wallpaper must never take the call screen down.
 */
@Composable
private fun VideoWallpaper(path: String, onError: () -> Unit, modifier: Modifier = Modifier) {
    val player = remember(path) { MediaPlayer() }
    var prepared by remember(path) { mutableStateOf(false) }
    val currentOnError by rememberUpdatedState(onError)

    DisposableEffect(path) {
        onDispose {
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }

    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        runCatching {
                            player.setDisplay(holder)
                            if (!prepared) {
                                player.setDataSource(path)
                                player.isLooping = true
                                player.setVolume(0f, 0f)
                                player.setOnPreparedListener { it.start() }
                                player.setOnErrorListener { _, _, _ ->
                                    currentOnError()
                                    true
                                }
                                player.prepareAsync()
                                prepared = true
                            } else {
                                player.start()
                            }
                        }.onFailure { currentOnError() }
                    }

                    override fun surfaceChanged(
                        holder: SurfaceHolder, format: Int, width: Int, height: Int
                    ) = Unit

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        runCatching { player.pause() }
                        runCatching { player.setDisplay(null) }
                    }
                })
            }
        },
        modifier = modifier
    )
}

/** Decode a content Uri sampled to a screen-sized bitmap; null on failure. */
private fun decodeSampledUri(context: Context, uriString: String): ImageBitmap? =
    runCatching {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
        }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
        }
    }.getOrNull()

private fun decodeSampledFile(file: File): ImageBitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()

private fun sampleSize(width: Int, height: Int, maxDimension: Int = 1600): Int {
    var sample = 1
    while (width / sample > maxDimension || height / sample > maxDimension) sample *= 2
    return sample
}

@Composable
private fun GlassAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onAccent: Color,
    foreground: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(74.dp)
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .pressScale(interaction)
                .clip(CircleShape)
                .background(
                    if (active) accent
                    else foreground.copy(alpha = 0.16f)
                )
                .border(1.dp, foreground.copy(alpha = 0.22f), CircleShape)
                .clickable(interactionSource = interaction, indication = null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) onAccent else foreground,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OtherCallRow(
    other: CallManager.CallSnapshot,
    glass: Color,
    glassBorder: Color,
    foreground: Color,
    foregroundMuted: Color,
    accent: Color
) {
    Surface(
        color = glass,
        shape = CircleShape,
        border = borderStroke(glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            CairnAvatar(name = other.displayName ?: other.number, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    other.displayName ?: other.number ?: "Unknown caller",
                    style = MaterialTheme.typography.titleMedium,
                    color = foreground,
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
                    color = foregroundMuted
                )
            }
            if (other.isRinging) {
                Text(
                    "Answer",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { CallManager.answer(other.call) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            } else if (other.isOnHold) {
                Text(
                    "Resume",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.Bold,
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
                fontWeight = FontWeight.Bold,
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
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 19.dp)
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(27.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                color = contentColor,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun DtmfPad(
    glass: Color,
    foreground: Color,
    onDigit: (Char) -> Unit,
    onDigitReleased: () -> Unit
) {
    val rows = listOf("123", "456", "789", "*0#")
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { digit ->
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        color = glass,
                        shape = CircleShape,
                        border = borderStroke(foreground.copy(alpha = 0.20f)),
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
                                color = foreground,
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
