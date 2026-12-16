package com.cairn.app.ui.screens.settings

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors

private data class SettingsEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Color,
    val onClick: () -> Unit
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDbHealth: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val context = LocalContext.current

    var isDefaultDialer by remember {
        mutableStateOf(CallActions.isDefaultDialer(context))
    }
    var widgetHelpOpen by remember { mutableStateOf(false) }

    // The role request happens in a system screen; refresh when it returns
    // and whenever Settings comes back to the foreground.
    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = CallActions.isDefaultDialer(context)
    }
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
        val intent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
            ) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else {
                null
            }
        } else {
            // Pre-Android 10 fallback: the old change-default-dialer dialog.
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(
                    TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                    context.packageName
                )
        }
        if (intent != null) {
            runCatching { roleLauncher.launch(intent) }
                .onFailure {
                    runCatching { context.startActivity(intent) }
                }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Settings",
            subtitle = "Your phone, your archive, your rules.",
            onBack = onBack
        )
        Spacer(Modifier.height(22.dp))

        // Profile-ish hero.
        Surface(
            color = CairnColors.green,
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(20.dp)
            ) {
                CairnAvatar(name = "Cairn", size = 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Your archive",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.Black
                    )
                    Text(
                        "Local-first · encrypted · no account",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Black.copy(alpha = 0.65f)
                    )
                }
                Surface(color = Color.Black, shape = CircleShape) {
                    Text(
                        "v1.1.0",
                        style = MaterialTheme.typography.labelMedium,
                        color = CairnColors.green,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("Phone app")
        Spacer(Modifier.height(12.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconCircle(Icons.Default.Dialpad, CairnColors.green)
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
                    StatusPill(
                        text = if (isDefaultDialer) "Default" else "Not default",
                        active = isDefaultDialer
                    )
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
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { widgetHelpOpen = !widgetHelpOpen }
                        .padding(top = 14.dp)
                ) {
                    IconCircle(Icons.Default.Widgets, CairnColors.blue)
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
                        if (widgetHelpOpen) Icons.Default.ExpandLess
                        else Icons.Default.ExpandMore,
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
                        modifier = Modifier.padding(top = 12.dp, start = 68.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("Archive")
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            listOf(
                SettingsEntry(
                    "Tags", "Browse contacts by tag",
                    Icons.Default.Label, CairnColors.pink, onOpenTags
                ),
                SettingsEntry(
                    "Archive", "Explore every archived call",
                    Icons.Default.Archive, CairnColors.blue, onOpenArchive
                ),
                SettingsEntry(
                    "Permissions", "Contacts, call log, calls & notifications",
                    Icons.Default.Shield, CairnColors.amber, onOpenPermissions
                )
            )
        )

        Spacer(Modifier.height(28.dp))
        SectionHeader("Preferences")
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            listOf(
                SettingsEntry(
                    "Appearance", "Theme and dynamic color",
                    Icons.Default.Palette, CairnColors.purple, onOpenAppearance
                ),
                SettingsEntry(
                    "Security", "App lock and auto-lock",
                    Icons.Default.Lock, CairnColors.green, onOpenSecurity
                )
            )
        )

        Spacer(Modifier.height(28.dp))
        SectionHeader("Your data")
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            listOf(
                SettingsEntry(
                    "Backup", "Encrypted backup and restore",
                    Icons.Default.Backup, CairnColors.purple, onOpenBackup
                ),
                SettingsEntry(
                    "Database health", "Archive size and integrity",
                    Icons.Default.Storage, CairnColors.blue, onOpenDbHealth
                )
            )
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsGroup(entries: List<SettingsEntry>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            entries.forEachIndexed { index, entry ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = entry.onClick)
                        .padding(vertical = 14.dp)
                ) {
                    IconCircle(entry.icon, entry.color)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            entry.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (index != entries.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(start = 68.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IconCircle(icon: ImageVector, color: Color) {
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
}

@Composable
private fun StatusPill(text: String, active: Boolean) {
    Surface(
        color = if (active) CairnColors.green
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = CircleShape
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            if (active) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
