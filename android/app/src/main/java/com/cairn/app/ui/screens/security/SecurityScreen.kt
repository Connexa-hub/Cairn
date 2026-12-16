package com.cairn.app.ui.screens.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.security.AuthResult
import com.cairn.app.data.security.BiometricAuthManager
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.screens.settings.SettingsToggleRow
import com.cairn.app.ui.theme.CairnColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SecurityViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLockEnabled(enabled) }
    }

    fun setAutoLockMinutes(minutes: Int) {
        viewModelScope.launch { preferencesRepository.setAutoLockMinutes(minutes) }
    }

    fun setScreenshotProtection(on: Boolean) {
        viewModelScope.launch { preferencesRepository.setScreenshotProtection(on) }
    }
}

private val autoLockOptions = listOf(
    0 to "Now",
    1 to "1 min",
    5 to "5 min",
    15 to "15 min"
)

@Composable
fun SecurityScreen(
    onBack: () -> Unit,
    onLockNow: () -> Unit = {},
    viewModel: SecurityViewModel = hiltViewModel()
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())

    // Changing the app lock (either way) requires proving it's you first,
    // so someone holding the unlocked phone can't quietly switch it off.
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val authManager = remember(activity) {
        activity?.let { BiometricAuthManager(it, ContextCompat.getMainExecutor(it)) }
    }
    val availability = remember(authManager) { authManager?.availability() }
    var authMessage by remember { mutableStateOf<String?>(null) }
    // (request id, action) — action: "enable" | "disable" | "test"
    var authRequest by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var authCounter by remember { mutableIntStateOf(0) }

    fun requestAuth(action: String) {
        if (authManager == null || availability?.canAuthenticate != true) {
            authMessage = availability?.explanation
                ?: "Authentication isn't available on this device."
            // Never trap the user: if nothing can authenticate, turning
            // the lock OFF is still allowed (it couldn't engage anyway).
            if (action == "disable") viewModel.setLockEnabled(false)
            return
        }
        authMessage = null
        authRequest = (++authCounter) to action
    }

    LaunchedEffect(authRequest) {
        val (_, action) = authRequest ?: return@LaunchedEffect
        val manager = authManager ?: return@LaunchedEffect
        manager.authenticate(
            title = when (action) {
                "enable" -> "Turn on app lock"
                "disable" -> "Turn off app lock"
                else -> "Test unlock"
            },
            subtitle = "Fingerprint, face, or device PIN"
        ).collect { result ->
            when (result) {
                is AuthResult.Success -> when (action) {
                    "enable" -> {
                        viewModel.setLockEnabled(true)
                        authMessage = "App lock is on. Cairn will ask next time it opens."
                    }
                    "disable" -> {
                        viewModel.setLockEnabled(false)
                        authMessage = "App lock is off."
                    }
                    else -> authMessage = "That worked — unlock is ready."
                }
                is AuthResult.Cancelled -> authMessage = "Cancelled — nothing changed."
                is AuthResult.Error -> authMessage = result.message
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Security",
            subtitle = "Your archive, behind your fingerprint.",
            onBack = onBack
        )
        Spacer(Modifier.height(22.dp))

        // Hero lock card.
        Surface(
            color = Color.Black,
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(62.dp)
                        ) {
                            Icon(
                                Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "App lock",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            if (preferences.lockEnabled) {
                                "On — fingerprint, face, or device PIN"
                            } else {
                                "Off — anyone with your phone can open Cairn"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                    Switch(
                        checked = preferences.lockEnabled,
                        onCheckedChange = { enabled ->
                            requestAuth(if (enabled) "enable" else "disable")
                        }
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Require fingerprint, face, or device PIN to open Cairn. " +
                        "Changing this setting asks you to authenticate first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.65f)
                )
                if (availability != null && !availability.canAuthenticate) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        availability.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = CairnColors.amber
                    )
                }
                if (authMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        authMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        text = "Test unlock prompt",
                        onClick = { requestAuth("test") },
                        modifier = Modifier.weight(1f)
                    )
                    if (preferences.lockEnabled) {
                        PillButton(
                            text = "Lock now",
                            onClick = onLockNow,
                            containerColor = Color.White,
                            contentColor = Color.Black,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("Auto-lock")
        Spacer(Modifier.height(12.dp))
        CairnCard {
            Text(
                if (preferences.lockEnabled) {
                    "Lock Cairn after it has been in the background for:"
                } else {
                    "Turn on App lock to use auto-lock."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            val selectedIndex = autoLockOptions
                .indexOfFirst { it.first == preferences.autoLockMinutes }
                .coerceAtLeast(0)
            PillTabs(
                tabs = autoLockOptions.map { it.second },
                selectedIndex = selectedIndex,
                onSelect = { index ->
                    if (preferences.lockEnabled) {
                        viewModel.setAutoLockMinutes(autoLockOptions[index].first)
                    }
                },
                modifier = Modifier.alpha(if (preferences.lockEnabled) 1f else 0.4f)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                when (preferences.autoLockMinutes) {
                    0 -> "Locks the moment you leave Cairn."
                    1 -> "Locks after 1 minute in the background."
                    else -> "Locks after ${preferences.autoLockMinutes} minutes " +
                        "in the background."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("Privacy")
        Spacer(Modifier.height(12.dp))
        CairnCard {
            SettingsToggleRow(
                icon = Icons.Default.ScreenshotMonitor,
                title = "Screenshot & recording protection",
                subtitle = if (preferences.screenshotProtection) {
                    "On — screenshots and recordings are blocked"
                } else {
                    "Off — screenshots and recordings work normally"
                },
                checked = preferences.screenshotProtection,
                onCheckedChange = viewModel::setScreenshotProtection,
                explanation = "When on, Android blanks Cairn in screenshots, " +
                    "screen recordings and the recent-apps preview, so your " +
                    "archive can't be captured by another app. It's off by " +
                    "default so you can record and share your own screen. " +
                    "It can't stop a photo taken of the screen with another device."
            )
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("How it works")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard(
                icon = Icons.Default.Pin,
                color = CairnColors.amber,
                title = "PIN fallback",
                body = "Uses your device screen-lock PIN/pattern/password — " +
                    "Cairn never stores its own PIN."
            )
            InfoCard(
                icon = Icons.Default.Shield,
                color = CairnColors.green,
                title = "Encrypted vault",
                body = "The database is encrypted at rest with SQLCipher, using " +
                    "a key held in the Android Keystore. Biometric data never " +
                    "leaves your device, and Cairn has no PIN of its own to leak."
            )
            InfoCard(
                icon = Icons.Default.Lock,
                color = CairnColors.blue,
                title = "Needs a device lock",
                body = "If this device has no screen lock set up, the app lock " +
                    "can't engage until you add one in your device settings."
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InfoCard(
    icon: ImageVector,
    color: Color,
    title: String,
    body: String
) {
    CairnCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = color, shape = CircleShape) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(27.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
