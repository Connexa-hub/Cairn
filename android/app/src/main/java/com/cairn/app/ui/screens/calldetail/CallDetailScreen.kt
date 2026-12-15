package com.cairn.app.ui.screens.calldetail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cairn.app.ui.components.formatDuration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallDetailScreen(
    callId: Long,
    onBack: () -> Unit,
    viewModel: CallDetailViewModel = hiltViewModel()
) {
    val call by viewModel.call.collectAsStateWithLifecycle(initialValue = null)

    // Initialize the note field once the call loads, without clobbering
    // anything the user has typed (or later emissions after saving).
    var noteText by remember(callId) { mutableStateOf("") }
    var noteLoadedFor by remember(callId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(call?.id) {
        val loaded = call
        if (loaded != null && noteLoadedFor != loaded.id) {
            noteText = loaded.note ?: ""
            noteLoadedFor = loaded.id
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Call detail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        val c = call
        if (c == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val dateTime = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy · h:mm a")
                .format(Instant.ofEpochMilli(c.timestampEpoch).atZone(ZoneId.systemDefault()))
            val typeLabel = c.callType.name.lowercase(Locale.US)
                .replaceFirstChar { it.titlecase(Locale.US) }
            val simLabel = c.simLabel
                ?: c.simSlot?.let { "SIM ${it + 1}" }
                ?: "—"

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    c.contactNameSnapshot ?: c.rawNumber,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(16.dp))
                DetailRow("Number", c.rawNumber)
                DetailRow("Date & time", dateTime)
                DetailRow("Type", typeLabel)
                DetailRow("Duration", formatDuration(c.durationSeconds))
                DetailRow("SIM", simLabel)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { viewModel.saveNote(noteText) }) { Text("Save note") }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(value, fontWeight = FontWeight.Medium)
    }
}
