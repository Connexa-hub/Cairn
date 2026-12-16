package com.cairn.app.ui.screens.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Cairn logo mark, drawn with Compose shapes only (no assets): a stack of
 * three rounded "stones" topped with a green dot — a cairn.
 */
@Composable
fun CairnLogoMark(
    modifier: Modifier = Modifier,
    stoneColor: Color = Color.White,
    dotColor: Color = CairnColors.green,
    baseWidth: Dp = 84.dp
) {
    val barHeight = baseWidth * 0.21f
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(baseWidth * 0.09f)
    ) {
        Box(Modifier.size(baseWidth * 0.26f).clip(CircleShape).background(dotColor))
        Box(
            Modifier.width(baseWidth * 0.52f).height(barHeight)
                .clip(CircleShape).background(stoneColor)
        )
        Box(
            Modifier.width(baseWidth * 0.76f).height(barHeight)
                .clip(CircleShape).background(stoneColor)
        )
        Box(
            Modifier.width(baseWidth).height(barHeight)
                .clip(CircleShape).background(dotColor)
        )
    }
}

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val scale = remember { Animatable(0.7f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(350)) }
        launch {
            scale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 220f)
            )
        }
        delay(600)
        onFinished()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.alpha(alpha.value).scale(scale.value)
        ) {
            CairnLogoMark(baseWidth = 96.dp)
            Spacer(Modifier.height(28.dp))
            Text(
                "Cairn",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp),
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Spacer(Modifier.height(14.dp))
            Surface(color = CairnColors.green, shape = CircleShape) {
                Text(
                    "YOUR PHONE. YOUR ARCHIVE.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
