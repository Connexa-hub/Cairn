package com.cairn.app.ui.screens.appearance

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.LauncherIcons
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.components.CairnAvatar
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.PillButton
import com.cairn.app.ui.components.PillTabs
import com.cairn.app.ui.screens.settings.SettingsNote
import com.cairn.app.ui.screens.settings.SettingsSection
import com.cairn.app.ui.screens.settings.SettingsToggleRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setThemeMode(mode: String) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    /** Kept for compatibility; maps onto [setThemeMode]. */
    fun setDarkTheme(dark: Boolean) = setThemeMode(if (dark) "dark" else "light")

    fun setAccentColor(context: android.content.Context, argb: Long) {
        viewModelScope.launch {
            preferencesRepository.setAccentColor(argb)
            // Recolour both home-screen icons too (preset aliases; custom
            // colours map to the nearest preset — Android has no runtime
            // icon tint). Preserve the Phone-entry visibility choice.
            LauncherIcons.sync(
                context, argb,
                preferencesRepository.current().showPhoneIcon
            )
        }
    }

    fun setDynamicColor(dynamic: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(dynamic) }
    }

    fun setStartRoute(route: String) {
        viewModelScope.launch { preferencesRepository.setStartRoute(route) }
    }

    fun setAvatarStyle(style: String) {
        viewModelScope.launch { preferencesRepository.setAvatarStyle(style) }
    }

    /** Copy the picked picture into app storage and select it. */
    fun setCustomAvatar(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(context.filesDir, "avatar").apply { mkdirs() }
                    val file = java.io.File(dir, "custom_avatar.img")
                    val tmp = java.io.File(dir, "custom_avatar.tmp")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    } ?: return@runCatching null
                    if (tmp.length() == 0L) {
                        tmp.delete(); return@runCatching null
                    }
                    if (file.exists()) file.delete()
                    if (!tmp.renameTo(file)) {
                        tmp.copyTo(file, overwrite = true); tmp.delete()
                    }
                    file.absolutePath
                }.getOrNull()
            }
            if (path != null) {
                preferencesRepository.setCustomAvatarPath(path)
                preferencesRepository.setAvatarStyle("custom")
            }
        }
    }
}

private val startRoutes = listOf(
    "recents" to "Recents",
    "contacts" to "Contacts",
    "home" to "Home",
    "dialpad" to "Dialpad"
)

/** Accent presets, shared with the launcher-icon aliases. */
private val accentPresets: List<Pair<String, Long>> =
    LauncherIcons.presets.map { it.name to it.argb }

private val themeModes = listOf(
    "dark" to "Dark",
    "light" to "Day",
    "system" to "System"
)

