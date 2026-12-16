package com.cairn.app.ui.screens.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cairn.app.ui.components.PillButton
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
        eyebrow = "CAIRN 1.1",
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

    Column(
        Modifier
            .fillMaxSize()
            .background(background)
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
                    modifier = Modifier.clickable(onClick = onDone)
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
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    color = page.foreground,
                    shape = CircleShape,
                    modifier = Modifier.size(76.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            page.icon,
                            contentDescription = null,
                            tint = page.background,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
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
                        onDone()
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
