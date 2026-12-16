package com.cairn.app.ui.components

import android.graphics.BitmapFactory
import android.os.Build
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cairn.app.data.local.entity.CallType
import com.cairn.app.domain.PhoneGrouping
import com.cairn.app.ui.theme.CairnColors
import com.cairn.app.ui.theme.LocalAvatarStyle
import com.cairn.app.ui.theme.LocalCustomAvatarPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Press-scale feedback used on tappable cards/pills — the "alive" feel. */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "pressScale"
    )
    return this.scale(scale)
}

fun avatarColorFor(name: String?): Color {
    val key = name?.trim()?.lowercase().orEmpty()
    if (key.isEmpty()) return CairnColors.avatarPalette[0]
    return CairnColors.avatarPalette[abs(key.hashCode()) % CairnColors.avatarPalette.size]
}

/**
 * The Cairn mark (Icon H, chosen 2026-12-16): a bold letter C holding a
 * telephone handset, redrawn as clean vectors from the transparent PNGs —
 * no background baked in. Theme-aware both ways Akinade asked for: on
 * light surfaces the C takes the accent colour with a dark handset; on
 * dark surfaces the C is white and the handset takes the accent, so
 * changing the accent recolours the icon everywhere in-app, exactly,
 * including custom colours. [stoneColor] overrides the C colour when a
 * caller sits on a coloured page (onboarding).
 */
@Composable
fun CairnMark(
    width: Dp,
    stoneColor: Color? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cColor = stoneColor ?: when {
        dark -> Color.White
        // A near-white accent would vanish on light surfaces.
        accentColor.luminance() > 0.85f -> Color(0xFF111111)
        else -> accentColor
    }
    val handsetColor = when {
        // Caller pinned the C colour (coloured page / watermark): trust
        // the accent they passed for the handset too.
        stoneColor != null -> accentColor
        dark && accentColor.luminance() < 0.08f -> Color(0xFFBDBDBD)
        dark -> accentColor
        else -> Color(0xFF063D1A)
    }
    Canvas(modifier.size(width)) {
        val w = size.minDimension
        val cStroke = w * 0.27f
        // C: arc opening to the right (45° -> 315° through the left).
        drawArc(
            color = cColor,
            startAngle = 45f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(cStroke / 2f, cStroke / 2f),
            size = androidx.compose.ui.geometry.Size(w - cStroke, w - cStroke),
            style = Stroke(width = cStroke, cap = StrokeCap.Round)
        )
        // Handset: shallow arc cradled inside the C.
        val hRadius = w * 0.27f
        val hStroke = w * 0.145f
        drawArc(
            color = handsetColor,
            startAngle = 160f,
            sweepAngle = 200f,
            useCenter = false,
            topLeft = Offset(w / 2f - hRadius, w * 0.54f - hRadius),
            size = androidx.compose.ui.geometry.Size(hRadius * 2f, hRadius * 2f),
            style = Stroke(width = hStroke, cap = StrokeCap.Round)
        )
    }
}

/**
 * Circular avatar. A contact photo always wins; without one, the user's
 * chosen default style applies (Appearance → Default avatar):
 * "cairn" (the Cairn mark, default), "initials" (first+last letters,
 * never digits), or "custom" (their own picture). Applies everywhere
 * CairnAvatar is used, including the call screen.
 */
@Composable
fun CairnAvatar(
    name: String?,
    photoUri: String? = null,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val avatarStyle = LocalAvatarStyle.current
    val customPath = LocalCustomAvatarPath.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photoUri) {
        value = if (photoUri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(photoUri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val customBitmap by produceState<ImageBitmap?>(
        initialValue = null, avatarStyle, customPath
    ) {
        value = if (avatarStyle != "custom" || customPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(customPath)
                    if (!file.exists()) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 256 ||
                        bounds.outHeight / sample > 256
                    ) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    val bmp = bitmap
    val custom = customBitmap
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(
            when {
                bmp != null || custom != null -> Color.Transparent
                avatarStyle == "initials" -> avatarColorFor(name)
                // Icon H is transparent by design: only a whisper of a
                // disc so the avatar still reads as a circle in lists.
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
        ),
        contentAlignment = Alignment.Center
    ) {
        when {
            bmp != null -> Image(
                bmp, contentDescription = name, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            custom != null -> Image(
                custom, contentDescription = name, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            avatarStyle == "initials" -> Text(
                PhoneGrouping.initials(name),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.36f).sp,
                textAlign = TextAlign.Center
            )
            else -> CairnMark(width = size * 0.80f)
        }
    }
}

/**
 * Slowly drifting two-stop gradient for hero/smart cards — alive without
 * being busy. One infinite transition per card, 9s cycle, GPU-cheap
 * (brush offset only). Colours are the caller's, so accent is respected.
 */
@Composable
fun animatedCardBrush(base: Color, glow: Color): Brush {
    val transition = rememberInfiniteTransition(label = "cardGradient")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cardGradientDrift"
    )
    return Brush.linearGradient(
        colors = listOf(glow, base, glow.copy(alpha = 0.55f)),
        start = Offset(drift * 420f, 0f),
        end = Offset(420f - drift * 220f, 520f)
    )
}

/**
 * Entrance for cards: fade + rise once when first composed. Stagger via
 * [delayMs]. Performance-safe (alpha/translation only).
 */
@Composable
fun Modifier.cardEntrance(delayMs: Long = 0L): Modifier {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        visible = true
    }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "cardEntrance"
    )
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 26f
    }
}

/** Animated pill filter tabs — the signature control of the redesign. */
@Composable
fun PillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant, label = "pillBg"
            )
            val fg by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant, label = "pillFg"
            )
            val interaction = remember { MutableInteractionSource() }
            Surface(
                color = bg, shape = CircleShape,
                modifier = Modifier.pressScale(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(index) }
            ) {
                Text(
                    label, color = fg,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)
                )
            }
        }
    }
}

