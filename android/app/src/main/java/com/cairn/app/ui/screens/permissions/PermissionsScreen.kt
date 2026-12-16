package com.cairn.app.ui.screens.permissions

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cairn.app.telephony.CallActions
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.theme.CairnColors
import com.cairn.app.worker.ArchiveSync

private data class PermissionInfo(
    val permission: String,
    val title: String,
    val body: String,
    val icon: ImageVector,
    val color: Color
)

/**
 * Role-first permissions (v1.4.0). Step 1 is making Cairn the default
 * phone app — the dialer role is what Android actually gates call-log
 * access and in-call UI behind, and asking for a pile of runtime
 * permissions before it (the old flow) is what made sideloaded builds hit
 * Android's "restricted settings" wall. Step 2 asks only for the runtime
 * permissions still missing (READ_CONTACTS, READ_CALL_LOG,
 * READ_PHONE_STATE, CALL_PHONE, POST_NOTIFICATIONS on 13+); in first run,
 * if the role was declined, READ_CALL_LOG is deferred rather than prompted
 * pre-default (the Home banner keeps offering the role).
 *
 * Nothing here blocks core use: Continue / Not now always proceed, and
 * [ArchiveSync] runs either way with whatever access exists.
 */
@Composable
fun PermissionsScreen(
    onGranted: () -> Unit,
    firstRun: Boolean = false
) {
    val context = LocalContext.current
    var finished by remember { mutableStateOf(false) }

    val infos = remember {
        buildList {
            add(
                PermissionInfo(
                    Manifest.permission.READ_CONTACTS,
                    "Contacts",
                    "Build your local, grouped phone book",
                    Icons.Default.Contacts,
                    CairnColors.green
                )
            )
            add(
                PermissionInfo(
                    Manifest.permission.READ_CALL_LOG,
                    "Call log",
                    "Preserve your call history permanently",
                    Icons.Default.History,
                    CairnColors.blue
                )
            )
            add(
                PermissionInfo(
                    Manifest.permission.READ_PHONE_STATE,
                    "Phone state",
                    "Detect new calls as they happen",
                    Icons.Default.PhoneAndroid,
                    CairnColors.amber
                )
            )
            add(
                PermissionInfo(
                    Manifest.permission.CALL_PHONE,
                    "Make calls",
                    "Call straight from Cairn's dialer and contact pages",
                    Icons.Default.Call,
                    CairnColors.pink
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(
                    PermissionInfo(
                        Manifest.permission.POST_NOTIFICATIONS,
                        "Notifications",
                        "Show incoming calls when Cairn is your phone app",
                        Icons.Default.Notifications,
                        CairnColors.purple
                    )
                )
            }
        }
    }
    val permissions = remember(infos) { infos.map { it.permission } }

    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isDefaultDialer by remember {
        mutableStateOf(CallActions.isDefaultDialer(context))
    }
    fun refresh() {
        granted = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }.toSet()
        isDefaultDialer = CallActions.isDefaultDialer(context)
    }
    fun allGranted(): Boolean = permissions.all {
        ContextCompat.checkSelfPermission(context, it) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun finish() {
        if (finished) return
        finished = true
        ArchiveSync.enqueueSyncNow(context)
        onGranted()
    }

    // Step 1: the default-dialer role.
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refresh()
        if (isDefaultDialer) {
            // The role can unlock call-log access: archive right away, and
            // if nothing else is missing we're done here.
            ArchiveSync.enqueueSyncNow(context)
            if (allGranted()) finish()
        }
    }

    // Step 2: only the permissions still missing.
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refresh()
        finish()
    }

    fun continueWithMissing() {
        refresh()
        var missing = permissions.filter { it !in granted }
        if (firstRun && !isDefaultDialer) {
            // Don't prompt for the call log before Cairn is the phone app;
            // it is deferred until the role is granted (Home banner /
            // Settings keep offering it). Everything else still asks.
            missing = missing - Manifest.permission.READ_CALL_LOG
        }
        if (missing.isEmpty()) finish()
        else launcher.launch(missing.toTypedArray())
    }

    // Refresh the status pills whenever we come back to the foreground
    // (e.g. after granting access in system Settings).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Already fully set up (re-entering from Settings, or first run with
    // the role already held): don't force any dialog, just sync and go.
    LaunchedEffect(Unit) {
        refresh()
        if (allGranted() && (!firstRun || isDefaultDialer)) finish()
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
            title = "Permissions",
            subtitle = "Two quick steps and Cairn can do its job. " +
                "Everything stays on this device, encrypted."
        )
        Spacer(Modifier.height(22.dp))

        // ---- Step 1: default phone app ----
        StepLabel("Step 1 · Phone app")
        Spacer(Modifier.height(10.dp))
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = CairnColors.green, shape = CircleShape) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                Icons.Default.Dialpad,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(27.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Make Cairn your phone app",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            if (isDefaultDialer) {
                                "Cairn is your default phone app — calls open here."
                            } else {
                                "Android gives the default phone app the " +
                                    "call access Cairn needs. This comes " +
                                    "first, before any permission prompts."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                .copy(alpha = 0.75f)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    StatusPill(isDefaultDialer)
                }
                if (!isDefaultDialer) {
                    Spacer(Modifier.height(16.dp))
                    PillButton(
                        text = "Make Cairn your phone app",
                        icon = Icons.Default.Call,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            CallActions.requestDefaultDialerIntent(context)
                                ?.let { intent ->
                                    runCatching { roleLauncher.launch(intent) }
                                        .onFailure {
                                            runCatching { context.startActivity(intent) }
                                        }
                                }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "You can switch back anytime in your device settings, " +
                            "or do this later from Home or Settings → Phone app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                            .copy(alpha = 0.75f)
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // ---- Step 2: runtime permissions ----
        StepLabel("Step 2 · Access")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            infos.forEach { info ->
                val isGranted = info.permission in granted
                val deferred = firstRun && !isDefaultDialer &&
                    info.permission == Manifest.permission.READ_CALL_LOG && !isGranted
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Surface(color = info.color, shape = CircleShape) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(54.dp)
                            ) {
                                Icon(
                                    info.icon,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(27.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                info.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (deferred) {
                                    info.body + " — asked after Cairn is " +
                                        "your phone app"
                                } else {
                                    info.body
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        StatusPill(isGranted, deferred = deferred)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        RestrictedSettingsGuide()

        Spacer(Modifier.height(16.dp))
        Text(
            "You can continue without granting these — Cairn will simply " +
                "archive what it can, and you can grant access later from Settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        PillButton(
            text = "Continue",
            modifier = Modifier.fillMaxWidth(),
            onClick = ::continueWithMissing
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                // "Not now" still syncs with whatever access exists.
                modifier = Modifier.clickable { finish() }
            ) {
                Text(
                    "Not now",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

/**
 * Honest explanation of Android's restricted-settings behaviour for
 * sideloaded builds. Only relevant if Android actually shows it; never a
 * blocker for core use.
 */
@Composable
private fun RestrictedSettingsGuide() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(18.dp)
        ) {
            Surface(color = CairnColors.amber, shape = CircleShape) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(27.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Seeing “restricted settings”?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "That is Android being careful with apps installed " +
                        "outside the Play Store — test builds like this one. " +
                        "Apps installed from Play (Truecaller, for example) " +
                        "don't hit it, and neither will Cairn once it's on Play.\n\n" +
                        "Only if Android shows it for a permission you want " +
                        "to grant: open Settings → Apps → Cairn → ⋮ (top " +
                        "right) → “Allow restricted settings”, confirm, then " +
                        "come back here.\n\n" +
                        "It never blocks using Cairn: skip anything you're " +
                        "unsure about and grant it later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusPill(granted: Boolean, deferred: Boolean = false) {
    Surface(
        color = if (granted) CairnColors.green
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = CircleShape
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            if (granted) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                when {
                    granted -> "Granted"
                    deferred -> "Later"
                    else -> "Needed"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
