package com.cairn.app.ui.screens.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.cairn.app.data.security.AuthResult
import com.cairn.app.data.security.BiometricAuthManager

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
    val canAuthenticate = remember(authManager) { authManager?.canAuthenticate() ?: false }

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

    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                "Cairn is locked",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))

            if (canAuthenticate) {
                Text(
                    message ?: "Unlock with your fingerprint, face, or device PIN " +
                        "to open your archive.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (message != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = {
                        message = null
                        attempt++
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text("Unlock") }
            } else {
                Text(
                    "This device has no screen lock set up, so Cairn can't verify " +
                        "it's you. Set a PIN, pattern, or password (and ideally a " +
                        "fingerprint or face unlock) in your device settings, then " +
                        "Cairn's lock will protect your archive. Until then, you " +
                        "can continue without a lock.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = { unlock() },
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text("Continue without lock") }
            }
        }
    }
}