/** Chunky pill search field. */
@Composable
fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { focusRequester.requestFocus() }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = CircleShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Filled.Search, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge)
                }
                BasicTextField(
                    value = query, onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).padding(vertical = 14.dp)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        }
    }
}

/** Screen header: optional back pill + huge title + optional trailing action. */
@Composable
fun CairnHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape,
                    modifier = Modifier.size(44.dp).clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Spacer(Modifier.width(14.dp))
            }
            Text(
                title, style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            trailing?.invoke()
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Big friendly empty state — never a plain line of text. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    compact: Boolean = false
) {
    Column(
        modifier.fillMaxWidth().padding(
            horizontal = 32.dp, vertical = if (compact) 16.dp else 40.dp
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape,
            modifier = Modifier.size(if (compact) 64.dp else 88.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null,
                    modifier = Modifier.size(if (compact) 30.dp else 40.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(if (compact) 14.dp else 20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PillButton(actionLabel, onClick = onAction)
        }
    }
}

/** Primary pill button — green, bold, full of confidence. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        shape = CircleShape,
        modifier = modifier.pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 15.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = contentColor, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Circular icon action with label under it (Call / Message / Favorite…). */
@Composable
fun RoundAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 60.dp
) {
    val interaction = remember { MutableInteractionSource() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = containerColor, shape = CircleShape,
            modifier = Modifier.size(size).pressScale(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CairnCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    var mod = modifier.fillMaxWidth()
    if (onClick != null) {
        mod = mod.pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(28.dp),
        modifier = mod.cardEntrance()
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** Real contact-list row: avatar, name, number, favorite star, quick actions. */
@Composable
fun ContactRow(
    name: String,
    subtitle: String?,
    photoUri: String? = null,
    isFavorite: Boolean = false,
    onClick: () -> Unit,
    onCall: (() -> Unit)? = null,
    onMessage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp)
    ) {
        CairnAvatar(name, photoUri, size = 58.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (isFavorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Star, contentDescription = "Favorite",
                        tint = CairnColors.amber, modifier = Modifier.size(16.dp))
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onMessage != null) {
            IconButton(onClick = onMessage) {
                Icon(Icons.Filled.ChatBubble, contentDescription = "Message $name",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onCall != null) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                modifier = Modifier.size(46.dp).clickable(onClick = onCall)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Call, contentDescription = "Call $name",
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}

fun callTypeIcon(type: CallType): ImageVector = when (type) {
    CallType.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
    CallType.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
    CallType.MISSED -> Icons.AutoMirrored.Filled.CallMissed
    CallType.REJECTED -> Icons.AutoMirrored.Filled.CallMissed
    CallType.BLOCKED -> Icons.Filled.Block
    CallType.UNKNOWN -> Icons.Filled.Call
}

@Composable
fun callTypeColor(type: CallType): Color = when (type) {
    CallType.MISSED, CallType.REJECTED, CallType.BLOCKED -> CairnColors.danger
    CallType.INCOMING -> CairnColors.green
    CallType.OUTGOING -> CairnColors.blue
    CallType.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

fun callTypeLabel(type: CallType): String = when (type) {
    CallType.INCOMING -> "Incoming"
    CallType.OUTGOING -> "Outgoing"
    CallType.MISSED -> "Missed"
    CallType.REJECTED -> "Rejected"
    CallType.BLOCKED -> "Blocked"
    CallType.UNKNOWN -> "Call"
}

/** Real call-history row with type icon/color, time, duration, call-back. */
@Composable
fun CallHistoryRow(
    name: String,
    number: String,
    type: CallType,
    timestampEpoch: Long,
    durationSeconds: Int,
    photoUri: String? = null,
    onClick: () -> Unit,
    onCallBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val missed = type == CallType.MISSED || type == CallType.REJECTED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp)
    ) {
        CairnAvatar(name, photoUri, size = 58.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, style = MaterialTheme.typography.titleMedium,
                color = if (missed) CairnColors.danger else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(callTypeIcon(type), contentDescription = callTypeLabel(type),
                    tint = callTypeColor(type), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                val duration = PhoneGrouping.formatDuration(durationSeconds)
                Text(
                    buildString {
                        append(callTypeLabel(type))
                        append(" · "); append(PhoneGrouping.formatCallTime(timestampEpoch))
                        if (duration.isNotEmpty()) { append(" · "); append(duration) }
                        if (number.isNotBlank() && number != name) { append(" · "); append(number) }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onCallBack != null) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape,
                modifier = Modifier.size(46.dp).clickable(onClick = onCallBack)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Call, contentDescription = "Call back $name",
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}

/**
 * [base] insets plus the IME inset on API 30+, where [WindowInsets.ime] is
 * real. Below API 30 the IME inset is always zero and `adjustResize`
 * already shrinks the window, so adding it would double-count the keyboard
 * height on some OEM builds. Use for Scaffold contentWindowInsets and for
 * bottom bars / settings screens that must clear the keyboard.
 */
@Composable
fun imeAwareInsets(base: WindowInsets): WindowInsets =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) base.union(WindowInsets.ime)
    else base

/**
 * "What should Cairn call you?" editor, shared by My Profile (Contacts) and
 * the Settings hero. The name is only ever what the user typed here (or in
 * onboarding) — blank means greetings carry no name.
 */
@Composable
fun ProfileNameDialog(
    currentName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What should Cairn call you?") },
        text = {
            Column {
                Text(
                    "Used in greetings like \"Good morning, \u2026\". " +
                        "Leave it blank and Cairn will greet you without a name.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Your name") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()); onDismiss() }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
