package com.cairn.app.ui.screens.lock

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.cairn.app.data.security.AuthResult
import com.cairn.app.data.security.BiometricAuthManager
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.screens.splash.CairnLogoMark
import com.cairn.app.ui.theme.CairnColors
import kotlinx.coroutines.launch

/**
 * App lock gate. Prompts for biometrics with device PIN/pattern/password
 * fallback (BIOMETRIC_STRONG | DEVICE_CREDENTIAL, see [BiometricAuthManager]).
 *
 * Never traps the user: if the device has no screen lock set up at all, there
 * is nothing to authenticate against, so we explain that and let them
 * continue without a lock (they can enable one later in Security settings
 * once a device lock exists).
 */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    val authManager = remember(activity) {
        activity?.let { BiometricAuthManager(it, ContextCompat.getMainExecutor(it)) }
    }
    val availability = remember(authManager) { authManager?.availability() }
    val canAuthenticate = availability?.canAuthenticate ?: false

    var message by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var unlocked by remember { mutableStateOf(false) }

    fun unlock() {
        if (!unlocked) {
            unlocked = true
            onUnlocked()
        }
    }

    // Back must never pop past the lock screen into the archive underneath;
    // send the whole task to the background instead.
    BackHandler { activity?.moveTaskToBack(true) }

    // Prompt automatically on entry, and again whenever the user taps Unlock.
    // Leaving composition cancels this effect, which cancels collection and
    // dismisses the system prompt (see BiometricAuthManager).
    LaunchedEffect(attempt, canAuthenticate) {
        if (!canAuthenticate || authManager == null) return@LaunchedEffect
        authManager.authenticate().collect { result ->
            when (result) {
                is AuthResult.Success -> unlock()
                is AuthResult.Error -> message = result.message
                is AuthResult.Cancelled -> message = "Unlock cancelled"
            }
        }
    }

    val scale = remember { Animatable(0.85f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(300)) }
        launch {
            scale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 200f)
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.alpha(alpha.value).scale(scale.value)
        ) {
            CairnLogoMark(baseWidth = 80.dp)
            Spacer(Modifier.height(30.dp))
            Surface(color = CairnColors.green, shape = CircleShape) {
                Text(
                    "CAIRN IS LOCKED",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Welcome\nback.",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(20.dp))

        if (canAuthenticate) {
            Surface(
                color = Color(0xFF161616),
                shape = CircleShape,
                modifier = Modifier.size(92.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = CairnColors.green,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            if (message != null) {
                Surface(
                    color = Color(0xFF4A0E0B),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFFC9C4),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Text(
                    "Unlock with your fingerprint, face, or device PIN " +
                        "to open your archive.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(32.dp))
            PillButton(
                text = "Unlock Cairn",
                icon = Icons.Default.LockOpen,
                containerColor = CairnColors.green,
                contentColor = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    message = null
                    attempt++
                }
            )
        } else {
            Surface(
                color = Color(0xFF161616),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    (availability?.explanation
                        ?: "Authentication isn't available on this device.") +
                        " Until then, you can continue without a lock.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(22.dp)
                )
            }
            Spacer(Modifier.height(32.dp))
            PillButton(
                text = "Continue without lock",
                icon = Icons.Default.LockOpen,
                containerColor = Color.White,
                contentColor = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                onClick = { unlock() }
            )
        }
    }
}
