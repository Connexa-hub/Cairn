package com.cairn.app.ui.screens.permissions

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cairn.app.worker.ArchiveSync

/**
 * Requests READ_CONTACTS, READ_CALL_LOG, and READ_PHONE_STATE via the system
 * permission dialog. Used both in the first-run flow (after onboarding) and
 * as a re-entry point from Settings.
 *
 * The user can proceed even if they deny some/all permissions — Cairn
 * degrades gracefully (an empty archive, filled in only from what's granted)
 * rather than blocking access to the app. Either way, [ArchiveSync] is kicked
 * off so whatever access exists is imported right away; the workers handle
 * missing permissions themselves.
 */
@Composable
fun PermissionsScreen(onGranted: () -> Unit) {
    val context = LocalContext.current
    var finished by remember { mutableStateOf(false) }

    val permissions = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_PHONE_STATE
    )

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
        finish()
    }

    // Already granted (e.g. re-entering from Settings): don't force the
    // dialog again, just sync and move on.
    LaunchedEffect(Unit) {
        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) finish()
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
            Text("Cairn needs a few permissions", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(16.dp))
            Text("• Contacts — to build your local archive")
            Text("• Call log — to preserve call history permanently")
            Text("• Phone state — to detect new calls as they happen")
            Spacer(Modifier.height(16.dp))
            Text(
                "Everything stays on this device, encrypted. You can continue " +
                    "without granting these — Cairn will simply archive what it " +
                    "can, and you can grant access later from Settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = { launcher.launch(permissions) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("Continue") }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    if (!finished) {
                        finished = true
                        onGranted()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Not now") }
        }
    }
}