@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: AppearanceViewModel = hiltViewModel()
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())
    val accent = Color(preferences.accentColorArgb)
    var customPickerOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.setCustomAvatar(context, uri) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Appearance",
            subtitle = "Dark, day, and your accent colour.",
            onBack = onBack
        )

        SettingsSection("Theme") {
            val selectedIndex = themeModes
                .indexOfFirst { it.first == preferences.themeMode }
                .coerceAtLeast(0)
            PillTabs(
                tabs = themeModes.map { it.second },
                selectedIndex = selectedIndex,
                onSelect = { viewModel.setThemeMode(themeModes[it].first) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ThemePreviewCard(
                    title = "Dark",
                    subtitle = "True AMOLED black",
                    icon = Icons.Default.DarkMode,
                    selected = preferences.themeMode == "dark",
                    previewBackground = Color.Black,
                    previewCard = Color(0xFF161616),
                    previewText = Color.White,
                    accent = accent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setThemeMode("dark") }
                )
                ThemePreviewCard(
                    title = "Day",
                    subtitle = "Clean paper white",
                    icon = Icons.Default.LightMode,
                    selected = preferences.themeMode == "light",
                    previewBackground = Color(0xFFF4F4F2),
                    previewCard = Color.White,
                    previewText = Color.Black,
                    accent = accent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setThemeMode("light") }
                )
                ThemePreviewCard(
                    title = "System",
                    subtitle = "Follows your phone",
                    icon = Icons.Default.BrightnessAuto,
                    selected = preferences.themeMode == "system",
                    previewBackground = Color(0xFF3A3A3C),
                    previewCard = Color(0xFF2C2C2E),
                    previewText = Color.White,
                    accent = accent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setThemeMode("system") }
                )
            }
            SettingsNote(
                "Dark uses a pure black background to save battery on OLED " +
                    "screens. System follows your phone's dark-mode schedule."
            )
        }

        SettingsSection("Accent colour") {
            CairnCard {
                Surface(color = accent, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            Icons.Default.Palette,
                            contentDescription = null,
                            tint = onAccent(accent)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            accentPresets.firstOrNull { it.second == preferences.accentColorArgb }
                                ?.first ?: "Custom colour",
                            style = MaterialTheme.typography.labelLarge,
                            color = onAccent(accent),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "#%06X".format(preferences.accentColorArgb and 0xFFFFFF),
                            style = MaterialTheme.typography.labelMedium,
                            color = onAccent(accent).copy(alpha = 0.75f)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                accentPresets.chunked(5).forEach { rowPresets ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)
                    ) {
                        rowPresets.forEach { (name, argb) ->
                            AccentSwatch(
                                name = name,
                                color = Color(argb),
                                selected = preferences.accentColorArgb == argb,
                                onClick = { viewModel.setAccentColor(context, argb) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                PillButton(
                    text = "Custom colour",
                    icon = Icons.Default.Colorize,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { customPickerOpen = true }
                )
                Text(
                    "The accent recolours buttons, pills, tabs, the call " +
                        "screen and the Cairn icon/avatar across Cairn, and " +
                        "the home-screen icon too. Android cannot tint a " +
                        "launcher icon to a custom colour, so a custom " +
                        "accent uses the nearest preset icon on the home " +
                        "screen while staying exact inside Cairn.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }

        SettingsSection("Open Cairn to") {
            val selectedIndex = startRoutes
                .indexOfFirst { it.first == preferences.startRoute }
                .coerceAtLeast(0)
            PillTabs(
                tabs = startRoutes.map { it.second },
                selectedIndex = selectedIndex,
                onSelect = { viewModel.setStartRoute(startRoutes[it].first) },
                modifier = Modifier.fillMaxWidth()
            )
            SettingsNote(
                "The screen Cairn shows when it opens. Opening Cairn from " +
                    "a call or widget still goes straight to that screen."
            )
        }

        SettingsSection("Default avatar") {
            CairnCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CairnAvatar(name = "Ada Lovelace", size = 64.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (preferences.avatarStyle) {
                                "initials" -> "Initials"
                                "custom" -> "Your picture"
                                else -> "Cairn icon"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Shown wherever a contact has no photo — contacts, " +
                                "search, recents and the call screen. A contact's " +
                                "own photo always wins.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                val avatarStyles = listOf(
                    "cairn" to "Cairn icon",
                    "initials" to "Initials",
                    "custom" to "My picture"
                )
                PillTabs(
                    tabs = avatarStyles.map { it.second },
                    selectedIndex = avatarStyles
                        .indexOfFirst { it.first == preferences.avatarStyle }
                        .coerceAtLeast(0),
                    onSelect = { index ->
                        val style = avatarStyles[index].first
                        if (style == "custom" &&
                            preferences.customAvatarPath.isNullOrBlank()
                        ) {
                            runCatching { avatarPicker.launch(arrayOf("image/*")) }
                        } else {
                            viewModel.setAvatarStyle(style)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                PillButton(
                    text = if (preferences.customAvatarPath.isNullOrBlank()) {
                        "Choose my picture"
                    } else {
                        "Change my picture"
                    },
                    icon = Icons.Default.PhotoLibrary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        runCatching { avatarPicker.launch(arrayOf("image/*")) }
                    }
                )
                Text(
                    "Initials use first + last name letters only — never " +
                        "phone-number digits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }

        SettingsSection("Dynamic colour") {
            CairnCard {
                SettingsToggleRow(
                    icon = Icons.Default.Palette,
                    title = "Dynamic color",
                    subtitle = "Match your wallpaper's palette (Android 12+)",
                    checked = preferences.dynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                    explanation = "When on, Android's wallpaper palette replaces " +
                        "your accent colour. Turn it off to use the accent above."
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (customPickerOpen) {
        CustomColorDialog(
            initial = accent,
            onDismiss = { customPickerOpen = false },
            onPick = { color ->
                viewModel.setAccentColor(context, color.toArgb().toLong() and 0xFFFFFFFFL)
                customPickerOpen = false
            }
        )
    }
}

private fun onAccent(accent: Color): Color =
    if (accent.luminance() > 0.45f) Color.Black else Color.White

@Composable
private fun AccentSwatch(
    name: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
        label = "swatchBorder"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(color)
                .border(3.dp, borderColor, CircleShape)
                .clickable(onClick = onClick)
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = "$name selected",
                    tint = onAccent(color),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            name.removePrefix("Cairn "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CustomColorDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onPick: (Color) -> Unit
) {
    var red by remember { mutableFloatStateOf(initial.red * 255f) }
    var green by remember { mutableFloatStateOf(initial.green * 255f) }
    var blue by remember { mutableFloatStateOf(initial.blue * 255f) }
    val preview = Color(red.toInt(), green.toInt(), blue.toInt())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom colour", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Surface(color = preview, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "#%02X%02X%02X".format(red.toInt(), green.toInt(), blue.toInt()),
                        style = MaterialTheme.typography.labelLarge,
                        color = onAccent(preview),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                ColorSlider("Red", red, Color(0xFFFF3B30)) { red = it }
                ColorSlider("Green", green, Color(0xFF00D632)) { green = it }
                ColorSlider("Blue", blue, Color(0xFF2D9CDB)) { blue = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(preview) }) { Text("Use this colour") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    color: Color,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(52.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            value.toInt().toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun ThemePreviewCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    previewBackground: Color,
    previewCard: Color,
    previewText: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(
        if (selected) accent else Color.Transparent,
        label = "themePreviewBorder"
    )
    Column(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .border(3.dp, borderColor, RoundedCornerShape(28.dp))
            .background(previewBackground)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = previewText,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.weight(1f))
            if (selected) {
                Surface(color = accent, shape = CircleShape) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = onAccent(accent),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .width(64.dp)
                .height(13.dp)
                .clip(CircleShape)
                .background(previewText)
        )
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .width(42.dp)
                .height(13.dp)
                .clip(CircleShape)
                .background(previewText.copy(alpha = 0.45f))
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(previewCard)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = previewText
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = previewText.copy(alpha = 0.6f)
        )
    }
}
