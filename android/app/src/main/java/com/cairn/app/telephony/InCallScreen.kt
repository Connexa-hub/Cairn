package com.cairn.app.telephony

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sms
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
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnMark
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.repository.ContactRepository
import com.cairn.app.ui.components.pressScale
import com.cairn.app.ui.theme.CairnColors
import com.cairn.app.worker.normalizeNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * In-call UI (Infinix HOT 70 layout × iPhone backdrop, per Akinade):
 * full-bleed backdrop — contact photo, else user call wallpaper, else
 * the custom avatar picture, else an elegant blue-grey/accent gradient
 * with the default Cairn icon (Icon H) as the CENTERED hero — CLEAR in
 * the upper portion with only the lower buttons zone frosted-blurred
 * (gradient-masked blend, no hard line), wrapped in a deep vignette
 * blending in from the top, both sides and the bottom. Upper third:
 * large name, number | SIM/carrier, timer/state, one real-state feature
 * pill. Lower half: labelled icon grid (Record/Mute/Hold, Add-or-Swap/
 * Clear Calling/More), then the single audio-route control (Earpiece/
 * Speaker/Bluetooth/Headset) | big red end circle | keypad. Every
 * control renders exactly once, collapsed or expanded — see
 * [CallScreenLogic.visibleControls]. Incoming keeps the same backdrop
 * with decline/answer circles. Robust over fancy: every Telecom value
 * may be null/transitional and corrupt wallpaper media falls back to
 * the gradient.
 */
