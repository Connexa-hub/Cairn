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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cairn.app.data.preferences.CairnPreferences
import com.cairn.app.data.preferences.PreferencesRepository
import com.cairn.app.ui.components.CairnCard
import com.cairn.app.ui.components.CairnHeader
import com.cairn.app.ui.components.SectionHeader
import com.cairn.app.ui.theme.CairnColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    val preferences: Flow<CairnPreferences> = preferencesRepository.preferences

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { preferencesRepository.setDarkTheme(dark) }
    }

    fun setDynamicColor(dynamic: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(dynamic) }
    }
}

@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: AppearanceViewModel = hiltViewModel()
) {
    val preferences by viewModel.preferences
        .collectAsStateWithLifecycle(initialValue = CairnPreferences())

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        CairnHeader(
            title = "Appearance",
            subtitle = "Black, white, and one vivid green.",
            onBack = onBack
        )
        Spacer(Modifier.height(22.dp))

        SectionHeader("Theme")
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ThemePreviewCard(
                title = "Dark",
                subtitle = "True AMOLED black",
                icon = Icons.Default.DarkMode,
                selected = preferences.darkTheme,
                previewBackground = Color.Black,
                previewCard = Color(0xFF161616),
                previewText = Color.White,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setDarkTheme(true) }
            )
            ThemePreviewCard(
                title = "Light",
                subtitle = "Clean paper white",
                icon = Icons.Default.LightMode,
                selected = !preferences.darkTheme,
                previewBackground = Color(0xFFF4F4F2),
                previewCard = Color.White,
                previewText = Color.Black,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setDarkTheme(false) }
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Dark uses a pure black background to save battery on OLED screens.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(28.dp))
        SectionHeader("Color")
        Spacer(Modifier.height(12.dp))
        CairnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = CairnColors.purple, shape = CircleShape) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            Icons.Default.Palette,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Dynamic color",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Match your wallpaper's palette (Android 12+). " +
                            "Turn it off for Cairn green.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = preferences.dynamicColor,
                    onCheckedChange = viewModel::setDynamicColor
                )
            }
        }
        Spacer(Modifier.height(24.dp))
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(
        if (selected) CairnColors.green else Color.Transparent,
        label = "themePreviewBorder"
    )
    Column(
        modifier
            .clip(RoundedCornerShape(32.dp))
            .border(3.dp, borderColor, RoundedCornerShape(32.dp))
            .background(previewBackground)
            .clickable(onClick = onClick)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = previewText,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.weight(1f))
            if (selected) {
                Surface(color = CairnColors.green, shape = CircleShape) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        // Mini phone mock: huge title bar, card, green pill.
        Box(
            Modifier
                .width(92.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(previewText)
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .width(58.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(previewText.copy(alpha = 0.45f))
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(CairnColors.blue)
            )
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .width(64.dp)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(previewText.copy(alpha = 0.8f))
                )
                Box(
                    Modifier
                        .width(44.dp)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(previewText.copy(alpha = 0.4f))
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(CircleShape)
                .background(CairnColors.green)
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(previewCard)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = previewText
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = previewText.copy(alpha = 0.6f)
        )
    }
}
