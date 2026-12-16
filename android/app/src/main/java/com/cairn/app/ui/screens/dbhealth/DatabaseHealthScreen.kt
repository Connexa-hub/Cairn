package com.cairn.app.ui.screens.dbhealth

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors
import java.text.NumberFormat

@Composable
fun DatabaseHealthScreen(
    onBack: () -> Unit,
    viewModel: DatabaseHealthViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val numberFormat = remember { NumberFormat.getIntegerInstance() }

    val integrityOk = state.integrityStatus.startsWith("OK") ||
        state.integrityStatus == "Optimized"
    val integrityBad = state.integrityStatus.contains("Issue") ||
        state.integrityStatus.contains("failed") ||
        state.integrityStatus.contains("Could not")

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Database health",
            subtitle = "Your encrypted archive, at a glance.",
            onBack = onBack
        )
        Spacer(Modifier.height(22.dp))

        // Big honest numbers.
        Surface(
            color = Color.Black,
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = CairnColors.green, shape = CircleShape) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                Icons.Default.Storage,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(27.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            formatSize(state.databaseSizeKb),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            "Archive size on this device",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StatBlock(
                        icon = Icons.Default.History,
                        color = CairnColors.blue,
                        value = numberFormat.format(state.totalCalls),
                        label = "Calls archived",
                        modifier = Modifier.weight(1f)
                    )
                    StatBlock(
                        icon = Icons.Default.Contacts,
                        color = CairnColors.pink,
                        value = numberFormat.format(state.totalContacts),
                        label = "Contacts",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader("Integrity")
        Spacer(Modifier.height(12.dp))
        CairnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = when {
                        state.busy -> CairnColors.amber
                        integrityOk -> CairnColors.green
                        integrityBad -> CairnColors.danger
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    shape = CircleShape
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(54.dp)
                    ) {
                        if (state.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 3.dp,
                                color = Color.Black
                            )
                        } else {
                            Icon(
                                when {
                                    integrityOk -> Icons.Default.CheckCircle
                                    integrityBad -> Icons.Default.Warning
                                    else -> Icons.Default.Shield
                                },
                                contentDescription = null,
                                tint = if (integrityOk || integrityBad) {
                                    Color.Black
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(27.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Integrity check",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        state.integrityStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            integrityBad -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            if (state.busy) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = CairnColors.green
                )
            }
            Spacer(Modifier.height(18.dp))
            PillButton(
                text = if (state.busy) "Working…" else "Run integrity check",
                icon = Icons.Default.Shield,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = viewModel::runIntegrityCheck
            )
            Spacer(Modifier.height(10.dp))
            PillButton(
                text = "Optimize database (VACUUM)",
                icon = Icons.Default.Storage,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = viewModel::vacuum
            )
        }

        Spacer(Modifier.height(16.dp))
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "If corruption is ever detected, restore from an encrypted " +
                    "backup in Settings → Backup. Keep a recent backup " +
                    "somewhere safe.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(18.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatBlock(
    icon: ImageVector,
    color: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF161616),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

private fun formatSize(sizeKb: Long): String = when {
    sizeKb >= 1024 * 1024 -> "%.1f GB".format(sizeKb / (1024.0 * 1024.0))
    sizeKb >= 1024 -> "%.1f MB".format(sizeKb / 1024.0)
    else -> "$sizeKb KB"
}