@Composable
fun InCallScreen(
    contactRepository: ContactRepository,
    prefs: CairnPreferences = CairnPreferences(),
    onFinished: () -> Unit,
    onAddCall: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val calls by CallManager.calls.collectAsStateWithLifecycle()
    val audioState by CallManager.audioState.collectAsStateWithLifecycle()
    val primary = calls.firstOrNull { !it.isDisconnected } ?: calls.firstOrNull()
    val others = calls.filter { it !== primary && !it.isDisconnected }

    val accent = Color(prefs.accentColorArgb)

    LaunchedEffect(calls) {
        if (calls.isEmpty()) {
            delay(400)
            if (CallManager.calls.value.isEmpty()) onFinished()
        } else if (calls.all { it.isDisconnected }) {
            delay(1_400)
            if (!CallManager.hasLiveCalls()) onFinished()
        }
    }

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

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val connectTime = primary?.connectTimeMillis ?: 0L
    LaunchedEffect(primary?.state, connectTime) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000)
        }
    }

    var showKeypad by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }

    // Manual recording; auto-record lives in CairnInCallService.
    // RECORD_AUDIO is asked here, at the moment of need — never upfront.
    val recordingState by CallRecorder.state.collectAsStateWithLifecycle()
    var recordDenied by remember { mutableStateOf(false) }
    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        recordDenied = if (granted) {
            !CallRecorder.start(context, primary?.number, contactName ?: primary?.displayName)
        } else {
            true
        }
    }
    fun toggleRecording() {
        when {
            recordingState.isRecording -> CallRecorder.stop()
            CallRecorder.hasPermission(context) -> recordDenied = !CallRecorder.start(
                context, primary?.number, contactName ?: primary?.displayName
            )
            else -> recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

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

    // SIM/carrier for the "number | carrier" line (location only if known;
    // Cairn has no location source, so SIM/carrier is the honest value).
    val simBadge = remember(primary?.accountHandleId) {
        val options = runCatching { SimSelection.options(context) }.getOrDefault(emptyList())
        val matched = primary?.accountHandleId?.let { id ->
            options.firstOrNull { it.handle?.id == id }
        }
        matched?.let { "${it.label} · ${it.carrier}" }
    }
    val subtitle = listOfNotNull(
        number?.takeIf { it.isNotBlank() && it != displayName },
        simBadge ?: if (prefs.unknownIdentification && isUnknown &&
            !number.isNullOrBlank()
        ) "Not in your contacts" else null
    ).joinToString("  |  ")

    // ---- Blurred backdrop sources, in priority order ----
    val wallpaperFile = remember(prefs.callWallpaperPath) {
        CallWallpaper.fileFor(prefs.callWallpaperPath)
    }
    var videoFailed by remember(prefs.callWallpaperPath) { mutableStateOf(false) }
    // Clear upper image + frosted lower copy. The frosted copy is decoded
    // tiny (scaled full-screen it is already blurred on every API level;
    // Modifier.blur adds more on API 31+) and masked in with a vertical
    // gradient alpha so it blends into the clear image with no hard line.
    val contactBitmap by produceState<ImageBitmap?>(initialValue = null, contactPhoto) {
        value = null
        val uri = contactPhoto
        if (!uri.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) { decodeSampledUri(context, uri, 1200) }
        }
    }
    val contactFrosted by produceState<ImageBitmap?>(initialValue = null, contactPhoto) {
        value = null
        val uri = contactPhoto
        if (!uri.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) { decodeSampledUri(context, uri, 96) }
        }
    }
    val wallpaperBitmap by produceState<ImageBitmap?>(
        initialValue = null, wallpaperFile?.absolutePath, prefs.callWallpaperIsVideo
    ) {
        value = null
        val file = wallpaperFile
        if (file != null && !prefs.callWallpaperIsVideo) {
            value = withContext(Dispatchers.IO) { decodeSampledFile(file, 1200) }
        }
    }
    val wallpaperFrosted by produceState<ImageBitmap?>(
        initialValue = null, wallpaperFile?.absolutePath, prefs.callWallpaperIsVideo
    ) {
        value = null
        val file = wallpaperFile
        if (file != null && !prefs.callWallpaperIsVideo) {
            value = withContext(Dispatchers.IO) { decodeSampledFile(file, 96) }
        }
    }
    val customAvatarBitmap by produceState<ImageBitmap?>(
        initialValue = null, prefs.avatarStyle, prefs.customAvatarPath
    ) {
        value = null
        val path = prefs.customAvatarPath
        if (prefs.avatarStyle == "custom" && !path.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) {
                decodeSampledFile(File(path), 1200)
            }
        }
    }
    val customAvatarFrosted by produceState<ImageBitmap?>(
        initialValue = null, prefs.avatarStyle, prefs.customAvatarPath
    ) {
        value = null
        val path = prefs.customAvatarPath
        if (prefs.avatarStyle == "custom" && !path.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) {
                decodeSampledFile(File(path), 96)
            }
        }
    }
    val backdropBitmap = contactBitmap ?: wallpaperBitmap ?: customAvatarBitmap
    val frostedBitmap = contactFrosted ?: wallpaperFrosted ?: customAvatarFrosted
    val showVideo = contactBitmap == null && wallpaperFile != null &&
        prefs.callWallpaperIsVideo && !videoFailed
    // Centered hero when there is no contact photo / wallpaper / custom
    // picture backdrop: the default Cairn icon, solid and centered —
    // never the faint top watermark it was before v1.4.2, and never
    // behind the header or feature pill. Gated on the known sources so
    // it does not flash while a real photo is still decoding.
    val heroVisible = backdropBitmap == null && !showVideo &&
        contactPhoto.isNullOrBlank() &&
        (wallpaperFile == null || videoFailed) &&
        !(prefs.avatarStyle == "custom" && !prefs.customAvatarPath.isNullOrBlank())
    val foreground = Color.White
    val foregroundMuted = foreground.copy(alpha = 0.78f)
    val textShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 12f)

    Box(Modifier.fillMaxSize().background(Color(0xFF2E4A5E))) {
        when {
            showVideo -> VideoWallpaper(
                path = wallpaperFile!!.absolutePath,
                onError = { videoFailed = true },
                modifier = Modifier.fillMaxSize()
            )
            backdropBitmap != null -> Image(
                bitmap = backdropBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            else -> Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF2C526E),
                            Color(0xFF4E7186),
                            Color(0xFF71808A),
                            Color(0xFF5C666E)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(600f, 1400f)
                    )
                )
            )
        }
        // Frosted lower layer (Truecaller-style): a blurred copy of the
        // same image, gradient-masked in over the lower ~45% so the
        // upper image stays clear and there is no hard line. With no
        // image (gradient/video backdrop) a translucent frost tint with
        // the same mask gives the same blend.
        if (frostedBitmap != null && !showVideo) {
            Image(
                bitmap = frostedBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().heavyBlur().frostedLowerMask()
            )
        } else {
            Box(
                Modifier.fillMaxSize().frostedLowerMask().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color(0xFF8FA3B0).copy(alpha = 0.28f)
                        )
                    )
                )
            )
        }
        // Deep vignette surrounding the picture/default icon on every
        // side (per Akinade): blending in from the top, both sides and
        // — deepest — the bottom, plus a radial falloff into the
        // corners. Smooth multi-stop gradients only, no hard banding;
        // the centre stays clear so the hero reads, while header text
        // and the button zone sit on enough darkness to stay legible.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.42f),
                    0.16f to Color.Black.copy(alpha = 0.10f),
                    0.38f to Color.Transparent,
                    0.62f to Color.Black.copy(alpha = 0.18f),
                    0.82f to Color.Black.copy(alpha = 0.52f),
                    1f to Color.Black.copy(alpha = 0.80f)
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.46f),
                    0.16f to Color.Black.copy(alpha = 0.12f),
                    0.34f to Color.Transparent,
                    0.66f to Color.Transparent,
                    0.84f to Color.Black.copy(alpha = 0.12f),
                    1f to Color.Black.copy(alpha = 0.46f)
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    0.55f to Color.Transparent,
                    0.82f to Color.Black.copy(alpha = 0.22f),
                    1f to Color.Black.copy(alpha = 0.48f)
                )
            )
        )
        // Faint accent wash at the very top, under the vignette's edge.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.10f),
                    0.30f to Color.Transparent
                )
            )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Upper third: name / number|carrier / timer / feature pill.
            Spacer(Modifier.height(72.dp))
            Text(
                displayName,
                style = MaterialTheme.typography.displayMedium.copy(shadow = textShadow),
                color = foreground,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.titleMedium.copy(shadow = textShadow),
                    color = foregroundMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stateLabel,
                style = MaterialTheme.typography.titleMedium.copy(shadow = textShadow),
                color = foreground,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            // Feature pill: real state only (recording / clear calling /
            // SIM), never a fake translator.
            val featureText = when {
                recordingState.isRecording -> "Recording " + formatElapsed(
                    nowMillis - recordingState.startedAtMillis
                )
                recordDenied -> "Recording needs microphone permission"
                prefs.noiseSuppression && primary?.isActive == true -> "Clear Calling on"
                simBadge != null -> simBadge
                else -> null
            }
            if (featureText != null) {
                Spacer(Modifier.height(22.dp))
                Surface(
                    color = Color.White.copy(alpha = 0.10f),
                    shape = CircleShape,
                    border = borderStroke(Color.White.copy(alpha = 0.35f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = foreground,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            featureText,
                            style = MaterialTheme.typography.labelLarge,
                            color = foreground
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (heroVisible && !showKeypad) {
                // The default icon, centered in the free space between
                // the header and the controls, ringed by the vignette.
                // Initials style gets its initials disc instead; the
                // Cairn style gets Icon H (white C, accent handset) on
                // a soft glass disc.
                if (prefs.avatarStyle == "initials") {
                    CairnAvatar(name = displayName, size = 196.dp)
                } else {
                    Box(
                        Modifier.size(196.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.20f))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.28f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        CairnMark(
                            width = 148.dp,
                            stoneColor = Color.White,
                            accentColor = accent
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
            }

            if (others.isNotEmpty()) {
                others.forEach { other ->
                    OtherCallRow(other, foreground, foregroundMuted, accent)
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(10.dp))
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
                        glass = Color.White.copy(alpha = 0.14f),
                        foreground = foreground,
                        onDigit = { digit ->
                            dtmfDigits += digit
                            primary?.let { CallManager.playDtmf(it.call, digit) }
                        },
                        onDigitReleased = { primary?.let { CallManager.stopDtmf(it.call) } }
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }

            when {
                primary != null && primary.isRinging -> {
                    // Incoming: message (real SMS) + decline/answer circles.
                    if (!number.isNullOrBlank()) {
                        GridAction(
                            icon = Icons.Filled.ChatBubble,
                            label = "Message",
                            active = false,
                            activeColor = accent,
                            foreground = foreground
                        ) { CallActions.sendMessage(context, number) }
                        Spacer(Modifier.height(26.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 30.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BigCallCircle(
                            icon = Icons.Filled.CallEnd, label = "Decline",
                            containerColor = CairnColors.danger, contentColor = Color.White
                        ) { CallManager.declineOrEnd(primary.call) }
                        BigCallCircle(
                            icon = Icons.Filled.Call, label = "Answer",
                            containerColor = CairnColors.green, contentColor = Color.Black
                        ) { CallManager.answer(primary.call) }
                    }
                }
                primary != null && !primary.isDisconnected -> {
                    val muted = audioState?.isMuted == true
                    val route = audioState?.route ?: CallAudioState.ROUTE_EARPIECE
                    val routeLabel = CallManager.audioRouteLabel(route)
                    // More reveals ONLY secondary actions not already on
                    // screen; the audio route lives once, in the bottom
                    // row. (v1.4.1 put Earpiece in the More row and a
                    // second Speaker button below — the duplication.)
                    val secondaryActions = CallScreenLogic.secondaryActions(
                        canMerge = primary.canMerge || primary.conferenceableCount > 0,
                        swapShownInMainRow = primary.canSwap || others.isNotEmpty(),
                        whatsappAvailable = !number.isNullOrBlank() &&
                            prefs.whatsappEnhancement &&
                            CallActions.isWhatsAppInstalled(context),
                        hasNumber = !number.isNullOrBlank()
                    )
                    // Row 1: Record / Mute / Hold
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        GridAction(
                            icon = Icons.Filled.GraphicEq,
                            label = if (recordingState.isRecording) {
                                formatElapsed(nowMillis - recordingState.startedAtMillis)
                            } else {
                                "Record"
                            },
                            active = recordingState.isRecording,
                            activeColor = CairnColors.danger,
                            foreground = foreground,
                            onClick = ::toggleRecording
                        )
                        GridAction(
                            icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (muted) "Unmute" else "Mute",
                            active = muted,
                            activeColor = accent,
                            foreground = foreground
                        ) { CallManager.toggleMuted() }
                        GridAction(
                            icon = if (primary.isOnHold) Icons.Filled.PlayArrow
                            else Icons.Filled.Pause,
                            label = if (primary.isOnHold) "Resume" else "Hold",
                            active = primary.isOnHold,
                            activeColor = accent,
                            foreground = foreground
                        ) { CallManager.toggleHold(primary) }
                    }
                    Spacer(Modifier.height(30.dp))
                    // Row 2: Swap-or-Add / Clear Calling / More
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        if (primary.canSwap || others.isNotEmpty()) {
                            GridAction(
                                icon = Icons.Filled.SwapCalls,
                                label = "Swap",
                                active = false,
                                activeColor = accent,
                                foreground = foreground
                            ) {
                                if (primary.canSwap) {
                                    CallManager.swap(primary)
                                } else {
                                    others.firstOrNull()?.let { other ->
                                        if (other.isOnHold) CallManager.unhold(other.call)
                                        else if (primary.isActive) {
                                            CallManager.hold(primary.call)
                                        }
                                    }
                                }
                            }
                        } else {
                            GridAction(
                                icon = Icons.Filled.PersonAdd,
                                label = "Add call",
                                active = false,
                                activeColor = accent,
                                foreground = foreground,
                                onClick = onAddCall
                            )
                        }
                        GridAction(
                            icon = Icons.Filled.AutoAwesome,
                            label = "Clear Calling",
                            active = prefs.noiseSuppression,
                            activeColor = Color(0xFF4DA3FF),
                            foreground = foreground
                        ) {
                            // Honest toggle of the noise-suppression
                            // preference; the chipset/carrier does the
                            // actual processing (see Call Settings).
                            scope.launch {
                                runCatching {
                                    com.cairn.app.data.preferences
                                        .PreferencesRepository(context.applicationContext)
                                        .setNoiseSuppression(!prefs.noiseSuppression)
                                }
                            }
                        }
                        if (secondaryActions.isNotEmpty()) {
                            GridAction(
                                icon = if (showMore) Icons.Filled.ExpandLess
                                else Icons.Filled.ExpandMore,
                                label = "More",
                                active = showMore,
                                activeColor = accent,
                                foreground = foreground
                            ) { showMore = !showMore }
                        } else {
                            Spacer(Modifier.width(92.dp))
                        }
                    }
                    AnimatedVisibility(
                        visible = showMore && secondaryActions.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            Spacer(Modifier.height(30.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                secondaryActions.forEach { action ->
                                    when (action) {
                                        CallScreenLogic.CONTROL_MERGE -> GridAction(
                                            icon = Icons.Filled.CallMerge,
                                            label = "Merge",
                                            active = false,
                                            activeColor = accent,
                                            foreground = foreground
                                        ) { CallManager.merge(primary) }
                                        CallScreenLogic.CONTROL_ADD_CALL -> GridAction(
                                            icon = Icons.Filled.PersonAdd,
                                            label = "Add call",
                                            active = false,
                                            activeColor = accent,
                                            foreground = foreground,
                                            onClick = onAddCall
                                        )
                                        CallScreenLogic.CONTROL_WHATSAPP -> GridAction(
                                            icon = Icons.Filled.ChatBubble,
                                            label = "WhatsApp",
                                            active = false,
                                            activeColor = accent,
                                            foreground = foreground
                                        ) {
                                            if (!number.isNullOrBlank()) {
                                                CallActions.openWhatsApp(context, number)
                                            }
                                        }
                                        CallScreenLogic.CONTROL_MESSAGE -> GridAction(
                                            icon = Icons.Filled.Sms,
                                            label = "Message",
                                            active = false,
                                            activeColor = accent,
                                            foreground = foreground
                                        ) {
                                            if (!number.isNullOrBlank()) {
                                                CallActions.sendMessage(context, number)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(34.dp))
                    // Bottom: the ONE audio-route control | big red end
                    // circle | keypad. The route label/icon always show
                    // where audio is going; tapping cycles the routes
                    // this device supports (Earpiece → Speaker →
                    // Bluetooth/Headset → Earpiece).
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 26.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GridAction(
                            icon = when (route) {
                                CallAudioState.ROUTE_BLUETOOTH -> Icons.Filled.Bluetooth
                                CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Filled.Headset
                                CallAudioState.ROUTE_SPEAKER -> Icons.Filled.VolumeUp
                                else -> Icons.Filled.PhoneInTalk
                            },
                            label = routeLabel,
                            active = route == CallAudioState.ROUTE_SPEAKER ||
                                route == CallAudioState.ROUTE_BLUETOOTH,
                            activeColor = accent,
                            foreground = foreground
                        ) { CallManager.cycleAudioRoute() }
                        BigCallCircle(
                            icon = Icons.Filled.CallEnd, label = "End call",
                            containerColor = CairnColors.danger, contentColor = Color.White
                        ) { CallManager.declineOrEnd(primary.call) }
                        GridAction(
                            icon = Icons.Filled.Dialpad,
                            label = "Keypad",
                            active = showKeypad,
                            activeColor = accent,
                            foreground = foreground
                        ) { showKeypad = !showKeypad }
                    }
                }
                else -> {
                    Text(
                        stateLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = foreground,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 40.dp)
                    )
                }
            }
        }
    }
}

/** Heavy blur on API 31+; below that the tiny decode already blurs. */
private fun Modifier.frostedLowerMask(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        // Alpha mask: invisible above ~52% height, fully frosted by
        // ~74%, smooth gradient blend between (no hard line).
        drawRect(
            brush = Brush.verticalGradient(
                0.52f to Color.Transparent,
                0.74f to Color.Black,
                1f to Color.Black
            ),
            blendMode = BlendMode.DstIn
        )
    }

private fun Modifier.heavyBlur(): Modifier =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        this.blur(56.dp)
    } else {
        this
    }

/** Labelled grid control: icon + label, no circle (reference layout). */
@Composable
private fun GridAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    foreground: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val tint = if (active) activeColor else foreground
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(92.dp).pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(9.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Large answer/decline/end circle with label beneath. */
@Composable
private fun BigCallCircle(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = containerColor,
            shape = CircleShape,
            shadowElevation = 10.dp,
            modifier = Modifier.size(76.dp).pressScale(interaction)
                .clickable(interactionSource = interaction, indication = null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White
        )
    }
}

private fun borderStroke(color: Color) =
    androidx.compose.foundation.BorderStroke(1.dp, color)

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
private fun decodeSampledUri(
    context: Context, uriString: String, maxDimension: Int = 1600
): ImageBitmap? =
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

private fun decodeSampledFile(file: File, maxDimension: Int = 1600): ImageBitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()

private fun sampleSize(width: Int, height: Int, maxDimension: Int = 1600): Int {
    var sample = 1
    while (width / sample > maxDimension || height / sample > maxDimension) sample *= 2
    return sample
}

@Composable
private fun OtherCallRow(
    other: CallManager.CallSnapshot,
    foreground: Color,
    foregroundMuted: Color,
    accent: Color
) {
    Surface(
        color = Color.White.copy(alpha = 0.12f),
        shape = CircleShape,
        border = borderStroke(Color.White.copy(alpha = 0.30f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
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
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
