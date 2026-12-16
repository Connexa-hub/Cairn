package com.cairn.app.ui.screens.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cairn.app.BuildConfig
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.ProfileNameDialog
import com.cairn.app.ui.components.imeAwareInsets
import com.cairn.app.ui.components.rememberCairnPreferences
import com.cairn.app.ui.components.rememberPrefsViewModel
import com.cairn.app.worker.ArchiveSync

/**
 * Settings hub. The two dialer-style screens (Call Settings from Recents,
 * Contacts Settings from Contacts) sit at the top; everything else Cairn
 * already had stays reachable below.
 *
 * [onOpenCallSettings] / [onOpenContactsSettings] default to no-op so the
 * previous nav graph keeps compiling until it wires the new routes.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDbHealth: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenCallSettings: () -> Unit = {},
    onOpenContactsSettings: () -> Unit = {}
) {
    val context = LocalContext.current

    var isDefaultDialer by remember { mutableStateOf(CallActions.isDefaultDialer(context)) }
    var widgetHelpOpen by remember { mutableStateOf(false) }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = CallActions.isDefaultDialer(context)
        if (isDefaultDialer) ArchiveSync.enqueueSyncNow(context)
    }
    val prefs = rememberCairnPreferences()
    val prefsViewModel = rememberPrefsViewModel()
    var showProfileDialog by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultDialer = CallActions.isDefaultDialer(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requestDefaultDialer() {
        val intent: Intent? = CallActions.requestDefaultDialerIntent(context)
        if (intent != null) {
            runCatching { roleLauncher.launch(intent) }
                .onFailure { runCatching { context.startActivity(intent) } }
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val onAccent = if (accent.luminance() > 0.45f) Color.Black else Color.White

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(imeAwareInsets(WindowInsets.navigationBars))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Settings",
            subtitle = "Your phone, your archive, your rules.",
            onBack = onBack
        )
        Spacer(Modifier.height(22.dp))

        // Profile hero in the user's accent: tap to set/edit the name
        // Cairn greets them by (blank until they choose one).
        Surface(
            color = accent, shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth().clickable { showProfileDialog = true }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(20.dp)
            ) {
                CairnAvatar(
                    name = prefs.profileName.takeIf { it.isNotBlank() } ?: "Cairn",
                    size = 64.dp
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        prefs.profileName.takeIf { it.isNotBlank() } ?: "Your archive",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = onAccent
                    )
                    Text(
                        if (prefs.profileName.isBlank()) {
                            "Tap to tell Cairn your name"
                        } else {
                            "Local-first · encrypted · no account"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = onAccent.copy(alpha = 0.65f)
                    )
                }
                Surface(color = onAccent, shape = CircleShape) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        SettingsSection("Phone") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Call,
                    title = "Call Settings",
                    subtitle = "Recording, SIMs, sounds, blocked & wallpaper",
                    onClick = onOpenCallSettings
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Contacts,
                    title = "Contacts Settings",
                    subtitle = "Accounts, display, merge duplicates, vCard",
                    onClick = onOpenContactsSettings
                )
            }
        }

        SettingsSection("Phone app") {
            CairnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsIconCircle(Icons.Default.Dialpad)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Default phone app",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (isDefaultDialer) {
                                "Cairn handles your calls"
                            } else {
                                "Calls still open in your old phone app"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        color = if (isDefaultDialer) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        shape = CircleShape
                    ) {
                        Text(
                            if (isDefaultDialer) "Default" else "Not default",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isDefaultDialer) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
                if (!isDefaultDialer) {
                    Spacer(Modifier.height(16.dp))
                    PillButton(
                        text = "Set Cairn as default",
                        icon = Icons.Default.Call,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = ::requestDefaultDialer
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Android will ask you to confirm. You can switch back " +
                            "anytime in your device settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { widgetHelpOpen = !widgetHelpOpen }
                        .padding(top = 14.dp, bottom = 4.dp)
                ) {
                    SettingsIconCircle(Icons.Default.Widgets)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Home-screen widget",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Favorites & recents, one tap away",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        if (widgetHelpOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (widgetHelpOpen) {
                            "Hide widget steps"
                        } else {
                            "Show widget steps"
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(
                    visible = widgetHelpOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Text(
                        "1. Long-press an empty spot on your home screen.\n" +
                            "2. Tap Widgets.\n" +
                            "3. Find Cairn and drag the widget onto your home screen.\n" +
                            "4. Resize it to fit — favorites and recent calls " +
                            "stay one tap away.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, start = 64.dp)
                    )
                }
            }
        }

        SettingsSection("Preferences") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Palette,
                    title = "Appearance",
                    subtitle = "Dark, day, system and accent colour",
                    onClick = onOpenAppearance
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Lock,
                    title = "Security",
                    subtitle = "App lock, auto-lock and screenshot protection",
                    onClick = onOpenSecurity
                )
            }
        }

        SettingsSection("Archive") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Label,
                    title = "Tags",
                    subtitle = "Browse contacts by tag",
                    onClick = onOpenTags
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Archive,
                    title = "Archive",
                    subtitle = "Explore every archived call",
                    onClick = onOpenArchive
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Shield,
                    title = "Permissions",
                    subtitle = "Contacts, call log, calls & notifications",
                    onClick = onOpenPermissions
                )
            }
        }

        SettingsSection("Your data") {
            CairnCard {
                SettingsNavRow(
                    icon = Icons.Default.Backup,
                    title = "Backup",
                    subtitle = "Encrypted backup and restore",
                    onClick = onOpenBackup
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Default.Storage,
                    title = "Database health",
                    subtitle = "Archive size and integrity",
                    onClick = onOpenDbHealth
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showProfileDialog) {
        ProfileNameDialog(
            currentName = prefs.profileName,
            onSave = prefsViewModel::setProfileName,
            onDismiss = { showProfileDialog = false }
        )
    }
}
