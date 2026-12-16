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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
 * Requests the runtime permissions Cairn needs via the system permission
 * dialog: READ_CONTACTS, READ_CALL_LOG, READ_PHONE_STATE (the archive),
 * CALL_PHONE (placing calls from the dialer / call buttons) and, on
 * Android 13+, POST_NOTIFICATIONS (incoming-call notifications when Cairn
 * is the default phone app). Used both in the first-run flow (after
 * onboarding) and as a re-entry point from Settings.
 *
 * The user can proceed even if they deny some/all permissions — Cairn
 * degrades gracefully (an empty archive, filled in only from what's granted;
 * calls fall back to the system dialer) rather than blocking access to the
 * app. Either way, [ArchiveSync] is kicked off so whatever access exists is
 * imported right away; the workers handle missing permissions themselves.
 *
 * Becoming the default phone app is a separate system step (not a runtime
 * permission) and is deliberately not forced here — it can be done later
 * from Home or Settings → Phone app.
 */
@Composable
fun PermissionsScreen(onGranted: () -> Unit) {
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
    val permissions = remember(infos) { infos.map { it.permission }.toTypedArray() }

    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun refreshGranted() {
        granted = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }.toSet()
    }

    fun finish() {
        if (finished) return
        finished = true
        ArchiveSync.enqueueSyncNow(context)
        onGranted()
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Whatever was granted (possibly nothing) — sync with what's available.
        refreshGranted()
        finish()
    }

    // Refresh the status pills whenever we come back to the foreground
    // (e.g. after granting access in system Settings).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshGranted()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Already granted (e.g. re-entering from Settings): don't force the
    // dialog again, just sync and move on.
    LaunchedEffect(Unit) {
        refreshGranted()
        if (permissions.all {
                ContextCompat.checkSelfPermission(context, it) ==
                    PackageManager.PERMISSION_GRANTED
            }
        ) {
            finish()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Permissions",
            subtitle = "A few switches and Cairn can do its job. " +
                "Everything stays on this device, encrypted."
        )
        Spacer(Modifier.height(22.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            infos.forEach { info ->
                val isGranted = info.permission in granted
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
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                info.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        StatusPill(isGranted)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(18.dp)
            ) {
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
                        "Default phone app — later is fine",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Making Cairn your default phone app is a separate " +
                            "system step. Skip it for now and do it anytime " +
                            "from Home or Settings → Phone app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                            .copy(alpha = 0.75f)
                    )
                }
            }
        }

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
            onClick = { launcher.launch(permissions) }
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                modifier = Modifier.clickable {
                    if (!finished) {
                        finished = true
                        onGranted()
                    }
                }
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
private fun StatusPill(granted: Boolean) {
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
                if (granted) "Granted" else "Needed",
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
