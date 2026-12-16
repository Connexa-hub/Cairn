package com.cairn.app.ui.screens.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cairn.app.ui.components.CairnMark
import com.cairn.app.ui.components.cardEntrance
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.imeAwareInsets
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.components.rememberPrefsViewModel
import com.cairn.app.ui.screens.splash.CairnLogoMark
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val icon: ImageVector,
    val eyebrow: String,
    val title: String,
    val body: String,
    val chips: List<String>,
    val background: Color,
    val foreground: Color,
    val muted: Color,
    val warning: String? = null
)

private val pages = listOf(
    OnboardingPage(
        icon = Icons.Default.PhoneAndroid,
        eyebrow = "CAIRN",
        title = "Your phone\nbook,\nsupercharged.",
        body = "Every contact and every call, archived forever on this device — " +
            "grouped, searchable in a blink, and never trimmed away like the " +
            "system call log. No account. Works fully offline.",
        chips = listOf("Grouped contacts", "Full call history", "Instant search"),
        background = CairnColors.green,
        foreground = Color.Black,
        muted = Color.Black.copy(alpha = 0.65f)
    ),
    OnboardingPage(
        icon = Icons.Default.Lock,
        eyebrow = "PRIVATE BY DESIGN",
        title = "Locked.\nEncrypted.\nYours.",
        body = "Your archive lives in a SQLCipher-encrypted database, key held in " +
            "the Android Keystore, behind your fingerprint, face, or device PIN. " +
            "No ads, no analytics, no tracking — nothing leaves this phone " +
            "unless you turn on encrypted backup, and even then the server " +
            "only ever sees ciphertext.",
        chips = listOf("SQLCipher vault", "Biometric lock", "Zero tracking"),
        background = Color.Black,
        foreground = Color.White,
        muted = Color.White.copy(alpha = 0.65f),
        warning = "Important: if you lose your backup passphrase, your backups " +
            "cannot be recovered — not by us, not by anyone. There is no reset " +
            "and no back door. Write it down somewhere safe."
    ),
    OnboardingPage(
        icon = Icons.Default.Dialpad,
        eyebrow = "ONE MORE STEP",
        title = "Make Cairn\nyour phone\napp.",
        body = "Set Cairn as your default phone app and calls open right here — " +
            "big dialer, T9 contact search, and every call saved to your " +
            "archive automatically. Add the home-screen widget for one-tap " +
            "favorites and recents. You can do both now or later, from Home " +
            "or Settings → Phone app.",
        chips = listOf("Default dialer", "T9 dialer search", "Home-screen widget"),
        background = Color.White,
        foreground = Color.Black,
        muted = Color.Black.copy(alpha = 0.6f)
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val current = pages[pagerState.currentPage]
    val isLastPage = pagerState.currentPage == pages.lastIndex

    val background by animateColorAsState(current.background, label = "onboardingBg")
    val foreground by animateColorAsState(current.foreground, label = "onboardingFg")

    // Status/navigation bar icon contrast follows each page's luminance
    // (green/white pages need dark icons, the black page light ones);
    // restored to the app theme's contrast when onboarding leaves.
    val view = LocalView.current
    val prefs = rememberCairnPreferences()
    val darkTheme = prefs.themeMode != "light"
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
            ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        val lightBars = background.luminance() > 0.5f
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
    }
    DisposableEffect(view, darkTheme) {
        onDispose {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // Final first-run step: what should Cairn call you? Skippable, and
    // the name is only ever what the user types here.
    var askingName by rememberSaveable { mutableStateOf(false) }
    val prefsViewModel = rememberPrefsViewModel()
    if (askingName) {
        NameStep(
            onSave = { name ->
                if (name.isNotBlank()) prefsViewModel.setProfileName(name)
                onDone()
            },
            onSkip = onDone
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CairnLogoMark(
                baseWidth = 34.dp,
                stoneColor = foreground,
                dotColor = if (current.background == CairnColors.green) {
                    Color.Black
                } else {
                    CairnColors.green
                }
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "Cairn",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = foreground,
                modifier = Modifier.weight(1f)
            )
            // Skip is available until the last page, where "Get started" takes over.
            if (!isLastPage) {
                Surface(
                    color = foreground.copy(alpha = 0.12f),
                    shape = CircleShape,
                    modifier = Modifier.clickable { askingName = true }
                ) {
                    Text(
                        "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = foreground,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { pageIndex ->
            val page = pages[pageIndex]
            // Page transition: content scales/fades/slides with the swipe.
            val pageOffset = (pagerState.currentPage - pageIndex) +
                pagerState.currentPageOffsetFraction
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val distance = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                        alpha = 1f - distance * 0.45f
                        val scale = 1f - distance * 0.06f
                        scaleX = scale
                        scaleY = scale
                        translationX = pageOffset * size.width * 0.12f
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedPageIllustration(page)
                Spacer(Modifier.height(26.dp))
                Text(
                    page.eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    color = page.muted
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    page.title,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 54.sp, lineHeight = 56.sp
                    ),
                    fontWeight = FontWeight.ExtraBold,
                    color = page.foreground
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    page.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = page.muted
                )
                Spacer(Modifier.height(20.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    page.chips.forEach { chip ->
                        Surface(
                            color = page.foreground.copy(alpha = 0.12f),
                            shape = CircleShape
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(
                                    horizontal = 14.dp, vertical = 8.dp
                                )
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = page.foreground,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    chip,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = page.foreground
                                )
                            }
                        }
                    }
                }
                if (page.warning != null) {
                    Spacer(Modifier.height(20.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = CairnColors.amber,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            page.warning,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.Black,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                repeat(pages.size) { index ->
                    val selected = index == pagerState.currentPage
                    val width by animateDpAsState(
                        targetValue = if (selected) 34.dp else 10.dp,
                        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
                        label = "indicatorWidth"
                    )
                    Box(
                        Modifier
                            .height(10.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(
                                if (selected) foreground
                                else foreground.copy(alpha = 0.3f)
                            )
                    )
                }
            }
            PillButton(
                text = if (isLastPage) "Get started" else "Next",
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                containerColor = foreground,
                contentColor = background,
                onClick = {
                    if (isLastPage) {
                        askingName = true
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * "What should Cairn call you?" — the last first-run step. The chosen name
 * is persisted as profileName and used in greetings; skipping leaves it
 * blank and greetings carry no name. Editable later in My Profile /
 * Settings. Never hard-coded.
 */
@Composable
private fun NameStep(onSave: (String) -> Unit, onSkip: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .windowInsetsPadding(imeAwareInsets(WindowInsets.navigationBars))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 20.dp)
            .cardEntrance(),
        verticalArrangement = Arrangement.Center
    ) {
        CairnMark(width = 72.dp, stoneColor = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(22.dp))
        Text(
            "One last thing",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "What should\nCairn call you?",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Cairn will greet you by this name. You can change it anytime " +
                "in My Profile or Settings — or skip it and Cairn will " +
                "greet you without a name.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            label = { Text("Your name") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
        PillButton(
            text = if (name.isBlank()) "Continue" else "Nice to meet you",
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            modifier = Modifier.fillMaxWidth(),
            onClick = { onSave(name.trim()) }
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.clickable(onClick = onSkip)
            ) {
                Text(
                    "Skip for now",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
            }
        }
    }
}

/**
 * Animated page illustration: the page icon floats gently inside two
 * slowly breathing rings, with the Cairn mark stacked beneath — designed
 * motion, not a static glyph. All transform-only animation.
 */
@Composable
private fun AnimatedPageIllustration(page: OnboardingPage) {
    val transition = rememberInfiniteTransition(label = "onboardingArt")
    val float by transition.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "onboardingFloat"
    )
    val breathe by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "onboardingBreathe"
    )
    Box(
        Modifier.size(168.dp),
        contentAlignment = Alignment.Center
    ) {
        // Breathing rings.
        Box(
            Modifier
                .size(156.dp)
                .graphicsLayer {
                    val scale = 0.92f + breathe * 0.10f
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.35f - breathe * 0.15f
                }
                .border(2.dp, page.foreground, CircleShape)
        )
        Box(
            Modifier
                .size(118.dp)
                .graphicsLayer {
                    val scale = 1.04f - breathe * 0.08f
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.22f + breathe * 0.12f
                }
                .border(2.dp, page.foreground, CircleShape)
        )
        // Floating icon disc.
        Surface(
            color = page.foreground,
            shape = CircleShape,
            shadowElevation = 14.dp,
            modifier = Modifier.size(84.dp).graphicsLayer { translationY = float }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    page.icon,
                    contentDescription = null,
                    tint = page.background,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        // Orbiting dot.
        Box(
            Modifier
                .size(14.dp)
                .graphicsLayer {
                    val angle = breathe * 6.28318f
                    translationX = kotlin.math.cos(angle) * 74f
                    translationY = kotlin.math.sin(angle) * 74f
                }
                .clip(CircleShape)
                .background(
                    if (page.background == CairnColors.green) Color.Black
                    else CairnColors.green
                )
        )
    }
    Spacer(Modifier.height(18.dp))
    CairnMark(
        width = 54.dp,
        stoneColor = page.foreground,
        accentColor = if (page.background == CairnColors.green) Color.Black
        else CairnColors.green
    )
}
