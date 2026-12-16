package com.cairn.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.SectionHeader

/**
 * Shared Cash App-style building blocks for the settings family
 * (Settings hub, Call Settings, Contacts Settings, Appearance, Security).
 * Accent always comes from MaterialTheme primary so the user's chosen
 * accent colour flows through every row.
 */

@Composable
fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(28.dp))
    SectionHeader(title)
    Spacer(Modifier.height(12.dp))
    content()
}

@Composable
fun SettingsIconCircle(icon: ImageVector, containerColor: Color? = null) {
    Surface(
        color = containerColor ?: MaterialTheme.colorScheme.primaryContainer,
        shape = CircleShape
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(50.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (containerColor == null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Black
                },
                modifier = Modifier.size(25.dp)
            )
        }
    }
}

@Composable
private fun RowText(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A tappable pill row inside a card: icon, title/subtitle, chevron or value. */
@Composable
fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    iconColor: Color? = null,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
    ) {
        SettingsIconCircle(icon, iconColor)
        Spacer(Modifier.width(14.dp))
        RowText(title, subtitle, Modifier.weight(1f))
        if (value != null) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape) {
                Text(
                    value,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A toggle pill row; [explanation] renders honest small print under the row. */
@Composable
fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    explanation: String? = null,
    iconColor: Color? = null
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconCircle(icon, iconColor)
            Spacer(Modifier.width(14.dp))
            RowText(title, subtitle, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (explanation != null) {
            Text(
                explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 64.dp, top = 6.dp)
            )
        }
    }
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 64.dp)
    )
}

/** Small-print honest note under a card. */
@Composable
fun SettingsNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
    )
}

/**
 * Single-choice picker dialog with pill options. [options] are
 * value-to-label pairs; the current value gets the accent check pill.
 */
@Composable
fun SettingsChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                onSelect(value)
                                onDismiss()
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp)
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Blocked-numbers editor shared by Call Settings and Contacts Settings.
 * Backed by PreferencesRepository.blockedNumbers; the telephony layer
 * rejects matching incoming calls when Cairn is the default phone app.
 */
@Composable
fun BlockedNumbersCard(
    blockedNumbers: Set<String>,
    onChange: (Set<String>) -> Unit,
    onOpenSystemBlocked: (() -> Unit)? = null
) {
    var newNumber by remember { mutableStateOf("") }
    CairnCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconCircle(Icons.Default.Block)
            Spacer(Modifier.width(14.dp))
            RowText(
                "Blocked numbers",
                if (blockedNumbers.isEmpty()) {
                    "No numbers blocked in Cairn"
                } else {
                    "${blockedNumbers.size} blocked in Cairn"
                },
                Modifier.weight(1f)
            )
        }
        if (blockedNumbers.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            blockedNumbers.sorted().forEach { number ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            number,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    IconButton(onClick = { onChange(blockedNumbers - number) }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Unblock $number",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newNumber,
                onValueChange = { newNumber = it },
                label = { Text("Number to block") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            PillButton(
                text = "Block",
                icon = Icons.Default.Add,
                enabled = newNumber.trim().length >= 3,
                onClick = {
                    onChange(blockedNumbers + newNumber.trim())
                    newNumber = ""
                }
            )
        }
        Text(
            "Cairn rejects calls from these numbers when it is your default " +
                "phone app. Blocked calls are still archived, marked Blocked, " +
                "so you keep the record.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp)
        )
        if (onOpenSystemBlocked != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onOpenSystemBlocked) {
                Text("Open Android's blocked-numbers list")
            }
        }
    }
}
